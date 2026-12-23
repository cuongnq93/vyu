package io.github.cuongnq93.vyu.android.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.discovery.DnsMessage
import io.github.cuongnq93.vyu.protocol.discovery.DnsQuery
import io.github.cuongnq93.vyu.protocol.discovery.UnicastReplies
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlin.random.Random

/**
 * The Macs on this network when the network keeps multicast from this device (spec §6). While
 * started, every [QUERY_EVERY_MS] one DNS-SD question for the service type's PTR records goes to the
 * mDNS group from a port of this socket's own, which makes it a "legacy unicast" query (RFC 6762 §6.7):
 * a Mac answers it straight back to that port, so the answer arrives where multicast does not.
 * Measured on the Nokia 5.4 (2026-10-26): a multicast socket there heard only its own packets and
 * NsdManager listed nothing, while this query got the Mac's 240-byte reply (PTR, SRV, TXT, A, AAAA).
 * Nothing here joins the group: no MulticastLock, no permission beyond INTERNET.
 *
 * One daemon thread, "vyu-mdns", owns the socket and what it heard; [onChange] runs on it, never
 * after [stop] has returned. An instance not heard for [FORGET_AFTER_MS] is gone. A reply is a hint,
 * as a Bonjour row is: a session to the Mac still pins its key. Since anyone on the network can send
 * this port packets (the security review of 2026-11-08, A3), only those from this network's own
 * subnets or a link-local address are read (UnicastReplies), each gives at most 16 instances
 * (DnsMessage), and at most 32 names are kept, a new one taking the place of the one heard longest ago.
 */
