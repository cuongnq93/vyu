package io.github.cuongnq93.vyu.protocol.discovery

import java.net.InetAddress

/**
 * What the unicast DNS-SD query (the app's UnicastDnsSd) takes of the packets that reach its port
 * (the security review of 2026-11-08, A3): only those from this device's own network
 * ([fromThisNetwork]), at most [DnsMessage.MAX_INSTANCES] instances from each, and at most
 * [MAX_HEARD] names at a time ([heard]), so a flood of made-up rows costs little and bounded memory.
 * A reply stays a hint, as a Bonjour row is: a session to the Mac still pins its key.
 */
object UnicastReplies {
    /** The names heard at a time; a new one past that takes the place of the one heard longest ago. */
    const val MAX_HEARD = 32

    /** What the query needs to know of one of this device's networks (Android's NetworkCapabilities). */
    data class NetworkFacts(val wifi: Boolean, val vpn: Boolean)

    /**
     * The network the query goes out on and reads its subnets from: of [networks] (the active one
     * first, then the rest), the first that is Wi-Fi and not a VPN. A VPN reports its underlying
     * transports, so with Tailscale on the active network says Wi-Fi too; bound to it, the query read
     * the VPN's own 100.x/32 and fd7a…/128 as this network's subnets and dropped the Mac's reply.
     * Null when no network is both; the index into [networks] otherwise.
     */
    fun wifiNetwork(networks: List<NetworkFacts>): Int? = networks.indexOfFirst { it.wifi && !it.vpn }.takeIf { it >= 0 }

    /** One of this device's addresses on the network the query goes out on, and its prefix length (Android's LinkAddress). */
    class Subnet(val address: InetAddress, val prefixLength: Int)

    /**
     * Whether a packet from [source] is read: from a link-local address (169.254.0.0/16, fe80::/10),
     * or from inside one of [subnets]. Anything else reached the query's port from beyond this network.
     * An IPv4 address written as IPv6 (::ffff:a.b.c.d) counts as the IPv4 one; a prefix length out of
     * range matches nothing.
     */
    fun fromThisNetwork(source: InetAddress, subnets: List<Subnet>): Boolean {
        val from = bytesOf(source)
        return linkLocal(from) || subnets.any { inside(from, it) }
    }

    /**
     * [value] heard for [name] in [heard], which keeps at most [MAX_HEARD] names: a name heard before
     * keeps its place (the rows keep their order); a new one, when the map is full, takes the place of
     * the one heard longest ago by [heardAt]. Gives the value [name] had, or null.
     */
    fun <V> heard(heard: LinkedHashMap<String, V>, name: String, value: V, heardAt: (V) -> Long): V? {
        if (name in heard) return heard.put(name, value)
        while (heard.size >= MAX_HEARD) {
            val oldest = heard.entries.minByOrNull { heardAt(it.value) } ?: break
            heard.remove(oldest.key)
        }
        heard[name] = value
        return null
    }

    private fun bytesOf(a: InetAddress): ByteArray {
        val b = a.address
        val mapped = b.size == 16 && (0 until 10).all { b[it] == 0.toByte() } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
        return if (mapped) b.copyOfRange(12, 16) else b
    }

    private fun linkLocal(b: ByteArray): Boolean = when (b.size) {
        4 -> b[0] == 169.toByte() && b[1] == 254.toByte()
        16 -> b[0] == 0xFE.toByte() && (b[1].toInt() and 0xC0) == 0x80
        else -> false
    }

    private fun inside(from: ByteArray, subnet: Subnet): Boolean {
        val net = bytesOf(subnet.address)
        if (net.size != from.size || subnet.prefixLength !in 1..from.size * 8) return false
        val whole = subnet.prefixLength / 8
        for (i in 0 until whole) if (from[i] != net[i]) return false
        val rest = subnet.prefixLength % 8
        if (rest == 0) return true
        val mask = (0xFF shl (8 - rest)) and 0xFF
        return (from[whole].toInt() and mask) == (net[whole].toInt() and mask)
    }
}
