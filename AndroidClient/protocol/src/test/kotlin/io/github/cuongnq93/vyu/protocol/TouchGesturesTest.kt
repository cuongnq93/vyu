package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.TouchGestures
import io.github.cuongnq93.vyu.protocol.input.TouchGestures.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchGesturesTest {
    private fun g() = TouchGestures(slopPx = 16f)

    @Test fun aTapClicksWhereTheFingerLanded() {
        val g = g()
        assertTrue(g.down(1, 100f, 100f, 0).isEmpty())
        assertEquals(listOf(Action.Tap(100f, 100f)), g.up(1, 102f, 101f, 80))
    }

    @Test fun aFingerPastTheSlopDrags() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        assertTrue(g.move(1, 110f, 100f, 10).isEmpty())
        assertEquals(listOf(Action.DragStart(100f, 100f), Action.DragMove(130f, 100f)), g.move(1, 130f, 100f, 20))
        assertEquals(listOf(Action.DragMove(140f, 110f)), g.move(1, 140f, 110f, 30))
        assertEquals(listOf(Action.DragEnd(140f, 110f)), g.up(1, 140f, 110f, 40))
    }

    @Test fun aFingerHeldStillRightClicksOnce() {
        val g = g()
        g.down(1, 50f, 60f, 1_000)
        assertEquals(1_500L, g.deadline())
        assertTrue(g.tick(1_499).isEmpty())
        assertEquals(listOf(Action.LongPress(50f, 60f)), g.tick(1_500))
        assertNull(g.deadline())
        assertTrue(g.move(1, 300f, 60f, 1_600).isEmpty())
        assertTrue(g.up(1, 300f, 60f, 1_700).isEmpty())
    }

    @Test fun twoFingersScrollAndCarryTheirSpeed() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        assertEquals(listOf(Action.ScrollStart(150f, 100f)), g.down(2, 200f, 100f, 10))
        assertEquals(listOf(Action.ScrollBy(150f, 110f, 0f, 10f)), g.move(1, 100f, 120f, 20))
        assertEquals(listOf(Action.ScrollBy(150f, 120f, 0f, 10f)), g.move(2, 200f, 120f, 30))
        assertTrue(g.up(1, 100f, 120f, 40).isEmpty())
        val end = g.up(2, 200f, 120f, 45).single() as Action.ScrollEnd
        assertEquals(1_000f, end.vy, 1f)
        assertEquals(0f, end.vx, 1f)
    }

    @Test fun fingersThatStoppedBeforeTheLiftDoNotCoast() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.down(2, 100f, 0f, 0)
        g.move(1, 0f, 50f, 10)
        g.up(1, 0f, 50f, 300)
        val end = g.up(2, 100f, 0f, 310).single() as Action.ScrollEnd
        assertEquals(0f, end.vx)
        assertEquals(0f, end.vy)
    }

    @Test fun scrollingGoesOnWithTheFingerLeft() {
        val g = g()
        g.down(1, 100f, 100f, 0)
        g.down(2, 200f, 100f, 0)
        g.up(2, 200f, 100f, 10)
        assertEquals(listOf(Action.ScrollBy(100f, 130f, 0f, 30f)), g.move(1, 100f, 130f, 20))
    }

    @Test fun aCancelEndsWhatWasGoingOn() {
        val g = g()
        g.down(1, 0f, 0f, 0)
        g.move(1, 50f, 0f, 10)
        assertEquals(listOf(Action.DragEnd(50f, 0f)), g.cancel())
        g.down(1, 5f, 5f, 100)
        assertEquals(listOf(Action.Tap(5f, 5f)), g.up(1, 5f, 5f, 150))
    }
}
