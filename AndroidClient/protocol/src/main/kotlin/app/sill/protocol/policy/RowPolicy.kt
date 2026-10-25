package app.sill.protocol.policy

import app.sill.protocol.pairing.HomeDoor
import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs

/** One Bonjour row as the browser resolved it: the service's name and its TXT record (a key without a value maps to null). */
data class FoundRow(val serviceName: String, val txt: Map<String, String?>)

/** What a row is to this device (spec §6), and so what a tap on it does. */
sealed interface RowLabel {
    /** A saved Mac's tag: a tap opens a session pinned to its key. */
    data class Paired(val mac: SavedMac) : RowLabel

    /** Pair first: a tap asks. [revoked] is a saved Mac that removed this device, whose key the ask pins. */
    data class NotPaired(val revoked: SavedMac?) : RowLabel

    /** `p=0`: any device connects, still over TLS. */
    data object Open : RowLabel

    /** No `p`: a plain door, which this client never dials. */
    data object NeedsUpdate : RowLabel
}

/** The label of each row (iOSClient's DiscoveryPolicy.rowMac, spec §6). By the tag alone, never by the name: a name proves nothing. */
object RowPolicy {
    fun label(row: FoundRow, saved: SavedMacs): RowLabel {
        val door = HomeDoor.of(row.txt)
        if (door == HomeDoor.PLAIN) return RowLabel.NeedsUpdate
        val mac = row.txt[RecognitionTag.TXT_KEY]?.let { saved.byTag(it) }
        if (mac != null && !mac.revoked) return RowLabel.Paired(mac)
        if (door == HomeDoor.OPEN) return RowLabel.Open
        return RowLabel.NotPaired(mac?.takeIf { it.revoked })
    }
}
