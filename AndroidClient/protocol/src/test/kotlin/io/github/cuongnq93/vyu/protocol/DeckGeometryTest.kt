package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** design/android/components/DeckRedline.md: 12 · 40 · 8 · 206 · 14 · 174 · 12 = 466 at Fold8, 16 dp sides, 1u = 46.6 dp. */
class DeckGeometryTest {
    private val fold8 = DeckGeometry(704f, 466f)
    private val ultra = DeckGeometry(859f, 477f)
    private val pixelFold = DeckGeometry(701f, 420f)

    @Test fun fold8IsTheRedline() = with(fold8) {
        assertEquals(1f, scale)
        assertEquals(46.62f, unit, 0.01f)
        assertEquals(LayoutRect(16f, 12f, 672f, 40f), bar)
        assertEquals(LayoutRect(16f, 60f, 672f, 206f), keys)
        assertEquals(38f, keyHeight)
        assertEquals(42f, pitch)
        val pad = trackpad!!
        assertEquals(212f, pad.left, 0.01f)
        assertEquals(280f, pad.top, 0.01f)
        assertEquals(280f, pad.width, 0.01f)
        assertEquals(174f, pad.height, 0.01f)
        assertEquals(454f, pad.bottom, 0.01f)
    }

    @Test fun aLetterKeyIs42by38() {
        val q = fold8.placements[1][1]
        assertEquals("q", q.slot.keys.single().id)
        assertEquals(42.62f, q.rect.width, 0.01f)
        assertEquals(38f, q.rect.height)
    }

    @Test fun ultraWidensTheUnitAndTheTrackpad() = with(ultra) {
        assertEquals(57.31f, unit, 0.01f)
        assertEquals(1f, scale)
        assertEquals(185f, trackpad!!.height, 0.01f)
        assertTrue(trackpad.width > 280f)
    }

    @Test fun aShorterDeckShrinksTheTrackpadFirst() = with(pixelFold) {
        assertEquals(1f, scale)
        assertEquals(128f, trackpad!!.height, 0.01f)
    }

    @Test fun aVeryShortDeckShrinksEverythingThenDropsTheTrackpad() {
        val short = DeckGeometry(704f, 340f)       // room 316 < 268 + 96
        assertTrue(short.scale < 1f)
        assertEquals(96f, short.trackpad!!.height, 0.5f)
        val phoneHinge = DeckGeometry(780f, 168f)  // Vyu check's stand-in hinge on a phone on its side
        assertNull(phoneHinge.trackpad)
        assertTrue(phoneHinge.keys.bottom <= 168f - DeckGeometry.BOTTOM + 0.01f)
    }

    @Test fun everyRowSpansTheKeyArea() {
        for (g in listOf(fold8, ultra, pixelFold)) for (row in g.placements) {
            assertEquals(g.keys.left, row.first().rect.left, 0.01f)
            assertEquals(g.keys.right, row.last().rect.right, 0.01f)
        }
    }

    @Test fun nothingTouchableNearTheFoldOrTheEdges() {
        for (g in listOf(fold8, ultra, pixelFold)) {
            val rects = listOf(g.bar, g.keys) + listOfNotNull(g.trackpad) + g.placements.flatten().map { it.rect }
            for (r in rects) {
                assertTrue("$r too near the fold", r.top >= StreamLayout.FOLD_CLEAR - 0.01f)
                assertTrue("$r too near the left edge", r.left >= DeckGeometry.MARGIN - 0.01f)
                assertTrue("$r too near the right edge", r.right <= g.width - DeckGeometry.MARGIN + 0.01f)
                assertTrue("$r below the bottom margin", r.bottom <= g.height - DeckGeometry.BOTTOM + 0.01f)
            }
        }
    }

    @Test fun keysAreAtLeast38dpTallWhereTheDeckHasRoom() {
        for (g in listOf(fold8, ultra, pixelFold)) assertTrue(g.placements.flatten().all { it.rect.height >= 38f })
    }

    @Test fun rowsArePitchedEvenly() {
        val tops = fold8.placements.map { it.first().rect.top }
        assertEquals(listOf(60f, 102f, 144f, 186f, 228f), tops)
    }

    @Test fun theTrackpadIsCentred() {
        for (g in listOf(fold8, ultra, pixelFold)) {
            val p = assertNotNullAndGet(g.trackpad)
            assertEquals(g.width / 2, p.left + p.width / 2, 0.01f)
        }
    }

    private fun assertNotNullAndGet(r: LayoutRect?): LayoutRect {
        assertNotNull(r)
        return r!!
    }
}
