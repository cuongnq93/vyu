package app.sill.protocol.saved

import app.sill.protocol.Outcome
import app.sill.protocol.model.MacAddress
import app.sill.protocol.pairing.AddressParser
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.ParsedAddress
import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.pairing.SafeText
import app.sill.protocol.policy.MacInfoAcceptance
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
     * to its key (ConnectRows.dialList). Empty in a record from before the list, which [reached] reads
     * from [lastWorked]. The bridge until RemoteDialPolicy dials kind 18's addresses (plan 5).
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
     * any older entry at the same host whatever its port (Sill.app's home door takes a new port at each
     * launch, which must not push another host, Tailscale's, out). Hosts are compared as [splitHostPort]
     * reads them, an IPv6 one without its brackets, any case.
     */
    fun reachedAt(hostPort: String): SavedMac {
        val host = splitHostPort(hostPort)?.first
        val older = reached.filter { it != hostPort && (host == null || splitHostPort(it)?.first?.equals(host, ignoreCase = true) != true) }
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
     * the Mac itself: none is kept, loopback only with [allowLoopback] (Sill check and the CLI, against a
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
