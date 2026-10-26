package app.sill.protocol.layout

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Which arrangement the stream screen draws (spec §11), from its size in dp and the fold across
 * it. Pure: the app reads the window's size and androidx.window's FoldingFeature and draws what this
 * says; Sill check's sillLayout can ask for one instead.
 */
sealed class StreamLayout {
    /** The bar over the picture, which is touched directly. [compact]: a phone on its side; an inner display gets a roomier bar. */
    data class LandscapeBar(val compact: Boolean) : StreamLayout()

    /** A phone, or a foldable's outer display, held upright: PhonePortraitLayout's arrangement. */
    data object PhonePortrait : StreamLayout()

    /** An inner display held upright: the picture in the top half; the bar, the full key row and the trackpad in the bottom one. */
    data object Halves : StreamLayout()

    /** Half open with the hinge across (tabletop): the picture above the hinge, the controls below it, nothing on its band; in dp from the stream screen's top. */
    data class Tabletop(val hingeTopDp: Float, val hingeBottomDp: Float) : StreamLayout()

    /** Where a split arrangement's picture ends and its controls begin, in dp from the stream screen's top: the hinge's band, if any, between. */
    data class Split(val pictureBottomDp: Float, val controlsTopDp: Float)

    companion object {
        /** Narrower than this and taller than wide: a phone, or a foldable's outer display, held upright. */
        const val PHONE_MAX_WIDTH = 600f

        /** Shorter than this and not taller than wide: a phone on its side. */
        const val COMPACT_MAX_HEIGHT = 600f

        /**
         * Spec §11's table, in this order: a half-open hinge across the screen (inside it) is
         * Tabletop, whatever the size; narrower than 600 and taller than wide, PhonePortrait;
         * shorter than 600 and not taller than wide, the compact bar; anything larger (an inner
         * display), the regular bar when it is not taller than wide, else Halves.
         */
        fun choose(widthDp: Float, heightDp: Float, fold: FoldInfo?): StreamLayout {
            if (fold != null && fold.halfOpened && fold.horizontal && fold.bounds.top > 0f && fold.bounds.bottom < heightDp) {
                return Tabletop(fold.bounds.top, fold.bounds.bottom)
            }
            if (widthDp < PHONE_MAX_WIDTH && heightDp > widthDp) return PhonePortrait
            if (heightDp < COMPACT_MAX_HEIGHT && widthDp >= heightDp) return LandscapeBar(compact = true)
            return if (widthDp >= heightDp) LandscapeBar(compact = false) else Halves
        }

        /** Halves splits at the middle, in whole dp; Tabletop at its hinge, never into the band, in whole dp inside the screen; null for the bars and the phone. */
        fun split(layout: StreamLayout, heightDp: Float): Split? = when (layout) {
            Halves -> (heightDp / 2).roundToInt().toFloat().let { Split(it, it) }
            is Tabletop -> {
                val top = floor(layout.hingeTopDp).coerceIn(0f, heightDp)
                Split(top, ceil(layout.hingeBottomDp).coerceIn(top, heightDp))
            }
            else -> null
        }

        /**
         * The band no bar control may cover: a fold down the screen and inside it, flat or half open
         * (spec §11), from its left to its right edge in dp; null without one.
         */
        fun barBand(fold: FoldInfo?, widthDp: Float): ClosedFloatingPointRange<Float>? {
            if (fold == null || fold.horizontal || fold.bounds.left <= 0f || fold.bounds.right >= widthDp) return null
            return fold.bounds.left..fold.bounds.right
        }

        /** TEST ONLY (Sill check's sillLayout tabletop): a half-open hinge [STAND_IN_HINGE] dp tall across the middle of a stream screen. */
        fun standInHinge(widthDp: Float, heightDp: Float): FoldInfo = FoldInfo(
            halfOpened = true, horizontal = true,
            bounds = LayoutRect(0f, heightDp / 2 - STAND_IN_HINGE / 2, widthDp, STAND_IN_HINGE), occludes = false,
        )

        const val STAND_IN_HINGE = 24f
    }
}

/**
 * A fold across the stream screen, from androidx.window's FoldingFeature: half open (else flat),
 * across the screen (else down it), its band in dp from the stream screen's top left (a hairline on
 * a seamless hinge), and whether it hides what is drawn under it.
 */
data class FoldInfo(val halfOpened: Boolean, val horizontal: Boolean, val bounds: LayoutRect, val occludes: Boolean)
