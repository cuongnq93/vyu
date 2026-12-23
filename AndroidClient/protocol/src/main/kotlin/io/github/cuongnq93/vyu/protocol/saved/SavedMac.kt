package io.github.cuongnq93.vyu.protocol.saved

import io.github.cuongnq93.vyu.protocol.Outcome
import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.pairing.AddressParser
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.ParsedAddress
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.pairing.SafeText
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import kotlinx.serialization.Serializable

/**
 * A Mac this device paired with (iOSClient's SavedMacs, spec §5): its key, the recognition key its
 * Bonjour tag is made with, and where it was last reached. Times are seconds since 1970.
 */
@Serializable
data class SavedMac(
    val macID: String,
    /** Base64url of the Mac's SPKI SHA-256: what every session to it pins. */
    val fingerprint: String,
    val name: String,
    /** Base64url, 32 bytes. */
    val recognitionKey: String,
    val bonjourName: String? = null,
    val pairedAt: Double,
    val lastConnectedAt: Double? = null,
    /** From kind 18 (plan 4). */
    val remotePort: Int? = null,
    val addresses: List<MacAddress> = emptyList(),
    val issuedAt: Double? = null,
    /** Where the last session reached it, as [hostPort] writes it: [worked]'s first, kept for older readers. */
    val lastWorked: String? = null,
    /** The Mac removed this device: its rows read "Not paired", and an ask pins this key. */
    val revoked: Boolean = false,
    /**
     * Where sessions reached it, newest first, one entry per host (its newest port), at most
     * [MAX_WORKED], as [hostPort] writes them: its saved row and the reconnect try each in turn, pinned
     * to its key, among kind 18's addresses (RemoteDialPolicy.candidatesFor). Empty in a record from
     * before the list, which [reached] reads from [lastWorked].
     */
    val worked: List<String> = emptyList(),
    /** What kind of Mac its kind 18 last said (laptop, mini, imac, studio, pro, desktop): the row's glyph. */
    val form: String? = null,
) {
    val fingerprintBytes: ByteArray get() = Base64Url.decode(fingerprint) ?: ByteArray(0)
    val recognitionKeyBytes: ByteArray get() = Base64Url.decode(recognitionKey) ?: ByteArray(0)

    /** Where sessions reached it, newest first: [worked], or [lastWorked] alone for a record from before the list. */
    val reached: List<String> get() = worked.ifEmpty { listOfNotNull(lastWorked) }

    /**
     * A session reached it at [hostPort]: that address first in [worked] and in [lastWorked], in place of
     * any older entry at the same host whatever its port (Vyu.app's home door takes a new port at each
     * launch, which must not push another host, Tailscale's, out). Hosts are compared as [splitHostPort]
     * reads them, in [canonicalHost]'s form: any case, an IPv6 one however it is written.
     */
    fun reachedAt(hostPort: String): SavedMac {
        val host = splitHostPort(hostPort)?.first
        val older = reached.filter { it != hostPort && (host == null || splitHostPort(it)?.first?.let(::canonicalHost) != canonicalHost(host)) }
        return copy(lastWorked = hostPort, worked = (listOf(hostPort) + older).take(MAX_WORKED))
    }

    /** Whether a Bonjour row's tag `r` was made with this Mac's recognition key. */
    fun matchesTag(tag: String): Boolean = RecognitionTag.matches(tag, recognitionKeyBytes)

    companion object {
        /** How many addresses [worked] keeps. */
        const val MAX_WORKED = 4
    }
}

/** Every saved Mac, the newest pairing last. Immutable: a change returns a new list. */
data class SavedMacs(val macs: List<SavedMac> = emptyList()) {
    fun byMacID(macID: String): SavedMac? = macs.firstOrNull { it.macID == macID }

    fun byFingerprint(fingerprint: ByteArray): SavedMac? = macs.firstOrNull { it.fingerprintBytes.contentEquals(fingerprint) }

    /**
     * The Mac a session reached at [hostPort]: the one whose last session was there, else one that was
     * reached there before ([SavedMac.worked]), the newest pairing first; a revoked one too (its key
     * pins the ask).
     */
    fun byAddress(hostPort: String): SavedMac? =
        macs.lastOrNull { it.lastWorked == hostPort } ?: macs.lastOrNull { hostPort in it.reached }

