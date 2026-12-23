package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.client.ClosedAfterHandshakeException
import io.github.cuongnq93.vyu.protocol.model.Goodbye as GoodbyeMessage
import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.canonicalHost
import io.github.cuongnq93.vyu.protocol.saved.hostPort
import io.github.cuongnq93.vyu.protocol.saved.splitHostPort
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** One of this device's IPv4 networks: its address and prefix length (LinkProperties' LinkAddress). */
data class LocalIPv4(val address: List<Int>, val prefix: Int)

/** One of this device's IPv6 networks: its address's 16 bytes and prefix length (LinkProperties' LinkAddress). */
data class LocalIPv6(val address: List<Int>, val prefix: Int)

/**
 * How the device dials a saved Mac from afar (iOSClient/RemoteDialPolicy.swift, Android spec §12): the
 * order of its addresses, what ended each attempt, and which failure the words name. Pure. No rule ever
 * hands one saved Mac's dial another record's key (spec Q1: Swift's `successors` is not ported).
 */
object RemoteDialPolicy {
    /** Attempts start this far apart, or at once when the one before fails. */
    const val STAGGER_MS = 1_000L
    /** The whole dial gives up after this. */
    const val WHOLE_DIAL_MS = 20_000L
    /** Each attempt's TCP connect and handshake. */
    const val ATTEMPT_MS = 10_000
    /** The winner must deliver a window list within this. */
    const val FIRST_LIST_MS = 10_000L
    /** The remote door's port, and an address typed without one (the home door's port is Bonjour's to tell). */
    const val DEFAULT_PORT = 7455

    /** One address to dial. */
    data class Candidate(val host: String, val port: Int, val kind: String, val via: String) {
        /** As SavedMac.lastWorked and worked write it (Swift's is "host|port"). */
        val key: String get() = hostPort(host, port)
        val isName: Boolean get() = IPv4.parse(host) == null && ':' !in host
        val isIPv6: Boolean get() = ':' in host
        /** "100.101.102.103", or "[fd7a::1]:7460" with a port other than the usual one. */
        val display: String get() = if (port == DEFAULT_PORT) host else hostPort(host, port)
    }

    /**
     * The dial order: a loopback address (only a test host lists one); VPN names, VPN IPv4, VPN IPv6; LAN
     * addresses in a subnet this device shares; internet names, then internet addresses; the other LAN
     * addresses. The one that last worked goes first. Duplicates (host and port, the host in
     * [canonicalHost]'s form: any case, an IPv6 one however it is written) once, the first kept.
     */
    fun order(addresses: List<MacAddress>, remotePort: Int, lastWorked: String?, localIPv4: List<LocalIPv4>): List<Candidate> {
        val all = addresses.map { Candidate(it.host, it.port ?: remotePort, it.kind, it.via) }
        fun vpn(c: Candidate) = c.kind == MacAddress.VPN || isVPNAddress(c.host)
        fun shared(c: Candidate) = IPv4.parse(c.host)?.let { a -> localIPv4.any { IPv4.sameNetwork(a, it.address.toIntArray(), it.prefix) } } ?: false
        fun loopback(c: Candidate) = c.host.startsWith("127.") || c.host == "::1"
        val vpns = all.filter(::vpn)
        val lans = all.filter { !vpn(it) && it.kind == MacAddress.LAN }
        val internet = all.filter { !vpn(it) && it.kind != MacAddress.LAN }
        val ordered = mutableListOf<Candidate>()
        ordered += all.filter(::loopback)
        ordered += vpns.filter { it.isName } + vpns.filter { !it.isName && !it.isIPv6 } + vpns.filter { it.isIPv6 }
        ordered += lans.filter { shared(it) && !loopback(it) }
        ordered += internet.filter { it.isName } + internet.filter { !it.isName }
        ordered += lans.filter { !shared(it) && !loopback(it) }
        // lastWorked matches as written, as in Swift; the dedupe below reads hosts in their canonical form.
        if (lastWorked != null) {
            val i = ordered.indexOfFirst { it.key == lastWorked }
            if (i > 0) ordered.add(0, ordered.removeAt(i))
        }
        val seen = HashSet<String>()
        return ordered.filter { seen.add(canonicalHost(it.host) + " " + it.port) }
    }

    /** A saved Mac's candidates: its kind 18 addresses and where its sessions reached it (worked), in [order]. */
    fun candidatesFor(mac: SavedMac, localIPv4: List<LocalIPv4>): List<Candidate> {
        val reached = mac.reached.mapNotNull(::splitHostPort).map { (h, p) -> address(h, p) }
        return order(mac.addresses + reached, mac.remotePort ?: DEFAULT_PORT, mac.lastWorked, localIPv4)
    }

