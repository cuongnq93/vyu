package app.sill.protocol.policy

import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
import app.sill.protocol.saved.splitHostPort

/**
 * The connect screen's rows (spec §6, §12): the Macs this network lists, each labelled by RowPolicy,
 * then a "Saved" row for each saved Mac it does not list, which a tap dials where that Mac was last
 * reached (a Mac paired by address is otherwise typed again every time). A saved row waits until the
 * network has been browsed for [SAVED_AFTER_MS], so a Mac at home shows as its network row rather
 * than as a saved row first (iOS's Remote rows, after the network's 3 s). Until plan 5 makes these
 * the "Remote" rows, dialed in RemoteDialPolicy's order, a saved row tries every address that
 * worked ([dialList]).
 */
object ConnectRows {
    const val SAVED_AFTER_MS = 3_000L

    sealed interface Row {
        data class Lan(val found: FoundRow, val label: RowLabel) : Row

        /** A saved Mac this network does not list. */
        data class Saved(val mac: SavedMac) : Row
    }

    /**
     * The network's rows in [found]'s order; then, once it has been browsed for [SAVED_AFTER_MS]
     * ([browsingForMs], 0 while it is not), every saved Mac that was reached once ([SavedMac.lastWorked]),
     * has not removed this device, and whose tag no row carries, the most recently connected first.
     */
    fun rows(found: List<FoundRow>, saved: SavedMacs, browsingForMs: Long): List<Row> {
        val lan = found.map { Row.Lan(it, RowPolicy.label(it, saved)) }
        if (browsingForMs < SAVED_AFTER_MS) return lan
        val tags = found.mapNotNull { it.txt[RecognitionTag.TXT_KEY] }
        val away = saved.macs
            .filter { mac -> mac.lastWorked != null && !mac.revoked && tags.none(mac::matchesTag) }
            .sortedByDescending { it.lastConnectedAt ?: it.pairedAt }
            .map { Row.Saved(it) }
        return lan + away
    }

    /**
     * Where a saved row, and a reconnect to a Mac this network does not list, dial: every address in
     * [SavedMac.reached] (newest first; [SavedMac.lastWorked] alone in a record from before the list),
     * split back into its host and port ([splitHostPort]), in order, each once; one that does not read
     * is skipped. StreamClient tries them in turn, pinned to the Mac's key.
     */
    fun dialList(mac: SavedMac): List<Pair<String, Int>> = mac.reached.mapNotNull(::splitHostPort).distinct()
}
