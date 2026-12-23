package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.client.LinkWindow
import org.junit.Assert.assertEquals
import org.junit.Test

class LinkWindowTest {
    @Test fun anEmptyWindowReadsMinusOneEverywhere() {
        val s = LinkWindow().close(1.0)
        assertEquals(0, s.fps)
        assertEquals(-1, s.frameAgeMs)
        assertEquals(-1, s.frameAgeMaxMs)
        assertEquals(-1, s.rttMs)
        assertEquals(-1, s.rttMaxMs)
    }

    @Test fun anOddCountTakesTheMiddleAndAnEvenOneAveragesTheTwoMiddleOnes() {
        val w = LinkWindow()
        listOf(30.0, 10.0, 20.0).forEach { w.frame(it) }
        val odd = w.close(1.0)
        assertEquals(20, odd.frameAgeMs)
        assertEquals(30, odd.frameAgeMaxMs)
        listOf(41.0, 10.0, 31.0, 20.0).forEach { w.frame(it) }
        val even = w.close(1.0)
        assertEquals(26, even.frameAgeMs) // the middle two of 10, 20, 31, 41 are 20 and 31: 25.5, half up
        assertEquals(41, even.frameAgeMaxMs)
    }

    @Test fun anEvenMedianRoundsHalfUp() {
        val w = LinkWindow()
        listOf(10, 20, 31, 41).forEach { w.roundTrip(it) }
        val s = w.close(1.0)
        assertEquals(26, s.rttMs) // (20 + 31) / 2 = 25.5
        assertEquals(41, s.rttMaxMs)
    }

    @Test fun aNegativeAgeCountsAsZero() {
        val w = LinkWindow()
        w.frame(-40.0)
        val s = w.close(1.0)
        assertEquals(0, s.frameAgeMs)
        assertEquals(0, s.frameAgeMaxMs)
    }

    @Test fun aNonFiniteAgeIsNoSampleButTheFrameStillCountsTowardFps() {
        val w = LinkWindow()
        w.frame(Double.NaN)
        w.frame(Double.POSITIVE_INFINITY)
        val s = w.close(1.0)
        assertEquals(2, s.fps)
        assertEquals(-1, s.frameAgeMs)
        assertEquals(-1, s.frameAgeMaxMs)
    }

    @Test fun fpsIsNormalisedByTheElapsedTime() {
        val w = LinkWindow()
        repeat(30) { w.frame(5.0) }
        assertEquals(24, w.close(1.25).fps)
    }
}