    /** A pairing link's addresses, each with the link's port unless it has its own, in [order]: tried in turn (its code is single-use). */
    fun linkCandidates(link: PairLink, localIPv4: List<LocalIPv4>): List<Candidate> =
        order(link.addresses.map { address(it.host, it.port) }, link.port, null, localIPv4)

    /** Tailscale's shapes: 100.64/10, fd7a:115c:a1e0::/48, a .ts.net name. */
    fun isVPNAddress(host: String): Boolean {
        IPv4.parse(host)?.let { return it[0] == 100 && (it[1] and 0xC0) == 64 }
        if (host.lowercase().startsWith("fd7a:115c:a1e0:")) return true
        return isTailscaleName(host)
    }

    fun isTailscaleName(host: String): Boolean {
        val h = host.lowercase()
        return h.endsWith(".ts.net") || h.endsWith(".ts.net.")
    }

    /** The kind of an address that came without one: Tailscale's shapes "vpn", private, link-local and loopback "lan", the rest "internet". */
    fun kind(ofHost: String): String {
        if (isVPNAddress(ofHost)) return MacAddress.VPN
        IPv4.parse(ofHost)?.let { a ->
            val lan = a[0] == 10 || (a[0] == 172 && (a[1] and 0xF0) == 16) || (a[0] == 192 && a[1] == 168) || (a[0] == 169 && a[1] == 254) || a[0] == 127
            return if (lan) MacAddress.LAN else MacAddress.INTERNET
        }
        val h = ofHost.lowercase()
        if (':' in h) return if (h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe8") || h == "::1") MacAddress.LAN else MacAddress.INTERNET
        return if (h.endsWith(".local") || h == "localhost") MacAddress.LAN else MacAddress.INTERNET
    }

    /** A MacAddress for an address that came without a kind or a name. */
    fun address(host: String, port: Int?): MacAddress {
        val via = if (isVPNAddress(host)) "Tailscale" else if (host.startsWith("127.")) "This Mac" else ""
        return MacAddress(host, port, kind(host), via)
    }

    /** A VPN address's service name when it carries one ("Tailscale", "Home WireGuard") (RemoteCopy.vpnLabel). */
    fun vpnLabel(c: Candidate): String? {
        if (c.kind != MacAddress.VPN && !isVPNAddress(c.host)) return null
        if (c.via.isNotEmpty() && !c.via.startsWith("VPN (") && c.via !in setOf("Router", "Address name", "IPv6", "This Mac")) return c.via
        return if (isVPNAddress(c.host)) "Tailscale" else null
    }

    /**
     * The key a remote dial accepts (RemoteDialPolicy.takesKey): the pinned one alone, compared by content;
     * with no pin (a first pairing) any key that was presented. Never another record's key (spec Q1).
     */
    fun takesKey(fp: ByteArray?, pin: ByteArray?): Boolean {
        if (pin == null) return fp != null
        return fp != null && fp.contentEquals(pin)
    }

    enum class Failure { WRONG_MAC, REVOKED, DROPPED, REMOTE_OFF, BUSY, REFUSED, VPN_OFF, NAME_NOT_FOUND, NOT_VYU, NO_ANSWER }

    /** Wrong Mac first, then the Mac's own answers, then what this device can fix, then silence. */
    val PRIORITY = listOf(Failure.WRONG_MAC, Failure.REVOKED, Failure.DROPPED, Failure.REMOTE_OFF, Failure.BUSY, Failure.REFUSED,
        Failure.VPN_OFF, Failure.NAME_NOT_FOUND, Failure.NOT_VYU, Failure.NO_ANSWER)

    fun worst(failures: Collection<Failure>): Failure? = PRIORITY.firstOrNull { it in failures }

    /** What ended one attempt, from the exception it ended with. */
    sealed interface End {
        data object WrongKey : End
        data object KeyRefused : End
        data object ClosedAfterHandshake : End
        data object Refused : End
        data object Reset : End
        data object NameNotFound : End
        data object Timeout : End
        data object Unreachable : End
        data object NotVyu : End
        data class Goodbye(val reason: String) : End
        data object NoWindowList : End
        data object Other : End

        companion object {
            fun of(error: Throwable): End {
                if (error is PinMismatchException) return WrongKey
                if (VyuTls.peerRefusedOurKey(error)) return KeyRefused
                if (error is ClosedAfterHandshakeException) return ClosedAfterHandshake
                if (error is VyuTls.AlpnMismatchException) return NotVyu
                if (error is UnknownHostException) return NameNotFound
                val text = generateSequence(error) { it.cause }.mapNotNull { it.message?.lowercase() }.joinToString(" | ")
                return when {
                    "econnrefused" in text || "connection refused" in text -> Refused
                    // A Mac that closes during TLS (Swift's -9816/-9806) is a refusal, not a stranger.
                    "connection closed by peer" in text || "unexpected end of stream" in text || "terminated the handshake" in text -> Refused
                    "etimedout" in text || "timed out" in text || error is java.net.SocketTimeoutException -> Timeout
                    "enetunreach" in text || "ehostunreach" in text || "unreachable" in text || "no route" in text -> Unreachable
                    "connection reset" in text || "econnreset" in text || "broken pipe" in text -> Reset
                    error is SSLException -> NotVyu
                    else -> Other
                }
            }
        }
    }

    /** One attempt's end as a failure; null for one that does not count (another machine at a LAN address). */
    fun classify(end: End, candidate: Candidate, vpnActive: Boolean?): Failure? {
        val vpnAddress = candidate.kind == MacAddress.VPN || isVPNAddress(candidate.host)
        return when (end) {
            End.WrongKey -> if (candidate.kind == MacAddress.LAN && !isVPNAddress(candidate.host)) null else Failure.WRONG_MAC
            End.KeyRefused -> Failure.REVOKED
            End.ClosedAfterHandshake -> Failure.DROPPED
            is End.Goodbye -> when (end.reason) {
                GoodbyeMessage.REMOVED -> Failure.REVOKED
                GoodbyeMessage.REMOTE_OFF -> Failure.REMOTE_OFF
                GoodbyeMessage.BUSY -> Failure.BUSY
                else -> Failure.REFUSED
            }
            End.Refused, End.Reset -> Failure.REFUSED
            End.NameNotFound -> if (isTailscaleName(candidate.host)) Failure.VPN_OFF else Failure.NAME_NOT_FOUND
            End.NotVyu -> Failure.NOT_VYU
            End.Timeout, End.NoWindowList, End.Unreachable -> if (vpnAddress && vpnActive == false) Failure.VPN_OFF else Failure.NO_ANSWER
            End.Other -> Failure.NO_ANSWER
        }
    }

    object IPv4 {
        /** Four decimal octets, nothing else. */
        fun parse(s: String): IntArray? {
            val parts = s.split('.')
            if (parts.size != 4) return null
            return IntArray(4) { i ->
                val p = parts[i]
                if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
                p.toInt().takeIf { it <= 255 } ?: return null
            }
        }

        fun sameNetwork(a: IntArray, b: IntArray, prefix: Int): Boolean {
            if (a.size != 4 || b.size != 4 || prefix !in 1..32) return false
            var bits = prefix
            for (i in 0 until 4) {
                val n = bits.coerceIn(0, 8)
                val mask = if (n == 0) 0 else (0xFF shl (8 - n)) and 0xFF
                if ((a[i] and mask) != (b[i] and mask)) return false
                bits -= 8
            }
            return true
        }
    }
}

/** A remote session's way in, for the Settings panel's line and the frame rate (iOSClient/StreamClient.swift's RemoteRoute). */
sealed interface RemoteRoute {
    /** Through a tunnel: the VPN's service name when the winning address carried one. */
    data class Vpn(val service: String?) : RemoteRoute

    /** An internet-kind address (a port forward). */
    data object Internet : RemoteRoute

    /** Anything else: an address reached directly (a test host's loopback, a LAN address). */
    data object ByAddress : RemoteRoute

    /** Through a VPN or over the internet the device asks for at most 60 fps. */
    val capsFrameRate: Boolean get() = this != ByAddress

    companion object {
        fun of(winner: RemoteDialPolicy.Candidate, usedTunnel: Boolean): RemoteRoute {
            val service = if (winner.kind == MacAddress.VPN && winner.via.isNotEmpty() && !winner.via.startsWith("VPN (")) winner.via else null
            return when {
                usedTunnel -> Vpn(service)
                winner.kind == MacAddress.INTERNET -> Internet
                else -> ByAddress
            }
        }

        /** Whether the interface a socket's local address is on is a VPN's (Tailscale on Android: tun0). */
        fun isTunnelInterface(name: String?): Boolean =
            name != null && listOf("tun", "ppp", "ipsec", "wg").any { name.startsWith(it) }
    }
}
