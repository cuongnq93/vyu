package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.TrackpadGestures
import io.github.cuongnq93.vyu.protocol.input.TrackpadGestures.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackpadGesturesTest {
    private fun g() = TrackpadGestures(trackSlopPx = 4f, tapSlopPx = 20f)

    @Test fun aFingerMovesThePointerOncePastTheSlopWithItsWholeTravel() {
        val g = g()
        assertTrue(g.down(1, 100f, 100f, 0).isEmpty())
        assertTrue(g.move(1, 103f, 100f, 10).isEmpty())
        assertEquals(listOf(Action.Move(6f, 1f)), g.move(1, 106f, 101f, 20))
        assertEquals(listOf(Action.Move(4f, 3f)), g.move(1, 110f, 104f, 30))
    }

    @Test fun aTapClicks() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        assertTrue(g.move(1, 101f, 100f, 10).isEmpty())
        assertEquals(listOf(Action.Click), g.up(1, 101f, 100f, 80))
    }

    @Test fun aTapThatNudgedThePointerStillClicks() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        assertEquals(listOf(Action.Move(10f, 0f)), g.move(1, 110f, 100f, 10))
        assertEquals(listOf(Action.Click), g.up(1, 110f, 100f, 90))
    }

    @Test fun aFingerThatWanderedNeitherClicksNorHolds() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        assertEquals(listOf(Action.Move(30f, 0f)), g.move(1, 130f, 100f, 10))
        assertNull(g.deadline())
        assertEquals(listOf(Action.Move(-30f, 0f)), g.move(1, 100f, 100f, 20))
        assertTrue(g.tick(600).isEmpty())
        assertTrue(g.up(1, 100f, 100f, 700).isEmpty())
    }

    @Test fun aFingerHeldStillPressesTheButtonForADrag() {
        val g = g()
        g.down(1, 50f, 50f, 1_000)
        assertEquals(1_500L, g.deadline())
        assertTrue(g.tick(1_499).isEmpty())
        assertEquals(listOf(Action.DragStart), g.tick(1_500))
        assertNull(g.deadline())
        assertEquals(listOf(Action.Move(10f, 0f)), g.move(1, 60f, 50f, 1_600))
        assertEquals(listOf(Action.Move(10f, 5f)), g.move(1, 70f, 55f, 1_700))
        assertEquals(listOf(Action.DragEnd), g.up(1, 70f, 55f, 1_800))
    }

    @Test fun aMoveAfterTheMomentStartsTheDragFirst() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        assertEquals(listOf(Action.DragStart, Action.Move(10f, 0f)), g.move(1, 10f, 0f, 600))
    }

    @Test fun aLiftAfterTheMomentPressesAndReleases() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        assertEquals(listOf(Action.DragStart, Action.DragEnd), g.up(1, 0f, 0f, 700))
    }

    @Test fun aSecondFingerStopsTheCoastAndThePointer() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        assertEquals(listOf(Action.Move(20f, 0f)), g.move(1, 20f, 0f, 10))
        assertEquals(listOf(Action.StopCoast), g.down(2, 50f, 0f, 20))
        assertNull(g.deadline())
        assertTrue(g.move(1, 30f, 0f, 30).isEmpty())
    }

    @Test fun twoFingersLiftedQuicklyRightClick() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        assertEquals(listOf(Action.StopCoast), g.down(2, 200f, 100f, 20))
        assertTrue(g.up(1, 100f, 100f, 150).isEmpty())
        assertEquals(listOf(Action.RightClick), g.up(2, 200f, 100f, 200))
    }

    @Test fun twoFingersLiftedLateDoNotClick() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        g.down(2, 200f, 100f, 20)
        assertTrue(g.up(1, 100f, 100f, 250).isEmpty())
        assertTrue(g.up(2, 200f, 100f, 350).isEmpty())
        g.down(1, 100f, 100f, 1_000)
        g.down(2, 200f, 100f, 1_010)
        assertTrue(g.up(1, 100f, 100f, 1_400).isEmpty())
        assertTrue(g.up(2, 200f, 100f, 1_410).isEmpty())
    }

    @Test fun threeFingersMakeNoRightClick() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.down(2, 50f, 0f, 10)
        assertTrue(g.down(3, 100f, 0f, 20).isEmpty())
        assertTrue(g.up(1, 0f, 0f, 100).isEmpty())
        assertTrue(g.up(2, 50f, 0f, 110).isEmpty())
        assertTrue(g.up(3, 100f, 0f, 120).isEmpty())
    }

    @Test fun twoFingersMovingTogetherScrollFromWhereTheyLanded() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        g.down(2, 200f, 100f, 0)
        assertTrue(g.move(1, 100f, 120f, 10).isEmpty())
        assertTrue(g.move(2, 200f, 120f, 20).isEmpty())
        assertEquals(listOf(Action.ScrollStart, Action.ScrollBy(0f, 35f)), g.move(1, 100f, 150f, 30))
        assertEquals(listOf(Action.ScrollBy(0f, 15f)), g.move(2, 200f, 150f, 40))
    }

    @Test fun theFirstLiftEndsTheScrollWithTheFingersSpeedAndSpendsTheStroke() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.down(2, 100f, 0f, 0)
        g.move(1, 0f, 40f, 10)
        assertEquals(listOf(Action.ScrollStart, Action.ScrollBy(0f, 40f)), g.move(2, 100f, 40f, 20))
        assertEquals(listOf(Action.ScrollBy(0f, 10f)), g.move(1, 0f, 60f, 30))
        assertEquals(listOf(Action.ScrollBy(0f, 10f)), g.move(2, 100f, 60f, 40))
        val end = g.up(1, 0f, 60f, 45).single() as Action.ScrollEnd
        assertEquals(0f, end.vx, 1f)
        assertEquals(1_500f, end.vy, 1f)
        assertTrue(g.move(2, 100f, 120f, 60).isEmpty())
        assertTrue(g.up(2, 100f, 120f, 70).isEmpty())
        g.down(1, 10f, 10f, 1_000)
        assertEquals(listOf(Action.Click), g.up(1, 10f, 10f, 1_050))
    }

    @Test fun fingersThatStoppedBeforeTheLiftDoNotCoast() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.down(2, 100f, 0f, 0)
        g.move(1, 0f, 60f, 10)
        assertEquals(listOf(Action.ScrollEnd(0f, 0f)), g.up(1, 0f, 60f, 200))
    }

    @Test fun aFingerLeftAloneAfterTheOtherLiftedDoesNotScroll() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.down(2, 100f, 0f, 10)
        assertTrue(g.up(1, 0f, 0f, 100).isEmpty())
        assertTrue(g.move(2, 100f, 80f, 150).isEmpty())
        assertTrue(g.up(2, 100f, 80f, 200).isEmpty())
    }

    @Test fun aThirdFingerJoinsTheScrollWithoutAJump() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.down(2, 100f, 0f, 0)
        g.move(1, 0f, 50f, 10)
        g.move(2, 100f, 50f, 20)
        assertTrue(g.down(3, 300f, 290f, 30).isEmpty())
        assertEquals(listOf(Action.ScrollBy(0f, 10f)), g.move(3, 300f, 320f, 40))
    }

    @Test fun aDragIgnoresASecondFinger() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        assertEquals(listOf(Action.DragStart), g.tick(500))
        assertTrue(g.down(2, 50f, 50f, 600).isEmpty())
        assertTrue(g.move(2, 90f, 50f, 610).isEmpty())
        assertTrue(g.up(2, 90f, 50f, 620).isEmpty())
        assertEquals(listOf(Action.Move(10f, 0f)), g.move(1, 10f, 0f, 700))
        assertEquals(listOf(Action.DragEnd), g.up(1, 10f, 0f, 800))
    }

    @Test fun aCancelEndsADragOrAScroll() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.tick(500)
        assertEquals(listOf(Action.DragEnd), g.cancel())
        g.down(1, 0f, 0f, 1_000)
        g.down(2, 100f, 0f, 1_000)
        g.move(1, 0f, 50f, 1_010)
        assertEquals(listOf(Action.ScrollEnd(0f, 0f)), g.cancel())
        g.down(1, 0f, 0f, 2_000)
        assertTrue(g.cancel().isEmpty())
        assertEquals(0, g.fingers)
        g.down(1, 5f, 5f, 3_000)
        assertEquals(listOf(Action.Click), g.up(1, 5f, 5f, 3_050))
    }
}
