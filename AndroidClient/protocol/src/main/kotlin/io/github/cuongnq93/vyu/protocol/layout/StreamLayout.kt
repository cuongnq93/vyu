package io.github.cuongnq93.vyu.protocol.layout

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * Which arrangement the stream screen draws (design/android/layout.md, "Chọn bố cục"; the plan-4
 * spec §4), from its size in dp and the fold across it. Pure: the app reads the window's size and
 * androidx.window's FoldingFeature and draws what this says; Vyu check's vyuLayout can ask for one.
 */
sealed class StreamLayout {
    /**
     * A fold across the screen, half open or flat, or a large screen held upright (split at its
     * middle): the picture above, the deck (the Vyu bar, the Mac keyboard, the trackpad) below. The
     * fold's band runs from [foldTopDp] to [foldBottomDp], in dp from the stream screen's top; Samsung
     * reports its fold with no height.
     */
    data class Laptop(val foldTopDp: Float, val foldBottomDp: Float) : StreamLayout()

    /**
     * A fold down the screen, or a large screen not taller than wide: the Vyu bar on top, the picture
     * under it, touched directly; the Mac keyboard on demand. [band]: the fold's band in dp from the
     * left, null without one.
     */
    data class Book(val band: ClosedFloatingPointRange<Float>?) : StreamLayout()

    /** A phone, or the cover display, held upright: PhonePortraitLayout's arrangement. */
    data object CoverPortrait : StreamLayout()

    /** A phone, or the cover display, on its side: the compact bar over the picture. */
    data object CoverLandscape : StreamLayout()

    /**
     * A laptop's halves in dp from the stream screen's top: the picture's region ends [FOLD_CLEAR]
     * above the band, at [pictureBottomDp]; the deck's region starts at the band's bottom,
     * [deckTopDp] (DeckGeometry keeps its own FOLD_CLEAR at its top).
     */
    data class Split(val pictureBottomDp: Float, val deckTopDp: Float)

    companion object {
        /** Narrower than this and taller than wide: a phone, or the cover display, held upright. */
        const val PHONE_MAX_WIDTH = 600f

        /** Shorter than this and not taller than wide: a phone, or the cover display, on its side. */
        const val COMPACT_MAX_HEIGHT = 600f

        /** size-fold-half: nothing touched and no text this close to the fold, either side. */
        const val FOLD_CLEAR = 12f

        /** The picture's shape in a laptop's top half and a book's room (16:10). */
        const val PICTURE_ASPECT = 1.6f

        /** TEST ONLY (Vyu check's vyuLayout laptop): a stand-in hinge this tall across the middle. */
        const val STAND_IN_HINGE = 24f

        /**
         * The spec's table, in order: a fold across the screen and inside it is a Laptop, half open or
         * flat; one down the screen, a Book; with no fold, narrower than 600 and taller than wide is
         * the cover held upright, shorter than 600 and not taller than wide the cover on its side; a
         * larger screen is a Book when not taller than wide, else a Laptop split at its middle.
         */
        fun choose(widthDp: Float, heightDp: Float, fold: FoldInfo?): StreamLayout {
            if (fold != null) {
                val b = fold.bounds
                if (fold.horizontal && b.top > 0f && b.bottom < heightDp) return Laptop(b.top, b.bottom)
                if (!fold.horizontal && b.left > 0f && b.right < widthDp) return Book(b.left..b.right)
            }
            if (widthDp < PHONE_MAX_WIDTH && heightDp > widthDp) return CoverPortrait
            if (heightDp < COMPACT_MAX_HEIGHT && widthDp >= heightDp) return CoverLandscape
            return if (widthDp >= heightDp) Book(null) else Laptop(heightDp / 2, heightDp / 2)
        }

        /** Where a laptop's picture region ends and its deck region begins, in whole dp inside the screen. */
        fun split(layout: Laptop, heightDp: Float): Split {
            val top = floor(layout.foldTopDp).coerceIn(0f, heightDp)
            val bottom = ceil(layout.foldBottomDp).coerceIn(top, heightDp)
            return Split(pictureBottomDp = (top - FOLD_CLEAR).coerceAtLeast(0f), deckTopDp = bottom)
        }

        /**
         * The picture's pane in a laptop's top half (its region from 0 to [pictureBottomDp]): 16:10
         * across the width, sitting on the band, the rest above it for the cutout; the whole region
         * when that is shorter (a wide top half: the picture letterboxed at its sides). Its size is
         * the viewport sent to the Mac.
         */
        fun laptopPane(widthDp: Float, pictureBottomDp: Float): LayoutRect {
            val h = min(pictureBottomDp, floor(widthDp / PICTURE_ASPECT))
            return LayoutRect(0f, pictureBottomDp - h, widthDp, h)
        }

        /** The band no bar control may cover: a fold down the screen and inside it, from its left to its right edge in dp; null without one. */
        fun barBand(fold: FoldInfo?, widthDp: Float): ClosedFloatingPointRange<Float>? {
            if (fold == null || fold.horizontal || fold.bounds.left <= 0f || fold.bounds.right >= widthDp) return null
            return fold.bounds.left..fold.bounds.right
        }

        /** TEST ONLY: a half-open hinge [STAND_IN_HINGE] dp tall across the middle of a stream screen. */
        fun standInHinge(widthDp: Float, heightDp: Float): FoldInfo = FoldInfo(
            halfOpened = true, horizontal = true,
            bounds = LayoutRect(0f, heightDp / 2 - STAND_IN_HINGE / 2, widthDp, STAND_IN_HINGE), occludes = false,
        )

        /** TEST ONLY (Vyu check's vyuLayout book): a flat fold with no width down the middle, as Samsung reports one. */
        fun standInFold(widthDp: Float, heightDp: Float): FoldInfo = FoldInfo(
            halfOpened = false, horizontal = false,
            bounds = LayoutRect(widthDp / 2, 0f, 0f, heightDp), occludes = false,
        )
    }
}

/**
 * A fold across the stream screen, from androidx.window's FoldingFeature: half open (else flat),
 * across the screen (else down it), its band in dp from the stream screen's top left (a hairline on
 * a seamless hinge), and whether it hides what is drawn under it.
 */
data class FoldInfo(val halfOpened: Boolean, val horizontal: Boolean, val bounds: LayoutRect, val occludes: Boolean)
