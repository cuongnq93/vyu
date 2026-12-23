package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.policy.ImageLimits
import io.github.cuongnq93.vyu.protocol.policy.ImageLimits.Kind
import io.github.cuongnq93.vyu.protocol.policy.KeepNewest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageLimitsTest {
    @Test fun theCaps() {
        assertEquals(512, Kind.THUMBNAIL.maxSide)
        assertEquals(256, Kind.ICON.maxSide)
        assertEquals(256, Kind.CURSOR.maxSide)
        assertEquals(64, ImageLimits.MAX_UNLISTED_THUMBNAILS)
        assertEquals(512, ImageLimits.MAX_ICONS)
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

    @Test fun aSessionKeepsTheNewestIcons() {
        var icons = emptyMap<String, Int>()
        for (i in 1..1_000) icons = KeepNewest.plus(icons, "app.$i", i, ImageLimits.MAX_ICONS)
        assertEquals(ImageLimits.MAX_ICONS, icons.size)
        assertEquals((489..1_000).map { "app.$it" }, icons.keys.toList())
        // An icon sent again outlives those that came after it once.
        icons = KeepNewest.plus(icons, "app.489", 0, ImageLimits.MAX_ICONS)
        icons = KeepNewest.plus(icons, "app.1001", 0, ImageLimits.MAX_ICONS)
        assertTrue("app.489" in icons)
        assertFalse("app.490" in icons)
    }

    @Test fun atMostTwoHundredFiftySixListedAndSixtyFourOtherThumbnailsStay() {
        val listed = (1L..300L).toSet()
        var thumbnails = emptyMap<Long, Int>()
        for (id in 1L..300L) thumbnails = ImageLimits.thumbnails(thumbnails, id, 0, listed)
        // A flood of thumbnails for windows no list names: the 300 listed stay, and the newest 64 others.
        for (id in 1_001L..2_000L) thumbnails = ImageLimits.thumbnails(thumbnails, id, 0, listed)
        assertEquals(ImageLimits.MAX_LISTED_THUMBNAILS + ImageLimits.MAX_UNLISTED_THUMBNAILS, thumbnails.size)
        assertTrue((45L..300L).all { it in thumbnails })
        assertEquals((1_937L..2_000L).toList(), thumbnails.keys.filter { it !in listed })
    }

    @Test fun aThumbnailAheadOfItsListStays() {
        // The window list comes after its thumbnail: it is one of the 64 meanwhile.
        val t = ImageLimits.thumbnails(emptyMap<Long, String>(), 7L, "seven", emptySet())
        assertEquals(mapOf(7L to "seven"), t)
    }

    @Test fun aThumbnailSentAgainIsTheNewestAndTheMapIsLeftAsItWas() {
        val before = mapOf(1L to "a", 2L to "b")
        val after = ImageLimits.thumbnails(before, 1L, "a2", setOf(1L, 2L))
        assertEquals(listOf(2L, 1L), after.keys.toList())
        assertEquals("a2", after[1L])
        assertEquals(mapOf(1L to "a", 2L to "b"), before)
    }

    @Test fun theUnlistedOldestGoFirstWhateverTheListedOnesOrder() {
        // Listed and unlisted interleaved: only unlisted ones are dropped, the oldest first.
        val listed = (1L..200L step 2).toSet()
        var thumbnails = emptyMap<Long, Int>()
        for (id in 1L..200L) thumbnails = ImageLimits.thumbnails(thumbnails, id, 0, listed)
        val unlisted = thumbnails.keys.filter { it !in listed }
        assertEquals(ImageLimits.MAX_UNLISTED_THUMBNAILS, unlisted.size)
        assertEquals((200L - 2 * 63..200L step 2).toList(), unlisted)
        assertEquals(listed.size, thumbnails.keys.count { it in listed })
    }

    @Test fun aCapOfNothingKeepsNothing() {
        assertTrue(KeepNewest.plus(mapOf(1L to "a"), 2L, "b", 0).isEmpty())
        assertTrue(KeepNewest.plus(mapOf(1L to "a"), 2L, "b", -3).isEmpty())
    }

    @Test fun atMostTwoHundredFiftySixListedThumbnailsTheOldestGoFirst() {
        val listed = (1L..300L).toSet()
        var thumbnails = emptyMap<Long, Int>()
        for (id in 1L..300L) thumbnails = ImageLimits.thumbnails(thumbnails, id, 0, listed)
        assertEquals(ImageLimits.MAX_LISTED_THUMBNAILS, thumbnails.size)
        assertEquals(256, ImageLimits.MAX_LISTED_THUMBNAILS)
        assertEquals((45L..300L).toList(), thumbnails.keys.toList())
        // The unlisted cap still holds beside it.
        for (id in 1_001L..2_000L) thumbnails = ImageLimits.thumbnails(thumbnails, id, 0, listed)
        assertEquals(256 + ImageLimits.MAX_UNLISTED_THUMBNAILS, thumbnails.size)
        assertEquals((1_937L..2_000L).toList(), thumbnails.keys.filter { it !in listed })
        assertEquals((45L..300L).toList(), thumbnails.keys.filter { it in listed })
    }

    @Test fun theOldestListedSentAgainAtTheCapEvictsNothing() {
        val listed = (1L..256L).toSet()
        var thumbnails = emptyMap<Long, Int>()
        for (id in 1L..256L) thumbnails = ImageLimits.thumbnails(thumbnails, id, 0, listed)
        thumbnails = ImageLimits.thumbnails(thumbnails, 1L, 9, listed)
        assertEquals(256, thumbnails.size)
        assertEquals(1L, thumbnails.keys.last())
        assertEquals(2L, thumbnails.keys.first())
    }
}
