package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.layout.FoldInfo
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout.Book
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout.CoverLandscape
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout.CoverPortrait
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout.Laptop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** design/android/layout.md, "Chọn bố cục", and the plan-4 spec §4's table. */
class StreamLayoutTest {
    private fun choose(w: Float, h: Float, fold: FoldInfo? = null) = StreamLayout.choose(w, h, fold)
    private fun across(top: Float, height: Float = 0f, half: Boolean = true, w: Float = 704f) =
        FoldInfo(halfOpened = half, horizontal = true, bounds = LayoutRect(0f, top, w, height), occludes = false)
    private fun down(left: Float, width: Float = 0f, half: Boolean = false, h: Float = 704f) =
        FoldInfo(halfOpened = half, horizontal = false, bounds = LayoutRect(left, 0f, width, h), occludes = false)

    @Test fun fold8HalfOpenAcrossIsALaptop() = assertEquals(Laptop(466f, 466f), choose(704f, 932f, across(466f)))

    @Test fun flatAcrossIsALaptopToo() = assertEquals(Laptop(466f, 466f), choose(704f, 932f, across(466f, half = false)))

    @Test fun aFoldDownTheScreenIsABook() = assertEquals(Book(466.5f..466.5f), choose(933f, 704f, down(466.5f)))

    @Test fun aHalfOpenFoldDownTheScreenIsABookToo() = assertEquals(Book(466.5f..466.5f), choose(933f, 704f, down(466.5f, half = true)))

    @Test fun aFoldAtTheEdgeIsIgnored() {
        assertEquals(CoverPortrait, choose(411f, 891f, across(0f, w = 411f)))
        assertEquals(CoverLandscape, choose(891f, 411f, down(891f, h = 411f)))
    }

    @Test fun theNokiaUprightIsTheCoverLayout() = assertEquals(CoverPortrait, choose(411.43f, 891.43f))

    @Test fun theNokiaOnItsSideIsTheCompactBar() = assertEquals(CoverLandscape, choose(891.43f, 411.43f))

    @Test fun theFold8CoverBothWays() {
        assertEquals(CoverPortrait, choose(475f, 751f))
        assertEquals(CoverLandscape, choose(751f, 475f))
    }

    @Test fun aTabletWithoutAFold() {
        assertEquals(Book(null), choose(1280f, 800f))
        assertEquals(Laptop(640f, 640f), choose(800f, 1280f))
    }

    @Test fun theSplitKeepsClearOfTheBand() {
        val s = StreamLayout.split(Laptop(466f, 466f), 932f)
        assertEquals(454f, s.pictureBottomDp)
        assertEquals(466f, s.deckTopDp)
        val banded = StreamLayout.split(Laptop(454.4f, 478.6f), 932f)
        assertEquals(442f, banded.pictureBottomDp)
        assertEquals(479f, banded.deckTopDp)
    }

    @Test fun theLaptopPaneSitsOnTheBand() {
        // Fold8: 704 wide, the picture region 454 tall: a 704 × 440 pane, 14 dp to spare at the top.
        assertEquals(LayoutRect(0f, 14f, 704f, 440f), StreamLayout.laptopPane(704f, 454f))
        // Fold8 Ultra: wider than 16:10, the whole region (the picture letterboxed at its sides).
        assertEquals(LayoutRect(0f, 0f, 859f, 465f), StreamLayout.laptopPane(859f, 465f))
    }

    @Test fun barBand() {
        assertEquals(466.5f..466.5f, StreamLayout.barBand(down(466.5f), 933f))
        assertNull(StreamLayout.barBand(across(466f), 704f))
        assertNull(StreamLayout.barBand(null, 933f))
    }

    @Test fun standIns() {
        assertEquals(Laptop(378f, 402f), choose(411f, 780f, StreamLayout.standInHinge(411f, 780f)))
        assertEquals(Book(390f..390f), choose(780f, 360f, StreamLayout.standInFold(780f, 360f)))
    }
}
