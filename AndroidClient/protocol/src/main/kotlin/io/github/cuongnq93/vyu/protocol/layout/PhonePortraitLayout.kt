package io.github.cuongnq93.vyu.protocol.layout

import kotlin.math.floor
import kotlin.math.max

/** A rectangle in dp, from the top left of what it is measured in. */
data class LayoutRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * Where everything goes on a phone held upright (spec §11): iOSClient/PhonePortraitLayout.swift's
 * standard arrangement (no Larger Picture, no Menus button). The picture in a fixed 16:10 pane at
 * the top, then row 1 (Apps, Aa, Keyboard, Desktop, Settings, widened to the row), row 2 (the window
 * strip), row 3 (esc, tab, ctrl, opt, cmd, shift), and the trackpad in everything left. Every
 * rectangle is a function of the stream screen's size alone, the window less its top inset down to
 * its bottom edge: the soft keyboard and the bottom inset are ignored, so nothing moves when the
 * streamed window changes shape (a 16:9 one gets black bars above and below) or the keyboard comes
 * up (it covers the trackpad; row 1, with the Keyboard button, stays above it). The vertical rhythm
 * is iOS's approved mockup: 24 dp from the picture to the buttons, 22 from the buttons to the
 * thumbnails. In dp; pure, so its test pins iOS's numbers (Tests/checks/phone-portrait).
 */
data class PhonePortraitLayout(val width: Float, val height: Float) {
    /** Row 1, in the landscape bar's order. */
    enum class Button { APPS, TEXT_SIZE, KEYBOARD, DESKTOP, SETTINGS }

    /** The picture's pane: the frame the video is fitted into, and the viewport the Mac fits windows to. */
    val picture: LayoutRect

    /** Row 1's buttons across the row, 50 dp tall; their band is [BAND] more above and below. */
    val row1: LayoutRect

    /** Row 1's buttons, in [Button] order. */
    val buttons: List<LayoutRect>

    /** Row 2, the window strip: wider than the rows by [STRIP_INSET] each side, so its first thumbnail lines up with Apps and esc. */
    val strip: LayoutRect

    /** Row 3, and its [CAP_COUNT] caps. */
    val keys: LayoutRect
    val caps: List<LayoutRect>

    val trackpad: LayoutRect

    /**
     * What the pad's vertical motion is measured against, not its height: its width ÷ 1.6, so a
     * stroke moves the pointer as far down as across on a 16:10 picture, however tall the pad is.
     */
    val trackpadSpan: Float

    /** The Apps drawer and the Settings panel: from [PANEL_GAP] under row 1 across its whole span, to the trackpad's bottom. */
    val panel: LayoutRect

    /** What a panel's tap catcher covers: everything but row 1's buttons, which stay live while a panel is open, as the landscape bar does. */
    val dim: List<LayoutRect>

    init {
        // The picture: the whole width less the margins, 16:10 in whole dp, unless the trackpad would
        // drop under its least height; then the picture gives way (to nothing, at worst).
        val pictureWidth = max(0f, width - 2 * MARGIN)
        val pictureHeight = minOf(floor(pictureWidth / ASPECT), max(0f, height - FIXED_HEIGHT - MIN_TRACKPAD))
        picture = LayoutRect(MARGIN, MARGIN, pictureWidth, pictureHeight)

        val rowWidth = max(0f, width - 2 * SIDE)
        row1 = LayoutRect(SIDE, picture.bottom + MARGIN + UNDER_PICTURE + BAND, rowWidth, BUTTON_HEIGHT)
        buttons = split(row1, Button.entries.size)
        strip = LayoutRect(SIDE - STRIP_INSET, row1.bottom + BAND + ROW_GAP, max(0f, width - 2 * (SIDE - STRIP_INSET)), STRIP_HEIGHT)
        keys = LayoutRect(SIDE, strip.bottom + ROW_GAP, rowWidth, CAP_HEIGHT)
        caps = split(keys, CAP_COUNT)

        val padTop = keys.bottom + ROW_GAP
        trackpad = LayoutRect(SIDE, padTop, rowWidth, max(0f, height - BOTTOM - padTop))
        trackpadSpan = trackpad.width / ASPECT

        val panelTop = row1.bottom + PANEL_GAP
        panel = LayoutRect(SIDE, panelTop, rowWidth, max(0f, height - BOTTOM - panelTop))
        dim = listOf(
            LayoutRect(0f, 0f, width, row1.top),
            LayoutRect(0f, row1.bottom, width, max(0f, height - row1.bottom)),
        )
    }

    companion object {
        /** Around the picture: its pane's margin from the screen's sides and top. */
        const val MARGIN = 8f

        /** The picture's shape: 16:10, the shape most Mac windows and displays have. */
        const val ASPECT = 1.6f

        /** From the picture's margin to row 1's band. */
        const val UNDER_PICTURE = 10f

        /** Row 1's band is this much taller than its buttons above and below, as iOS's compact window bar holds its buttons. */
        const val BAND = 6f

        /** The rows' and the trackpad's inset from the screen's sides. */
        const val SIDE = 14f

        /** Under the trackpad, to the screen's bottom edge. */
        const val BOTTOM = 16f

        /** Between rows, and from row 3 to the trackpad. */
        const val ROW_GAP = 10f

        /** Between buttons in row 1 and between caps in row 3: the same whitespace in both. */
        const val GAP = 8f
        const val BUTTON_HEIGHT = 50f

        /** The strip: 50 dp thumbnails with 6 dp above and below. */
        const val STRIP_HEIGHT = 62f
        const val STRIP_INSET = 8f
        const val CAP_HEIGHT = 44f
        const val CAP_COUNT = 6

        /** The least trackpad there is: only a screen too short for it makes the picture give way. */
        const val MIN_TRACKPAD = 120f

        /** From row 1 to the drawer and the Settings panel, which hang under it. */
        const val PANEL_GAP = 8f

        /** Everything but the picture and the trackpad, top to bottom: 240 dp. */
        const val FIXED_HEIGHT = MARGIN + MARGIN + UNDER_PICTURE + BAND + BUTTON_HEIGHT + BAND + ROW_GAP +
            STRIP_HEIGHT + ROW_GAP + CAP_HEIGHT + ROW_GAP + BOTTOM

        /** [count] equal parts of [row], [GAP] apart, filling it. */
        private fun split(row: LayoutRect, count: Int): List<LayoutRect> {
            val each = max(0f, (row.width - (count - 1) * GAP) / count)
            return List(count) { i -> LayoutRect(row.left + i * (each + GAP), row.top, each, row.height) }
        }
    }
}
