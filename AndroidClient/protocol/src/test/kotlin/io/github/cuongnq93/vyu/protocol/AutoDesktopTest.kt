package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.policy.AutoDesktop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDesktopTest {
    @Test fun nothingStreamingAsksAtOnce() {
        val a = AutoDesktop()
        assertEquals(0L, a.onList(StreamSource.None, previous = null, now = 1_000, worstRttMs = 40))
        assertTrue(a.due(scheduledAt = 1_000, now = 1_000))
    }

    @Test fun somethingStreamingAsksNothing() {
        assertNull(AutoDesktop().onList(StreamSource.Desktop, null, 0, 0))
        assertNull(AutoDesktop().onList(StreamSource.Window(42), null, 0, 0))
    }

    @Test fun aClosedWindowWaitsTwoSecondsAndTheWorstRoundTrip() =
        assertEquals(2_080L, AutoDesktop().onList(StreamSource.None, StreamSource.Window(42), 0, 80))

    @Test fun asksAreTenSecondsApart() {
        val a = AutoDesktop()
        a.onList(StreamSource.None, null, 0, 0)
        assertTrue(a.due(0, 0))
        assertEquals(7_000L, a.onList(StreamSource.None, StreamSource.Desktop, 3_000, 0))
        assertEquals(0L, a.onList(StreamSource.None, StreamSource.Desktop, 12_000, 0))
    }

    @Test fun aPickWhileWaitingCancelsTheAsk() {
        val a = AutoDesktop()
        a.onList(StreamSource.None, StreamSource.Window(42), 0, 0)
        a.userPicked(500)
        assertFalse(a.due(scheduledAt = 0, now = 2_000))
    }

    @Test fun aPickBeforeTheWaitBeganDoesNot() {
        val a = AutoDesktop()
        a.userPicked(0)
        a.onList(StreamSource.None, StreamSource.Window(42), 100, 0)
        assertTrue(a.due(scheduledAt = 100, now = 2_100))
    }
}
