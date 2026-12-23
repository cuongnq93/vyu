package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.policy.ReconnectPolicy
import io.github.cuongnq93.vyu.protocol.policy.RefusalSuspicion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {
    @Test fun dialsAtOnceThenBackOff() {
        assertEquals(0L, ReconnectPolicy.delayAfter(0))
        assertEquals(5_000L, ReconnectPolicy.delayAfter(1))
        assertEquals(10_000L, ReconnectPolicy.delayAfter(2))
        assertEquals(20_000L, ReconnectPolicy.delayAfter(3))
        for (n in 4 until 12) assertEquals(30_000L, ReconnectPolicy.delayAfter(n))
        assertNull(ReconnectPolicy.delayAfter(12))
    }

    @Test fun theLineGoesQuietAfterThreeDialsAndStopsAfterTwelve() {
        assertEquals(ReconnectPolicy.Line.RECONNECTING, ReconnectPolicy.line(0))
        assertEquals(ReconnectPolicy.Line.RECONNECTING, ReconnectPolicy.line(2))
        assertEquals(ReconnectPolicy.Line.QUIET, ReconnectPolicy.line(3))
        assertEquals(ReconnectPolicy.Line.QUIET, ReconnectPolicy.line(11))
        assertEquals(ReconnectPolicy.Line.STOPPED, ReconnectPolicy.line(12))
    }

    @Test fun twoDropsInARowRaiseTheSuspicion() {
        val s = RefusalSuspicion()
        assertFalse(s.dropped("A"))
        assertTrue(s.dropped("A"))
        s.connected()
        assertFalse(s.dropped("A"))
    }

    @Test fun oneMacsDropSaysNothingAboutAnother() {
        val s = RefusalSuspicion()
        assertFalse(s.dropped("A"))
        assertFalse(s.dropped("B"))
        assertTrue(s.dropped("B"))
        assertFalse(s.dropped("A"))
        assertFalse(s.dropped("B"))
    }
}
