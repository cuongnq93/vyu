package app.sill.protocol

import app.sill.protocol.layout.FoldInfo
import app.sill.protocol.layout.LayoutRect
import app.sill.protocol.layout.StreamLayout
import app.sill.protocol.layout.StreamLayout.Halves
import app.sill.protocol.layout.StreamLayout.LandscapeBar
import app.sill.protocol.layout.StreamLayout.PhonePortrait
import app.sill.protocol.layout.StreamLayout.Tabletop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * StreamLayout.choose (spec §11). The Nokia 5.4 is measured (720×1560 px at 280 dpi: 411.43×891.43
 * dp). The foldables' sizes are approximate, from their published screens at their default density,
 * and only need to fall on the right side of each rule: Pixel Fold inner 841×701, outer 411×797;
 * Pixel 9 Pro Fold inner 883×852, outer 443×994; Galaxy Z Fold6 inner about 823×707, outer about
 * 369×904.
 */
class StreamLayoutTest {
    private fun choose(w: Float, h: Float, fold: FoldInfo? = null) = StreamLayout.choose(w, h, fold)

    /** A fold across a screen [w] wide, at [at] dp from the top, [thick] dp tall (0 for a seamless hinge). */
    private fun hinge(w: Float, at: Float, thick: Float = 0f, halfOpened: Boolean = true) =
        FoldInfo(halfOpened = halfOpened, horizontal = true, bounds = LayoutRect(0f, at, w, thick), occludes = false)

    /** A fold down a screen [h] tall, at [at] dp from the left. */
    private fun spine(h: Float, at: Float, thick: Float = 0f, halfOpened: Boolean = true) =
        FoldInfo(halfOpened = halfOpened, horizontal = false, bounds = LayoutRect(at, 0f, thick, h), occludes = false)

    @Test fun theNokiaUprightIsAPhone() = assertEquals(PhonePortrait, choose(411.43f, 891.43f))

    @Test fun theNokiaOnItsSideHasTheCompactBar() = assertEquals(LandscapeBar(compact = true), choose(891.43f, 411.43f))

    @Test fun outerDisplaysUprightArePhones() {
        assertEquals(PhonePortrait, choose(411f, 797f))
        assertEquals(PhonePortrait, choose(443f, 994f))
        assertEquals(PhonePortrait, choose(369f, 904f))
    }

    @Test fun outerDisplaysOnTheirSideHaveTheCompactBar() {
        assertEquals(LandscapeBar(compact = true), choose(797f, 411f))
        assertEquals(LandscapeBar(compact = true), choose(994f, 443f))
        assertEquals(LandscapeBar(compact = true), choose(904f, 369f))
    }

    @Test fun innerDisplaysWiderThanTallHaveTheRegularBar() {
        assertEquals(LandscapeBar(compact = false), choose(841f, 701f))
        assertEquals(LandscapeBar(compact = false), choose(883f, 852f))
        assertEquals(LandscapeBar(compact = false), choose(823f, 707f))
    }

    @Test fun innerDisplaysTallerThanWideAreHalves() {
        assertEquals(Halves, choose(701f, 841f))
        assertEquals(Halves, choose(852f, 883f))
        assertEquals(Halves, choose(707f, 823f))
    }

    @Test fun halfOpenWithTheHingeAcrossIsTabletop() {
        // The Pixel Fold held upright, its hinge seamless; the Fold6 on its side, a hinge with a band.
        assertEquals(Tabletop(420.5f, 420.5f), choose(701f, 841f, hinge(701f, 420.5f)))
        assertEquals(Tabletop(341.5f, 365.5f), choose(823f, 707f, hinge(823f, 341.5f, 24f)))
    }

    @Test fun flatWithTheHingeAcrossIsNotTabletop() =
        assertEquals(Halves, choose(701f, 841f, hinge(701f, 420.5f, halfOpened = false)))

    @Test fun aSpineIsNotTabletop() {
        assertEquals(LandscapeBar(compact = false), choose(841f, 701f, spine(701f, 420.5f)))
        assertEquals(Halves, choose(701f, 841f, spine(841f, 350.5f)))
    }

    @Test fun aHingeOutsideTheScreenIsIgnored() {
        assertEquals(Halves, choose(701f, 841f, hinge(701f, 0f)))
        assertEquals(Halves, choose(701f, 841f, hinge(701f, 841f)))
    }

    @Test fun theThresholdsAre600() {
        assertEquals(PhonePortrait, choose(599f, 600f))
        assertEquals(Halves, choose(600f, 601f))
        assertEquals(LandscapeBar(compact = true), choose(600f, 599f))
        assertEquals(LandscapeBar(compact = false), choose(601f, 600f))
    }

    @Test fun aSquareIsABar() {
        assertEquals(LandscapeBar(compact = true), choose(500f, 500f))
        assertEquals(LandscapeBar(compact = false), choose(700f, 700f))
    }

    @Test fun halvesSplitAtTheMiddle() = assertEquals(StreamLayout.Split(446f, 446f), StreamLayout.split(Halves, 891.43f))

    @Test fun tabletopSplitsAtTheHingeNeverIntoIt() {
        assertEquals(StreamLayout.Split(433f, 458f), StreamLayout.split(Tabletop(433.71f, 457.71f), 891.43f))
        assertEquals(StreamLayout.Split(420f, 421f), StreamLayout.split(Tabletop(420.5f, 420.5f), 841f))
        assertEquals(StreamLayout.Split(800f, 800f), StreamLayout.split(Tabletop(810f, 830f), 800f))
    }

    @Test fun theBarsAndThePhoneHaveNoSplit() {
        assertNull(StreamLayout.split(LandscapeBar(compact = true), 411f))
        assertNull(StreamLayout.split(PhonePortrait, 891f))
    }

    @Test fun aSpineGivesTheBarABand() {
        assertEquals(420f..440f, StreamLayout.barBand(spine(701f, 420f, 20f), 860f))
        // Flat and seamless: still no control across it (spec §11: flat or book).
        assertEquals(430f..430f, StreamLayout.barBand(spine(701f, 430f, halfOpened = false), 860f))
    }

    @Test fun aHingeAcrossOrNoFoldGivesNoBand() {
        assertNull(StreamLayout.barBand(hinge(860f, 350f), 860f))
        assertNull(StreamLayout.barBand(null, 860f))
        assertNull(StreamLayout.barBand(spine(701f, 0f, 20f), 860f))
        assertNull(StreamLayout.barBand(spine(701f, 850f, 20f), 860f))
    }

    @Test fun theStandInHingeIsTabletopAcrossTheMiddle() {
        val fold = StreamLayout.standInHinge(411f, 891f)
        assertEquals(FoldInfo(halfOpened = true, horizontal = true, bounds = LayoutRect(0f, 433.5f, 411f, 24f), occludes = false), fold)
        assertEquals(Tabletop(433.5f, 457.5f), StreamLayout.choose(411f, 891f, fold))
    }
}
