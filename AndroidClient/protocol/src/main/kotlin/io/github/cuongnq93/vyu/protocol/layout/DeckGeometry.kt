package io.github.cuongnq93.vyu.protocol.layout

import io.github.cuongnq93.vyu.protocol.input.KeySlot
import io.github.cuongnq93.vyu.protocol.input.MacKeyboard
import kotlin.math.min

/** A slot of the Mac keyboard and where it goes, in dp. */
data class KeyPlacement(val slot: KeySlot, val rect: LayoutRect)

/**
 * The deck, a laptop's bottom half (design/android/layout.md "Laptop", components/DeckRedline.md),
 * from the fold's bottom edge to the screen's: FOLD_CLEAR empty, the Vyu bar, the five rows of
 * keys, the trackpad between the palm rests, a bottom margin; [MARGIN] at either side. At Fold8's
 * 704 × 466 these are the redline's 12 · 40 · 8 · 206 · 14 · 174 · 12, 1u = 46.6 dp and the trackpad
 * 280 × 174 at x 212. A taller deck gives its extra height to the trackpad (16:10-ish, at most half
 * the keys' width, centred in its room); a shorter one first shrinks the trackpad to
 * [MIN_TRACKPAD], then everything vertical in proportion ([scale]), and drops the trackpad when
 * that would go below [SCALE_WITHOUT_TRACKPAD] (only Vyu check's stand-in hinge on a phone on its
 * side gets there). Rects in dp from the deck region's top left.
 */
class DeckGeometry(val width: Float, val height: Float) {
    val scale: Float
    val unit: Float
    val keyHeight: Float
    val pitch: Float
    val bar: LayoutRect
    val keys: LayoutRect
    val trackpad: LayoutRect?
    val placements: List<List<KeyPlacement>>

    init {
        val keyAreaWidth = (width - 2 * MARGIN).coerceAtLeast(0f)
        unit = (keyAreaWidth + KEY_GAP) / MacKeyboard.ROW_UNITS
        val room = (height - StreamLayout.FOLD_CLEAR - BOTTOM).coerceAtLeast(0f)
        val fixed = BAR + BAR_GAP + KEYS + KEYS_GAP
        val padRoom: Float
        if (room - fixed >= MIN_TRACKPAD) {
            scale = 1f
            padRoom = room - fixed
        } else {
            val shrunk = (room - MIN_TRACKPAD) / fixed
            if (shrunk >= SCALE_WITHOUT_TRACKPAD) {
                scale = shrunk
                padRoom = MIN_TRACKPAD
            } else {
                scale = min(1f, room / fixed)
                padRoom = 0f
            }
        }
        keyHeight = KEY_HEIGHT * scale
        pitch = (KEY_HEIGHT + KEY_GAP) * scale
        bar = LayoutRect(MARGIN, StreamLayout.FOLD_CLEAR, keyAreaWidth, BAR * scale)
        val keysTop = bar.bottom + BAR_GAP * scale
        keys = LayoutRect(MARGIN, keysTop, keyAreaWidth, 5 * keyHeight + 4 * KEY_GAP * scale)
        trackpad = if (padRoom > 0f) {
            val zoneTop = keys.bottom + KEYS_GAP * scale
            val w = min(padRoom * PAD_ASPECT, keyAreaWidth * PAD_MAX_SHARE)
            val h = w / PAD_ASPECT
            LayoutRect((width - w) / 2, zoneTop + (padRoom - h) / 2, w, h)
        } else {
            null
        }
        placements = place(MacKeyboard.rows, MARGIN, keysTop, unit, keyHeight, pitch)
    }

    companion object {
        const val MARGIN = 16f
        const val BAR = 40f
        const val BAR_GAP = 8f
        const val KEY_HEIGHT = 38f
        const val KEY_GAP = 4f
        /** Five rows of 38 with four gaps of 4. */
        const val KEYS = 206f
        const val KEYS_GAP = 14f
        const val BOTTOM = 12f
        const val MIN_TRACKPAD = 96f
        const val SCALE_WITHOUT_TRACKPAD = 0.6f
        const val PAD_ASPECT = 280f / 174f
        const val PAD_MAX_SHARE = 0.5f

        /** [rows] laid left to right from [left], row by row from [top]: each slot n·unit wide less the gap. */
        fun place(rows: List<List<KeySlot>>, left: Float, top: Float, unit: Float, keyHeight: Float, pitch: Float): List<List<KeyPlacement>> =
            rows.mapIndexed { r, row ->
                var x = left
                row.map { slot ->
                    KeyPlacement(slot, LayoutRect(x, top + r * pitch, slot.widthU * unit - KEY_GAP, keyHeight)).also { x += slot.widthU * unit }
                }
            }
    }
}