    /** The Mac a row's tag names, the newest first; a revoked one too. */
    fun byTag(tag: String): SavedMac? = macs.lastOrNull { it.matchesTag(tag) }

    /** [mac] saved: it replaces the record with its Mac ID (pairing again), else joins the end. */
    fun paired(mac: SavedMac): SavedMacs = SavedMacs(macs.filter { it.macID != mac.macID } + mac)

    /**
     * A pairing's record [new] saved over what this device knew of that Mac (Swift's SavedMacs.adding and
     * replacingNewKey): the record of its Mac ID (pairing again), else the one [replaces] names (a Mac set up
     * again, which answered with another key and was paired by its code in its place: that record goes)
     * gives what is still true of the computer and the pairing does not say itself: its Bonjour name, the
     * addresses and port its kind 18 gave, its form, and where it was reached (after [new]'s own, every dial
     * of them pinned to the new key). Nothing of the old key's own: kind 18's date, a session's time, a removal.
     */
    fun pairing(new: SavedMac, replaces: String? = null): SavedMacs {
        val old = replaces?.takeIf { it != new.macID }?.let(::byMacID)
        val base = byMacID(new.macID) ?: old
        val merged = if (base == null) new else {
            var m = new.copy(
                bonjourName = new.bonjourName ?: base.bonjourName,
                addresses = new.addresses.ifEmpty { base.addresses },
                remotePort = new.remotePort ?: base.remotePort,
                form = new.form ?: base.form,
                worked = base.reached,
                lastWorked = base.reached.firstOrNull(),
            )
            for (hp in new.reached.reversed()) m = m.reachedAt(hp)
            m
        }
        return SavedMacs(macs.filter { it.macID != new.macID && it.macID != old?.macID } + merged)
    }

    fun updated(macID: String, change: (SavedMac) -> SavedMac): SavedMacs =
        SavedMacs(macs.map { if (it.macID == macID) change(it) else it })

    fun removed(macID: String): SavedMacs = SavedMacs(macs.filter { it.macID != macID })
}

/** "host:port", an IPv6 host (scoped or not) in brackets: what [SavedMac.lastWorked] and [SavedMac.worked] keep. */
fun hostPort(host: String, port: Int): String = if (':' in host) "[$host]:$port" else "$host:$port"

/**
 * [hostPort]'s text split back into its host and port ("host:port", or "[v6]:port" with any scope
 * kept, which AddressParser refuses), or null when it does not read.
 */
fun splitHostPort(text: String): Pair<String, Int>? {
    val host: String
    val port: String
    if (text.startsWith("[")) {
        val close = text.indexOf("]:")
        if (close < 0) return null
        host = text.substring(1, close)
        port = text.substring(close + 2)
    } else {
        val colon = text.indexOf(':')
        if (colon < 0 || colon != text.lastIndexOf(':')) return null
        host = text.substring(0, colon)
        port = text.substring(colon + 1)
    }
    if (host.isEmpty() || port.isEmpty() || port.length > 5 || !port.all { it in '0'..'9' }) return null
    return port.toInt().takeIf { it in 1..65535 }?.let { host to it }
}

private val FORMS = setOf("laptop", "mini", "imac", "studio", "pro", "desktop")

/** A verified kind 18 laid over this record (MacInfoAcceptance.Verdict.Accepted; SavedMacs.refreshed in Swift). */
fun SavedMac.applying(accepted: MacInfoAcceptance.Verdict.Accepted): SavedMac {
    val info = accepted.info
    val name = SafeText.label(info.name).ifEmpty { name }
    return copy(
        name = name,
        remotePort = info.remotePort.takeIf { it in 1..65535 } ?: remotePort,
        // The Mac sends none while Remote Access is off (and none before its first look at its networks):
        // a device that took that at home would have nothing to dial once away.
        addresses = if (info.remoteAccess && accepted.addresses.isNotEmpty()) accepted.addresses.map { it.copy(kind = SafeText.label(it.kind), via = SafeText.label(it.via)) } else addresses,
        form = info.form?.let { if (it in FORMS) it else "desktop" } ?: form,
        issuedAt = info.issuedAt,
    )
}

