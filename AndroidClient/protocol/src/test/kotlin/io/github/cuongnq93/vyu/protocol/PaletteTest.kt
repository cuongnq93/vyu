package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.design.Contrast
import io.github.cuongnq93.vyu.protocol.design.Palette
import io.github.cuongnq93.vyu.protocol.design.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The contrast design/android promises (README "Trợ năng"): text 4.5:1, edges, rings and LEDs 3:1, in both themes. */
class PaletteTest {
    private fun check(fg: Tone, bg: Tone, min: Double, what: String) {
        for (dark in listOf(false, true)) {
            val r = Contrast.ratio(fg.of(dark), bg.of(dark))
            assertTrue("$what in the ${if (dark) "dark" else "light"} theme: $r < $min", r >= min)
        }
    }

    @Test fun blackOnWhiteIs21() = assertEquals(21.0, Contrast.ratio(0xFF000000, 0xFFFFFFFF), 0.01)

    @Test fun sameColourIs1() = assertEquals(1.0, Contrast.ratio(0xFF80D5CF, 0xFF80D5CF), 0.0001)

    @Test fun orderDoesNotMatter() =
        assertEquals(Contrast.ratio(0xFF006A66, 0xFFF4FBF9), Contrast.ratio(0xFFF4FBF9, 0xFF006A66), 1e-9)

    @Test fun frameText() = with(Palette) {
        for (bg in listOf(surface, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)) {
            check(onSurface, bg, 4.5, "on-surface")
            check(onSurfaceVariant, bg, 4.5, "on-surface-variant")
        }
        check(primary, surface, 4.5, "primary text")
        check(primary, surfaceContainer, 4.5, "primary text on a panel")
        check(tertiary, surface, 4.5, "tertiary text")
        check(error, surface, 4.5, "error text")
        check(error, surfaceContainer, 4.5, "error text on a panel")
        check(onPrimary, primary, 4.5, "on-primary")
        check(onPrimaryContainer, primaryContainer, 4.5, "on-primary-container")
        check(onSecondaryContainer, secondaryContainer, 4.5, "on-secondary-container")
        check(onTertiaryContainer, tertiaryContainer, 4.5, "on-tertiary-container")
        check(onErrorContainer, errorContainer, 4.5, "on-error-container")
        check(inverseOnSurface, inverseSurface, 4.5, "the pill's text")
    }

    @Test fun deckText() = with(Palette) {
        check(deckKeyLabel, deckKey, 4.5, "a key's label")
        check(deckKeyLabel, deckKeyPressed, 4.5, "a pressed key's label")
        check(deckKeyLabel, deckBar, 4.5, "the Vyu bar's labels")
        check(deckKeyLabelMuted, deckKey, 4.5, "a key's second legend")
        check(deckKeyLabelMuted, deckKeyPressed, 4.5, "a pressed key's second legend")
        check(deckKeyLabelMuted, deckTrackpad, 4.5, "the trackpad's hint")
        check(onDeckModLatched, deckModLatched, 4.5, "a latched modifier's label")
        check(onWindowClose, windowClose, 4.5, "the close glyph")
        check(onWindowMinimize, windowMinimize, 4.5, "the minimize glyph")
        check(onWindowZoom, windowZoom, 4.5, "the zoom glyph")
    }

    @Test fun edgesAndMarks() = with(Palette) {
        check(deckKeyEdge, deckSurface, 3.0, "a key's edge on the deck")
        check(deckKeyEdge, deckBar, 3.0, "a bar button's edge")
        check(deckTrackpadEdge, deckSurface, 3.0, "the trackpad's edge on the deck")
        check(deckTrackpadEdge, deckTrackpad, 3.0, "the trackpad's edge on the glass")
        check(outline, surface, 3.0, "a field's outline")
        check(outline, surfaceContainerHighest, 3.0, "a field's outline on the search field")
        check(deckLedOn, deckKey, 3.0, "caps lock's LED")
        check(deckModLatched, deckKey, 3.0, "a latched modifier against its neighbours")
        check(thumbActive, deckBar, 3.0, "the viewed window's ring")
        check(inversePrimary, inverseSurface, 3.0, "the pill's spinner")
    }

    @Test fun aliasesFollowTheirTokens() = with(Palette) {
        assertEquals(inverseSurface, pill)
        assertEquals(inverseOnSurface, onPill)
        assertEquals(primary, deckModLatched)
        assertEquals(onPrimary, onDeckModLatched)
        assertEquals(primary, thumbActive)
        assertEquals(deckSurface, deckPalm)
    }

    @Test fun theStreamIsBlackInBothThemes() = with(Palette) {
        assertEquals(Tone(0xFF000000, 0xFF000000), streamBg)
        assertEquals(Tone(0x66000000, 0x66000000), streamDim)
    }
}
