package io.github.cuongnq93.vyu.android.session

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import io.github.cuongnq93.vyu.protocol.policy.LocalIPv4
import io.github.cuongnq93.vyu.protocol.policy.LocalIPv6
import io.github.cuongnq93.vyu.protocol.policy.RemoteRoute
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * What RemoteDialPolicy needs to know of this device's network: its IPv4 networks, a VPN, a tunnel, and
 * which network is in use (the reconnect's "the path changed since the loss", DiscoveryPolicy.swift's
 * remoteDialDue). None of it touches the network; [usedTunnel] reads the interfaces, so off the main thread.
 */
class NetworkFacts(private val connectivity: ConnectivityManager?) {
    fun localIPv4(): List<LocalIPv4> {
        val cm = connectivity ?: return emptyList()
        val props = cm.getLinkProperties(cm.activeNetwork) ?: return emptyList()
        return props.linkAddresses.mapNotNull { la ->
            (la.address as? Inet4Address)?.let { LocalIPv4(it.address.map { b -> b.toInt() and 0xFF }, la.prefixLength) }
        }
    }

    /** This device's IPv6 networks on the network in use (its link prefixes, link-local ones among them). */
    fun localIPv6(): List<LocalIPv6> {
        val cm = connectivity ?: return emptyList()
        val props = cm.getLinkProperties(cm.activeNetwork) ?: return emptyList()
        return props.linkAddresses.mapNotNull { la ->
            (la.address as? Inet6Address)?.let { LocalIPv6(it.address.map { b -> b.toInt() and 0xFF }, la.prefixLength) }
        }
    }

    /** Whether the network in use is a VPN (Tailscale on Android is a VpnService); null when unknown. */
    fun vpnActive(): Boolean? {
        val cm = connectivity ?: return null
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return null
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    /** Whether a socket bound to [local] runs through a tunnel. Blocking: off the main thread. */
    fun usedTunnel(local: InetAddress?): Boolean =
        local != null && RemoteRoute.isTunnelInterface(runCatching { NetworkInterface.getByInetAddress(local)?.name }.getOrNull())

    /**
     * The network in use as one text: its handle (a network that went and came back is a new one) and
     * its interface. Two readings that differ mean this device's path changed between them.
     */
    fun pathKey(): String {
        val cm = connectivity ?: return "unknown"
        val network = cm.activeNetwork ?: return "none"
        return "$network ${cm.getLinkProperties(network)?.interfaceName.orEmpty()}"
    }

    /**
     * [onChange] (on ConnectivityManager's thread) each time the default network changes: one comes, one
     * goes, or its addresses change. Once, for the life of the process (StreamClient's).
     */
    fun watch(onChange: () -> Unit) {
        val cm = connectivity ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = onChange()
                override fun onLost(network: Network) = onChange()
                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = onChange()
            })
        }
    }
}
