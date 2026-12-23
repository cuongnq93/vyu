package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.layout.BookLayout
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** design/android/layout.md, "Book": the bar 56 dp on top, a 933 × 583 picture, the keyboard on demand, nothing on the fold. */
class BookLayoutTest {
    private val fold8 = BookLayout(933f, 704f, 466.5f..466.5f)
    private val tablet = BookLayout(1280f, 800f, null)

    @Test fun barAndPicture() = with(fold8) {
        assertEquals(LayoutRect(0f, 0f, 933f, 56f), bar)
        assertEquals(LayoutRect(0f, 56f, 933f, 583f), pane)
    }

    @Test fun theBarsGroupsKeepClearOfTheFold() = with(fold8) {
        assertEquals(16f, leftGroup.left)
        assertEquals(454.5f, leftGroup.right, 0.01f)
        assertEquals(478.5f, rightGroup!!.left, 0.01f)
        assertEquals(917f, rightGroup.right, 0.01f)
    }

    @Test fun theHintSitsOnTheLeftPageUnderThePicture() = with(fold8) {
        val h = hint!!
        assertEquals(639f, h.top, 0.01f)
        assertEquals(65f, h.height, 0.01f)
        assertTrue(h.right <= 454.5f + 0.01f)
    }

    @Test fun theKeyboardIsSplitAroundTheFold() = with(fold8) {
        assertEquals(704f - 230f, keyboard.top)
        for (row in placements) for (p in row) {
            assertTrue("${p.slot.keys.first().id} on the fold", p.rect.right <= 454.5f + 0.01f || p.rect.left >= 478.5f - 0.01f)
            assertTrue(p.rect.left >= 16f - 0.01f && p.rect.right <= 917f + 0.01f)
            assertTrue(p.rect.height >= 38f)
        }
        // Each row's left half ends at the fold's clearance; its right half starts at the other side.
        for (row in placements) {
            val left = row.filter { it.rect.right <= 466.5f }
            val right = row.filter { it.rect.left >= 466.5f }
            assertEquals(454.5f, left.last().rect.right, 0.01f)
            assertEquals(478.5f, right.first().rect.left, 0.01f)
        }
        assertEquals(2, placements[4].count { it.slot.keys.first().id == "space" })
    }

    @Test fun withoutAFoldOneGroupAndAWholeKeyboard() = with(tablet) {
        assertNull(rightGroup)
        assertEquals(LayoutRect(16f, 0f, 1248f, 56f), leftGroup)
        assertEquals(BookLayout.UNIT_MAX, unit)
        for (row in placements) assertEquals(1280f / 2, (row.first().rect.left + row.last().rect.right) / 2, 0.01f)
    }

    @Test fun noHintWhenThePictureLeavesNoRoom() = assertNull(BookLayout(933f, 600f, 466.5f..466.5f).hint)

    @Test fun nothingOnTheFoldInTheBar() = with(fold8) {
        val band = 466.5f - StreamLayout.FOLD_CLEAR..466.5f + StreamLayout.FOLD_CLEAR
        assertTrue(leftGroup.right <= band.start + 0.01f)
        assertTrue(rightGroup!!.left >= band.endInclusive - 0.01f)
    }
}