/** The addresses a saved Mac keeps (SavedMacs.keepable and filtered in Swift). */
object SavedAddresses {
    /** At most this many from one kind 18. */
    const val MAX = 16

    /**
     * Link-local and zone-scoped addresses only work on the network they came from, and loopback only on
     * the Mac itself: none is kept, loopback only with [allowLoopback] (Vyu check and the CLI, against a
     * test host). The host as AddressParser reads it, without a port; a name is never taken for an IP.
     */
    fun keepable(host: String, allowLoopback: Boolean): Boolean {
        val parsed = (AddressParser.parse(host) as? Outcome.Ok)?.value ?: return false
        if (parsed.port != null) return false
        val h = parsed.host.lowercase()
        if (parsed.kind == ParsedAddress.Kind.NAME && (h.endsWith(".localhost") || h.endsWith(".localhost."))) return allowLoopback
        return when (parsed.kind) {
            ParsedAddress.Kind.IPV4 -> when {
                h.startsWith("169.254.") -> false
                h.startsWith("127.") -> allowLoopback
                h.startsWith("0.") || h == "255.255.255.255" -> false
                (h.substringBefore('.').toIntOrNull() ?: 0) in 224..239 -> false
                else -> true
            }
            ParsedAddress.Kind.IPV6 -> when {
                isLinkLocal6(h) -> false
                h == "::1" -> allowLoopback
                h == "::" -> false
                h.startsWith("ff") && h.substringBefore(':').length == 4 -> false
                else -> true
            }
            ParsedAddress.Kind.NAME -> if (h == "localhost" || h == "localhost.") allowLoopback else true
        }
    }

    /** The first group of an IPv6 address as ntop writes it, unpadded: fe80 to febf is link-local, and fe8 alone (0x0fe8) is not. */
    private fun isLinkLocal6(h: String): Boolean {
        val first = h.substringBefore(':')
        return first.length == 4 && first.toIntOrNull(16)?.let { it in 0xfe80..0xfebf } == true
    }

    fun filtered(addresses: List<MacAddress>, allowLoopback: Boolean): List<MacAddress> =
        addresses.filter { (it.port == null || it.port in 1..65535) && keepable(it.host, allowLoopback) }.take(MAX)
}

/**
 * A host as one text however it is written, for telling two hosts apart: lower case, and an IPv6 literal
 * (scoped or not) in full, each group without leading zeros ("FE80::0001%wlan0" is "fe80:0:0:0:0:0:0:1%wlan0",
 * as "fe80::1%wlan0" is). Anything that does not read as IPv6 is only lower-cased.
 */
fun canonicalHost(host: String): String {
    val lower = host.lowercase()
    if (':' !in lower) return lower
    val scope = lower.indexOf('%').let { if (it < 0) "" else lower.substring(it) }
    val address = lower.removeSuffix(scope)
    val groups = ipv6Groups(address) ?: return lower
    return groups.joinToString(":") { it.toString(16) } + scope
}

/** An IPv6 literal's eight groups, or null when it does not read as one. */
private fun ipv6Groups(text: String): List<Int>? {
    if (text.isEmpty()) return null
    val halves = text.split("::")
    if (halves.size > 2) return null
    fun groups(part: String, last: Boolean): List<Int>? {
        if (part.isEmpty()) return emptyList()
        val pieces = part.split(':')
        val out = ArrayList<Int>()
        for ((i, p) in pieces.withIndex()) {
            if (last && i == pieces.lastIndex && '.' in p) {
                val v4 = RemoteDialPolicy.IPv4.parse(p) ?: return null
                out += (v4[0] shl 8) or v4[1]
                out += (v4[2] shl 8) or v4[3]
            } else {
                if (p.isEmpty() || p.length > 4 || !p.all { it in '0'..'9' || it in 'a'..'f' }) return null
                out += p.toInt(16)
            }
        }
        return out
    }
    return if (halves.size == 2) {
        val head = groups(halves[0], last = false) ?: return null
        val tail = groups(halves[1], last = true) ?: return null
        if (head.size + tail.size > 7) return null
        head + List(8 - head.size - tail.size) { 0 } + tail
    } else {
        groups(halves[0], last = true)?.takeIf { it.size == 8 }
    }
}