class UnicastDnsSd(
    private val context: Context,
    private val serviceType: () -> String,
    private val onChange: (List<NsdBrowser.Found>) -> Unit,
) {
    private val lock = Any()
    private var worker: Worker? = null // guarded by lock

    /** Starts the queries; while they run, a second start does nothing. */
    fun start() {
        synchronized(lock) {
            if (worker != null) return
            worker = Worker().also { it.start() }
        }
    }

    /** Stops the queries: the socket closes, its thread ends, and what it heard is forgotten. */
    fun stop() {
        val w = synchronized(lock) { worker.also { worker = null } } ?: return
        w.close()
    }

    private class Heard(val found: NsdBrowser.Found, val at: Long)

    private inner class Worker : Thread("vyu-mdns") {
        @Volatile private var closed = false
        @Volatile private var socket: DatagramSocket? = null

        init {
            isDaemon = true
        }

        fun close() {
            // Under the lock: an onChange under way finishes first, and none starts after this.
            synchronized(lock) { closed = true }
            socket?.close()
        }

        override fun run() {
            var network: Network? = null
            val s = try {
                DatagramSocket().also { network = bindToWifi(it) }
            } catch (e: IOException) {
                Log.w(TAG, "mdns: no socket (${e.message})")
                return
            }
            socket = s
            if (closed) return s.close()
            try {
                loop(s, network)
            } finally {
                s.close()
            }
        }

        /**
         * The default network can be cellular while the Wi-Fi has no internet, and the query would go
         * out the wrong interface: bind to the Wi-Fi network ([wifiNetwork]), or leave the socket as it
         * is when there is none or binding fails. Gives the network bound to, or null.
         */
        private fun bindToWifi(s: DatagramSocket): Network? = try {
            wifiNetwork()?.also { it.bindSocket(s) }
        } catch (e: Exception) {
            Log.i(TAG, "mdns: could not bind to the Wi-Fi network (${e.message}); using the default network")
            null
        }

        /**
         * This device's Wi-Fi network that is not a VPN (UnicastReplies.wifiNetwork): the active one if
         * it is, else the first. A VPN's network carries its underlying Wi-Fi's transport too, and with
         * one on (Tailscale) it is the active network.
         */
        @Suppress("DEPRECATION") // allNetworks has no replacement for "any Wi-Fi network"
        private fun wifiNetwork(): Network? = try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val networks = cm?.let { (listOfNotNull(it.activeNetwork) + it.allNetworks).distinct() }.orEmpty()
            val facts = networks.map { n ->
                val caps = cm?.getNetworkCapabilities(n)
                UnicastReplies.NetworkFacts(
                    wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                    vpn = caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                        !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
                )
            }
            UnicastReplies.wifiNetwork(facts)?.let { networks[it] }
        } catch (e: Exception) {
            null
        }

        /**
         * This device's addresses, with their prefix lengths, on [network] (else the Wi-Fi network that
         * is not a VPN): the subnets a reply may come from. None when they cannot be read: then only a
         * link-local source is read until the next query reads them again.
         */
        private fun subnets(network: Network?): List<UnicastReplies.Subnet> = try {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val n = network ?: wifiNetwork()
            n?.let { cm?.getLinkProperties(it) }?.linkAddresses.orEmpty().map { UnicastReplies.Subnet(it.address, it.prefixLength) }
        } catch (e: Exception) {
            emptyList()
        }

        private fun loop(s: DatagramSocket, network: Network?) {
            s.soTimeout = RECEIVE_TIMEOUT_MS
            val id = Random.nextInt(0x10000)
            val buffer = ByteArray(MAX_PACKET)
            val heard = LinkedHashMap<String, Heard>()
            var subnets = emptyList<UnicastReplies.Subnet>()
            var type = serviceType()
            var nextQueryAt = 0L
            var sendFailed = false
            var receiveFailed = false
            var strangerLogged = false
            while (!closed) {
                if (SystemClock.elapsedRealtime() >= nextQueryAt) {
                    nextQueryAt = SystemClock.elapsedRealtime() + QUERY_EVERY_MS
                    type = serviceType()
                    // Read again with each query: the addresses change as the network does (DHCP, a new prefix).
                    subnets = subnets(network)
                    val failure = try {
                        val query = DnsQuery.ptr(type, id)
                        s.send(DatagramPacket(query, query.size, GROUP))
                        null
                    } catch (e: IOException) {
                        e.message
                    } catch (e: IllegalArgumentException) {
                        e.message
                    }
                    if (closed) break
                    // Once a start (no Wi-Fi: every query fails the same way), not every 3 s.
                    if (failure != null && !sendFailed) Log.i(TAG, "mdns: could not send a query ($failure); trying again every ${QUERY_EVERY_MS / 1000} s")
                    if (failure != null) sendFailed = true
                }
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    s.receive(packet)
                    val source = packet.address
                    if (!UnicastReplies.fromThisNetwork(source, subnets)) {
                        // Once a start: a packet from beyond this network's subnets is never an answer to read.
                        if (!strangerLogged) Log.i(TAG, "mdns: ignored a packet from ${source.hostAddress}, which is not on this network")
                        strangerLogged = true
                    } else if (packet.length >= 2 && (((buffer[0].toInt() and 0xFF) shl 8) or (buffer[1].toInt() and 0xFF)) == id) {
                        // The reply repeats the query's ID (RFC 6762 §6.7): anything else on this port is not an answer.
                        heardFrom(DnsMessage.instances(buffer.copyOf(packet.length), type), heard)
                    }
                } catch (e: SocketTimeoutException) {
                    // Every RECEIVE_TIMEOUT_MS: time to query again or to forget.
                } catch (e: IOException) {
                    if (closed) break
                    // Once a start, like the send failure.
                    if (!receiveFailed) Log.i(TAG, "mdns: receive failed (${e.message}); trying again")
                    receiveFailed = true
                    Thread.sleep(RECEIVE_TIMEOUT_MS.toLong())
                }
                forget(heard)
            }
        }

        private fun heardFrom(instances: List<DnsMessage.Instance>, heard: LinkedHashMap<String, Heard>) {
            val now = SystemClock.elapsedRealtime()
            var changed = false
            for (i in instances) {
                if (i.ttlSeconds <= 0) continue // a goodbye, not a sighting
                val host = dialable(i.addresses) ?: continue
                val f = NsdBrowser.Found(i.name, host, i.port, i.txt)
                // At most UnicastReplies.MAX_HEARD names: a new one past that takes the place of the one heard longest ago.
                val before = UnicastReplies.heard(heard, i.name, Heard(f, now)) { it.at }
                if (before == null) Log.i(TAG, "mdns: found ${f.name} at ${host.hostAddress}:${f.port} (unicast reply)")
                if (before?.found != f) changed = true
            }
            if (changed) publish(heard)
        }

        private fun forget(heard: LinkedHashMap<String, Heard>) {
            val now = SystemClock.elapsedRealtime()
            val gone = heard.values.filter { now - it.at > FORGET_AFTER_MS }
            if (gone.isEmpty()) return
            for (h in gone) {
                heard.remove(h.found.name)
                Log.i(TAG, "mdns: lost ${h.found.name}")
            }
            publish(heard)
        }

        private fun publish(heard: Map<String, Heard>) {
            val list = heard.values.map { it.found }
            synchronized(lock) { if (!closed) onChange(list) }
        }
    }

    private companion object {
        const val QUERY_EVERY_MS = 3_000L
        const val FORGET_AFTER_MS = 10_000L
        const val RECEIVE_TIMEOUT_MS = 500

        /** RFC 6762 §17: no mDNS packet is larger. */
        const val MAX_PACKET = 9_000

        /** The mDNS group, 224.0.0.251:5353, from its bytes: no lookup. */
        val GROUP = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(224.toByte(), 0, 0, 251.toByte())), 5353)

        /**
         * The address to dial: the first IPv4 one, else the first IPv6 one that is not link-local (a
         * reply carries no scope, and a link-local address dials nowhere without one).
         */
        fun dialable(addresses: List<InetAddress>): InetAddress? =
            addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull { !it.isLinkLocalAddress }
    }
}
