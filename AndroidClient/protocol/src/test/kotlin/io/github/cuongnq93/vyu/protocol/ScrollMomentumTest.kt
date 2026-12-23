package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.ScrollMomentum
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollMomentumTest {
    private fun m() = ScrollMomentum(minimumSpeed = 150f, stopBelow = 0.3f)

    @Test fun aSlowLiftDoesNotCoast() = assertNull(m().start(100f, 50f))

    @Test fun aFlickStartsAtItsSpeedAndDecays() {
        val m = m()
        assertEquals(10f, m.start(600f, 0f)!!.dx, 0.001f)
        assertEquals(600f * 0.96f / 60, m.step(1.0 / 60)!!.dx, 0.01f)
        assertTrue(m.running)
    }

    @Test fun itStopsOnceAStepWouldBeTiny() {
        val m = m()
        m.start(0f, 3000f)
        var steps = 0
        while (m.step(1.0 / 60) != null) steps++
        assertFalse(m.running)
        // 50 a tick × 0.96ⁿ falls under 0.3 after about 125 ticks.
        assertTrue("steps $steps", steps in 120..130)
    }

    @Test fun aLongStallCountsAsATenthOfASecond() {
        val m = m()
        m.start(600f, 0f)
        assertEquals(600f * 0.96.pow(6.0).toFloat() * 0.1f, m.step(5.0)!!.dx, 0.01f)
    }

    @Test fun stopSaysWhetherACoastWasGoing() {
        val m = m()
        assertFalse(m.stop())
        m.start(600f, 0f)
        assertTrue(m.stop())
        assertFalse(m.running)
        assertNull(m.step(0.016))
    }
}
