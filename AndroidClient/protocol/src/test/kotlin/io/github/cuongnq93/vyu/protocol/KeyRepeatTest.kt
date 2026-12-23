package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.KeyRepeat
import org.junit.Assert.assertEquals
import org.junit.Test

/** Held keys repeat after 500 ms, then every 50 ms (Android's ViewConfiguration). */
class KeyRepeatTest {
    @Test fun oneUntilTheDelay() {
        assertEquals(1, KeyRepeat.presses(0))
        assertEquals(1, KeyRepeat.presses(499))
    }

    @Test fun thenOneEveryInterval() {
        assertEquals(2, KeyRepeat.presses(500))
        assertEquals(2, KeyRepeat.presses(549))
        assertEquals(3, KeyRepeat.presses(550))
        assertEquals(22, KeyRepeat.presses(1_500))
    }

    @Test fun nextAtMatchesPresses() {
        assertEquals(500L, KeyRepeat.nextAt(1))
        assertEquals(550L, KeyRepeat.nextAt(2))
        for (count in 1..200) {
            assertEquals(count, KeyRepeat.presses(KeyRepeat.nextAt(count) - 1))
            assertEquals(count + 1, KeyRepeat.presses(KeyRepeat.nextAt(count)))
        }
    }
}
