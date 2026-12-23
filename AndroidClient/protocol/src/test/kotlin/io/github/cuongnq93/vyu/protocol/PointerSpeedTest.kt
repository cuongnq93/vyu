package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.PointerSpeed
import org.junit.Assert.assertEquals
import org.junit.Test

class PointerSpeedTest {
    @Test fun fiveSteps() = assertEquals(listOf(0.6f, 0.8f, 1f, 1.25f, 1.5f), PointerSpeed.FACTORS)
    @Test fun theDefaultIsOneToOne() = assertEquals(1f, PointerSpeed.factor(PointerSpeed.DEFAULT))
    @Test fun outOfRangeIsClamped() {
        assertEquals(0.6f, PointerSpeed.factor(-3))
        assertEquals(1.5f, PointerSpeed.factor(9))
    }
}
