package app.sill.protocol

import app.sill.protocol.policy.ImageLimits
import app.sill.protocol.policy.ImageLimits.Kind
import app.sill.protocol.policy.KeepNewest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageLimitsTest {
    @Test fun theCaps() {
        assertEquals(1024, Kind.THUMBNAIL.maxSide)
        assertEquals(256, Kind.ICON.maxSide)
        assertEquals(256, Kind.CURSOR.maxSide)
        assertEquals(256, ImageLimits.MAX_THUMBNAILS)
    }

    @Test fun whatAMacSendsFits() {
        // WindowCatalog's thumbnails fit 208×132 px; its icons are 64 px; a cursor is twice its points (the arrow 2×, a large one 4×).
        assertTrue(ImageLimits.fits(Kind.THUMBNAIL, 208, 132))
        assertTrue(ImageLimits.fits(Kind.THUMBNAIL, 2, 132))
        assertTrue(ImageLimits.fits(Kind.ICON, 64, 64))
        assertTrue(ImageLimits.fits(Kind.CURSOR, 34, 46))
        assertTrue(ImageLimits.fits(Kind.CURSOR, 136, 184))
    }

    @Test fun eachSideUpToItsCap() {
        for (kind in Kind.entries) {
            val cap = kind.maxSide
            assertTrue(ImageLimits.fits(kind, 1, 1))
            assertTrue(ImageLimits.fits(kind, cap, cap))
            assertTrue(ImageLimits.fits(kind, cap, 1))
            assertTrue(ImageLimits.fits(kind, 1, cap))
            assertFalse(ImageLimits.fits(kind, cap + 1, cap))
            assertFalse(ImageLimits.fits(kind, cap, cap + 1))
            assertFalse(ImageLimits.fits(kind, cap + 1, 1))
            assertFalse(ImageLimits.fits(kind, 1, cap + 1))
        }
    }

    @Test fun theReviewsBombIsRefused() {
        for (kind in Kind.entries) assertFalse(ImageLimits.fits(kind, 5200, 5200))
        assertFalse(ImageLimits.fits(Kind.THUMBNAIL, 65_535, 1))
        assertFalse(ImageLimits.fits(Kind.THUMBNAIL, Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test fun anImageWithNoSizeIsRefused() {
        // BitmapFactory gives -1 for a header it cannot read.
        for (kind in Kind.entries) {
            assertFalse(ImageLimits.fits(kind, -1, -1))
            assertFalse(ImageLimits.fits(kind, 0, 0))
            assertFalse(ImageLimits.fits(kind, 0, 10))
            assertFalse(ImageLimits.fits(kind, 10, 0))
            assertFalse(ImageLimits.fits(kind, -1, 10))
            assertFalse(ImageLimits.fits(kind, Int.MIN_VALUE, 10))
        }
    }

    @Test fun keepNewestAddsAtTheEndAndLeavesTheMapAsItWas() {
        val before = mapOf(1L to "a", 2L to "b")
        val after = KeepNewest.plus(before, 3L, "c", 10)
        assertEquals(listOf(1L, 2L, 3L), after.keys.toList())
        assertEquals(mapOf(1L to "a", 2L to "b"), before)
    }

    @Test fun anEntrySetAgainBecomesTheNewest() {
        val after = KeepNewest.plus(mapOf(1L to "a", 2L to "b", 3L to "c"), 1L, "a2", 3)
        assertEquals(listOf(2L, 3L, 1L), after.keys.toList())
        assertEquals("a2", after[1L])
    }

    @Test fun theOldestGoesWhenFull() {
        val after = KeepNewest.plus(mapOf(1L to "a", 2L to "b", 3L to "c"), 4L, "d", 3)
        assertEquals(listOf(2L, 3L, 4L), after.keys.toList())
    }

    @Test fun aSessionKeepsTheNewestThumbnails() {
        var thumbnails = emptyMap<Long, Int>()
        for (id in 1L..1_000L) thumbnails = KeepNewest.plus(thumbnails, id, id.toInt(), ImageLimits.MAX_THUMBNAILS)
        assertEquals(ImageLimits.MAX_THUMBNAILS, thumbnails.size)
        assertEquals((745L..1_000L).toList(), thumbnails.keys.toList())
        // A thumbnail sent again outlives those that came after it once.
        thumbnails = KeepNewest.plus(thumbnails, 745L, 0, ImageLimits.MAX_THUMBNAILS)
        thumbnails = KeepNewest.plus(thumbnails, 1_001L, 0, ImageLimits.MAX_THUMBNAILS)
        assertTrue(745L in thumbnails)
        assertFalse(746L in thumbnails)
        assertEquals(ImageLimits.MAX_THUMBNAILS, thumbnails.size)
    }

    @Test fun aCapOfNothingKeepsNothing() {
        assertTrue(KeepNewest.plus(mapOf(1L to "a"), 2L, "b", 0).isEmpty())
        assertTrue(KeepNewest.plus(mapOf(1L to "a"), 2L, "b", -3).isEmpty())
    }
}
