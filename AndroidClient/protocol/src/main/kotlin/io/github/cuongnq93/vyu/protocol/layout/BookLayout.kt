package io.github.cuongnq93.vyu.protocol.layout

import io.github.cuongnq93.vyu.protocol.input.KeySlot
import io.github.cuongnq93.vyu.protocol.input.MacKeyboard
import kotlin.math.floor
import kotlin.math.min

/**
 * The book (design/android/layout.md "Book", components/Postures.md): the Vyu bar across the top,
 * [BAR] tall, its controls in two groups clear of the fold (or one group without a fold); the picture
 * 16:10 at the top of the room under it, the black to spare below, where the first-run hint goes on
 * the left page; and, on demand, the Mac keyboard anchored at the bottom over the picture, split at
 * the fold (MacKeyboard.splitRows) so no key lies within FOLD_CLEAR of it. In dp from the stream
 * screen's top left; [band] in the same coordinates.
 */
class BookLayout(val width: Float, val height: Float, val band: ClosedFloatingPointRange<Float>?) {
    val bar = LayoutRect(0f, 0f, width, BAR)
    val pane: LayoutRect
    val leftGroup: LayoutRect
    val rightGroup: LayoutRect?
    val hint: LayoutRect?
    val keyboard: LayoutRect
    val unit: Float
    val placements: List<List<KeyPlacement>>

    init {
        val roomHeight = (height - BAR).coerceAtLeast(0f)
        val paneHeight = min(roomHeight, floor(width / StreamLayout.PICTURE_ASPECT))
        pane = LayoutRect(0f, BAR, width, paneHeight)
        val clear = StreamLayout.FOLD_CLEAR
        val leftEnd = band?.let { it.start - clear } ?: (width - MARGIN)
        leftGroup = LayoutRect(MARGIN, 0f, leftEnd - MARGIN, BAR)
        rightGroup = band?.let { LayoutRect(it.endInclusive + clear, 0f, width - MARGIN - (it.endInclusive + clear), BAR) }
        val spare = roomHeight - paneHeight
        hint = if (spare >= HINT_MIN) LayoutRect(MARGIN, pane.bottom, leftEnd - MARGIN, spare) else null

        keyboard = LayoutRect(0f, height - KEYBOARD_HEIGHT, width, KEYBOARD_HEIGHT)
        val top = keyboard.top + KEYBOARD_PAD
        val pitch = DeckGeometry.KEY_HEIGHT + DeckGeometry.KEY_GAP
        if (band == null) {
            unit = min(UNIT_MAX, (width - 2 * MARGIN + DeckGeometry.KEY_GAP) / MacKeyboard.ROW_UNITS)
            val rowWidth = MacKeyboard.ROW_UNITS * unit - DeckGeometry.KEY_GAP
            placements = DeckGeometry.place(MacKeyboard.rows, (width - rowWidth) / 2, top, unit, DeckGeometry.KEY_HEIGHT, pitch)
        } else {
            val leftRoom = band.start - clear - MARGIN
            val rightRoom = width - MARGIN - (band.endInclusive + clear)
            fun units(half: List<KeySlot>) = half.sumOf { it.widthU.toDouble() }.toFloat()
            val leftMost = MacKeyboard.splitRows.maxOf { units(it.first) }
            val rightMost = MacKeyboard.splitRows.maxOf { units(it.second) }
            unit = minOf(UNIT_MAX, (leftRoom + DeckGeometry.KEY_GAP) / leftMost, (rightRoom + DeckGeometry.KEY_GAP) / rightMost)
            placements = MacKeyboard.splitRows.mapIndexed { r, (left, right) ->
                val y = top + r * pitch
                val leftStart = band.start - clear - (units(left) * unit - DeckGeometry.KEY_GAP)
                val l = DeckGeometry.place(listOf(left), leftStart, y, unit, DeckGeometry.KEY_HEIGHT, pitch).single()
                val rr = DeckGeometry.place(listOf(right), band.endInclusive + clear, y, unit, DeckGeometry.KEY_HEIGHT, pitch).single()
                l + rr
            }
        }
    }

    companion object {
        /** size-book-bar */
        const val BAR = 56f
        const val MARGIN = 16f
        /** The hint needs this much black under the picture. */
        const val HINT_MIN = 24f
        /** The keyboard's room: 12 above and below five rows of 38 with gaps of 4. */
        const val KEYBOARD_PAD = 12f
        const val KEYBOARD_HEIGHT = KEYBOARD_PAD * 2 + DeckGeometry.KEYS
        /** A key unit no wider than Fold8 Ultra's deck's (size-key-unit-ultra), so a tablet's keys stay keys. */
        const val UNIT_MAX = 57.3f
    }
}
