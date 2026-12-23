package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.policy.ResolveQueue
import io.github.cuongnq93.vyu.protocol.policy.ResolveQueue.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolveQueueTest {
    private val q = ResolveQueue<String> { it }

    private fun List<Action<String>>.resolve(): Action.Resolve<String> = filterIsInstance<Action.Resolve<String>>().single()

    private fun List<Action<String>>.retry(): Action.Retry = filterIsInstance<Action.Retry>().single()

    @Test fun oneResolveAtATimeInTheOrderFound() {
        val a = q.found("A").resolve()
        assertEquals("A", a.item)
        assertEquals(emptyList<Action<String>>(), q.found("B"))
        assertEquals("B", q.resolved(a.serial, "A").resolve().item)
    }

    @Test fun aServiceFoundTwiceIsQueuedOnce() {
        val a = q.found("A").resolve()
        q.found("B")
        assertEquals(emptyList<Action<String>>(), q.found("B"))
        assertEquals(emptyList<Action<String>>(), q.found("A"))
        val b = q.resolved(a.serial, "A").resolve()
        assertEquals("B", b.item)
        assertEquals(emptyList<Action<String>>(), q.resolved(b.serial, "B"))
    }

    @Test fun aRefusedResolveIsTriedAgainAfterOneTwoAndFourSecondsThenWaitsForDiscovery() {
        var r = q.found("A").resolve()
        for (wait in listOf(1_000L, 2_000L, 4_000L)) {
            val retry = q.failed(r.serial, ResolveQueue.ALREADY_ACTIVE).retry()
            assertEquals(wait, retry.delayMs)
            r = q.retryDue("A", retry.token).resolve()
        }
        assertEquals(listOf(Action.GaveUp("A")), q.failed(r.serial, ResolveQueue.ALREADY_ACTIVE))
        // Found again: the retries start over.
        r = q.found("A").resolve()
        assertEquals(1_000L, q.failed(r.serial, ResolveQueue.ALREADY_ACTIVE).retry().delayMs)
    }

    @Test fun aRefusedResolveLetsTheNextServiceGo() {
        val a = q.found("A").resolve()
        q.found("B")
        val actions = q.failed(a.serial, ResolveQueue.ALREADY_ACTIVE)
        assertEquals("A", actions.retry().name)
        assertEquals("B", actions.resolve().item)
    }

    @Test fun anotherFailureWaitsForDiscovery() {
        val a = q.found("A").resolve()
        assertEquals(emptyList<Action<String>>(), q.failed(a.serial, 0))
        assertEquals("A", q.found("A").resolve().item)
    }

    @Test fun theWatchdogMovesOnAndTriesTheStuckServiceAgain() {
        val a = q.found("A").resolve()
        q.found("B")
        val actions = q.watchdog(a.serial)
        val retry = actions.retry()
        assertEquals("A", retry.name)
        val b = actions.resolve()
        assertEquals("B", b.item)
        // A's retry comes while B resolves: A waits its turn.
        assertEquals(emptyList<Action<String>>(), q.retryDue("A", retry.token))
        assertEquals("A", q.resolved(b.serial, "B").resolve().item)
    }

    @Test fun aWatchdogForAResolveThatAnsweredDoesNothing() {
        val a = q.found("A").resolve()
        q.resolved(a.serial, "A")
        assertEquals(emptyList<Action<String>>(), q.watchdog(a.serial))
        assertNull(q.inFlight(a.serial))
    }

    @Test fun aLateAnswerAfterTheWatchdogCountsButMovesNothing() {
        val a = q.found("A").resolve()
        q.found("B")
        val actions = q.watchdog(a.serial)
        val b = actions.resolve()
        // A answers after all: its retry is dropped, B stays the one in flight.
        assertEquals(emptyList<Action<String>>(), q.resolved(a.serial, "A"))
        assertEquals(emptyList<Action<String>>(), q.retryDue("A", actions.retry().token))
        assertEquals("B", q.inFlight(b.serial))
        // And a late failure of A changes nothing either.
        assertEquals(emptyList<Action<String>>(), q.failed(a.serial, ResolveQueue.ALREADY_ACTIVE))
        assertEquals("B", q.inFlight(b.serial))
    }

    @Test fun aLostServiceIsNeitherResolvedNorRetried() {
        val a = q.found("A").resolve()
        q.found("B")
        q.lost("B")
        assertEquals(emptyList<Action<String>>(), q.resolved(a.serial, "A"))
        val c = q.found("C").resolve()
        val retry = q.failed(c.serial, ResolveQueue.ALREADY_ACTIVE).retry()
        q.lost("C")
        assertFalse(q.isPresent("C"))
        assertEquals(emptyList<Action<String>>(), q.retryDue("C", retry.token))
    }

    @Test fun aServiceFoundAgainDuringItsRetryWaitIsQueuedOnce() {
        val a = q.found("A").resolve()
        val retry = q.failed(a.serial, ResolveQueue.ALREADY_ACTIVE).retry()
        val again = q.found("A").resolve()
        assertEquals("A", again.item)
        // The old retry's token no longer counts.
        assertEquals(emptyList<Action<String>>(), q.retryDue("A", retry.token))
        assertTrue(q.isPresent("A"))
        assertEquals("A", q.inFlight(again.serial))
    }
}
