package app.sill.protocol.policy

import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
import app.sill.protocol.saved.splitHostPort

/**
 * The connect screen's rows (spec §6, §12): the Macs this network lists, each labelled by RowPolicy,
 * then a "Remote" row for each saved Mac it does not list and that has something to dial (kind 18's
 * addresses, or where it was reached), which a tap dials from afar, pinned to that Mac's own key
 * (RemoteDialPolicy). A Remote row waits until the network has been browsed for [REMOTE_AFTER_MS], so
 * a Mac at home shows as its network row first. A guest is never saved, so never a Remote row.
 */
object ConnectRows {
    const val REMOTE_AFTER_MS = 3_000L

    sealed interface Row {
        data class Lan(val found: FoundRow, val label: RowLabel) : Row

        /** A saved Mac this network does not list, with something to dial: a tap dials it from afar. */
        data class Remote(val mac: SavedMac) : Row
    }

    /**
     * The network's rows in [found]'s order; then, once it has been browsed for [REMOTE_AFTER_MS]
     * ([browsingForMs], 0 while it is not), every saved Mac that has not removed this device, has an
     * address or a place it was reached, and whose tag no row carries, the most recently connected first.
     * [guest] only labels its own row.
     */
    fun rows(found: List<FoundRow>, saved: SavedMacs, browsingForMs: Long, guest: GuestMac? = null): List<Row> {
        val lan = found.map { Row.Lan(it, RowPolicy.label(it, saved, guest)) }
        if (browsingForMs < REMOTE_AFTER_MS) return lan
        val tags = found.mapNotNull { it.txt[RecognitionTag.TXT_KEY] }
        val away = saved.macs
            .filter { mac -> !mac.revoked && tags.none(mac::matchesTag) && (mac.addresses.isNotEmpty() || mac.reached.isNotEmpty()) }
            .sortedByDescending { it.lastConnectedAt ?: it.pairedAt }
            .map { Row.Remote(it) }
        return lan + away
    }

    /** The row's glyph (spec Q9): a laptop's for "laptop", a desktop's for any other value, an unknown one and none. */
    fun isLaptop(form: String?): Boolean = form == "laptop"

    /**
     * Until Task 13's remote dial: where a Remote row, and a reconnect to a Mac this network does not list, dial: every address in
     * [SavedMac.reached] (newest first; [SavedMac.lastWorked] alone in a record from before the list),
     * split back into its host and port ([splitHostPort]), in order, each once; one that does not read
     * is skipped. StreamClient tries them in turn, pinned to the Mac's key.
     */
    fun dialList(mac: SavedMac): List<Pair<String, Int>> {
        val reached = mac.reached.mapNotNull(::splitHostPort)
        // Kind 18's addresses follow, so a Mac never reached but with addresses still has a dial (Task 13 orders both by RemoteDialPolicy).
        val advertised = mac.addresses.map { it.host to (it.port ?: mac.remotePort ?: RemoteDialPolicy.DEFAULT_PORT) }
        val seen = HashSet<String>()
        return (reached + advertised).filter { seen.add(it.first.lowercase() + ":" + it.second) }
    }
}
