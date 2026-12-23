package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.pairing.HomeDoor
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs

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

    /** The guest's Mac, by the Bonjour name of the row it paired at: a tap opens a session pinned to the guest's key. */
    data class Guest(val guest: GuestMac) : RowLabel
}

/**
 * The label of each row (iOSClient's DiscoveryPolicy.rowMac, rowDoor and homeDial, spec §6). A row is a
 * saved Mac by its tag alone, never by its name: a name proves nothing. But a name can still take
 * something away: an open door (`p=0`) under a saved Mac's Bonjour name, a revoked one's too, whose
 * tag names none of them (or that carries none) is dialed as one that requires pairing, so a
 * look-alike that took the Mac's name must prove itself with the code rather than get the session,
 * and every keystroke, a tap meant for the Mac. iOS takes a row with no tag at all under a saved
 * Mac's name as that Mac, pinned to its key; here it asks, as this client takes no Mac by its name.
 */
object RowPolicy {
    fun label(row: FoundRow, saved: SavedMacs, guest: GuestMac? = null): RowLabel {
        val door = HomeDoor.of(row.txt)
        if (door == HomeDoor.PLAIN) return RowLabel.NeedsUpdate
        val mac = row.txt[RecognitionTag.TXT_KEY]?.let { saved.byTag(it) }
        // A Mac that removed this device asks, pinned to its key, whatever its door.
        if (mac != null) return if (mac.revoked) RowLabel.NotPaired(mac) else RowLabel.Paired(mac)
        // The guest's Mac by its row's name alone, pinned to the guest's key (iOS guestRow): its tag names no
        // saved Mac and no saved Mac has the name, so a look-alike that took a saved Mac's name never gets it.
        if (guest?.bonjourName != null && guest.bonjourName == row.serviceName &&
            saved.macs.none { it.bonjourName == row.serviceName }
        ) return RowLabel.Guest(guest)
        if (door == HomeDoor.OPEN && saved.macs.none { it.bonjourName == row.serviceName }) return RowLabel.Open
        return RowLabel.NotPaired(null)
    }
}
