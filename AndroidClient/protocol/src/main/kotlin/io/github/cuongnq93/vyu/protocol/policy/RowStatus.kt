package io.github.cuongnq93.vyu.protocol.policy

/** The chip on a connect-screen row (design/android/components/MacRow.md): what a tap on the row will do, in five looks. */
enum class RowStatus { PAIRED, NOT_PAIRED, OPEN, NEEDS_UPDATE, REMOTE }

/** What the connect screen's status line offers beside its words. */
sealed interface StatusAction {
    /** "Pair": a tap on the row [rowKey] again, which asks. */
    data class Pair(val rowKey: String) : StatusAction
}

/** The pure rules behind RowUi.status and UiState.statusAction. */
object RowStatuses {
    /** A Mac the network lists, by its [RowPolicy] label. Saved Macs the network does not list are [RowStatus.REMOTE]: dialed from afar. */
    fun of(label: RowLabel): RowStatus = when (label) {
        is RowLabel.Paired -> RowStatus.PAIRED
        is RowLabel.NotPaired -> RowStatus.NOT_PAIRED
        RowLabel.Open -> RowStatus.OPEN
        RowLabel.NeedsUpdate -> RowStatus.NEEDS_UPDATE
        is RowLabel.Guest -> RowStatus.PAIRED
    }

    /**
     * The action beside the words a session ended with: a Mac that removed this device, or that now asks
     * devices to pair, is paired again from its row [rowKey] (null: no row to tap, no button).
     */
    fun actionAfter(words: GoodbyePolicy.Words, rowKey: String?): StatusAction? = when (words) {
        GoodbyePolicy.Words.REMOVED, GoodbyePolicy.Words.PAIRING_REQUIRED -> rowKey?.let(StatusAction::Pair)
        else -> null
    }
}
