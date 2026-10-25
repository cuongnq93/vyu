package app.sill.protocol.saved

import app.sill.protocol.model.MacAddress
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.RecognitionTag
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
    /** Where the last session reached it, as [hostPort] writes it. */
    val lastWorked: String? = null,
    /** The Mac removed this device: its rows read "Not paired", and an ask pins this key. */
    val revoked: Boolean = false,
) {
    val fingerprintBytes: ByteArray get() = Base64Url.decode(fingerprint) ?: ByteArray(0)
    val recognitionKeyBytes: ByteArray get() = Base64Url.decode(recognitionKey) ?: ByteArray(0)

    /** Whether a Bonjour row's tag `r` was made with this Mac's recognition key. */
    fun matchesTag(tag: String): Boolean = RecognitionTag.matches(tag, recognitionKeyBytes)
}

/** Every saved Mac, the newest pairing last. Immutable: a change returns a new list. */
data class SavedMacs(val macs: List<SavedMac> = emptyList()) {
    fun byMacID(macID: String): SavedMac? = macs.firstOrNull { it.macID == macID }

    fun byFingerprint(fingerprint: ByteArray): SavedMac? = macs.firstOrNull { it.fingerprintBytes.contentEquals(fingerprint) }

    /** The Mac whose last session was at [hostPort], the newest first; a revoked one too (its key pins the ask). */
    fun byAddress(hostPort: String): SavedMac? = macs.lastOrNull { it.lastWorked == hostPort }

    /** The Mac a row's tag names, the newest first; a revoked one too. */
    fun byTag(tag: String): SavedMac? = macs.lastOrNull { it.matchesTag(tag) }

    /** [mac] saved: it replaces the record with its Mac ID (pairing again), else joins the end. */
    fun paired(mac: SavedMac): SavedMacs = SavedMacs(macs.filter { it.macID != mac.macID } + mac)

    fun updated(macID: String, change: (SavedMac) -> SavedMac): SavedMacs =
        SavedMacs(macs.map { if (it.macID == macID) change(it) else it })

    fun removed(macID: String): SavedMacs = SavedMacs(macs.filter { it.macID != macID })
}

/** "host:port", an IPv6 host (scoped or not) in brackets: what [SavedMac.lastWorked] keeps. */
fun hostPort(host: String, port: Int): String = if (':' in host) "[$host]:$port" else "$host:$port"
