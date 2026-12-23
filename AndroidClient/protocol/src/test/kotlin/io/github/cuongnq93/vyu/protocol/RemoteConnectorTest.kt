package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.client.RemoteConnector
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy.Candidate
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteConnectorTest {
    private val a = Candidate("100.64.0.1", 7455, "vpn", "Tailscale")
    private val b = Candidate("192.168.1.9", 7455, "lan", "Wi-Fi")
    private val c = Candidate("203.0.113.9", 7455, "internet", "Router")
    private val pin = ByteArray(32) { 1 }
    private val other = ByteArray(32) { 2 }

    /** A connector whose every session value says [pin] as its peer key unless [peerKey] says otherwise. */
    private fun connector(
        candidates: List<Candidate>,
        attempt: (Candidate, VyuTls.Dial) -> String,
        discard: (String) -> Unit = {},
        staggerMs: Long = 1_000,
        wholeMs: Long = 20_000,
        peerKey: (String) -> ByteArray? = { pin },
    ) = RemoteConnector(candidates, attempt, discard, pin, peerKey, staggerMs, wholeMs)

    /** An attempt that waits until its dial is cancelled, then fails as a cancelled dial does. */
    private fun hang(dial: VyuTls.Dial): Nothing {
        while (!dial.isCancelled) Thread.sleep(5)
        throw IOException("cancelled")
    }

    @Test fun theFirstToAnswerWinsAndTheRestNeverStart() {
        val started = Collections.synchronizedList(mutableListOf<Candidate>())
        val r = connector(listOf(a, b), { cand, _ -> started += cand; "won" }, staggerMs = 5_000).run()
        assertTrue(r is RemoteConnector.Result.Won)
        assertEquals(a, (r as RemoteConnector.Result.Won).candidate)
        assertEquals(listOf(a), started.toList())
    }

    @Test fun aSlowFirstLetsTheNextStartAfterTheStaggerAndIsCancelled() {
        val dials = Collections.synchronizedMap(mutableMapOf<Candidate, VyuTls.Dial>())
        val t0 = System.nanoTime()
        val r = connector(listOf(a, b), { cand, dial ->
            dials[cand] = dial
            if (cand == a) hang(dial) else "b"
        }, staggerMs = 100).run() as RemoteConnector.Result.Won
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(b, r.candidate)
        assertTrue("won after $ms ms", ms in 90..1_000)
        Thread.sleep(50)
        assertTrue(dials.getValue(a).isCancelled)
        assertTrue(!dials.getValue(b).isCancelled) // the winner's dial is its session's socket
    }

    @Test fun aFailureStartsTheNextAtOnce() {
        val t0 = System.nanoTime()
        val r = connector(listOf(a, b), { cand, _ -> if (cand == a) throw IOException("refused") else "b" }, staggerMs = 5_000).run()
        assertEquals(b, (r as RemoteConnector.Result.Won).candidate)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 1_000)
    }

    @Test fun allFailingTellsEachEndInTheOrderTheyEnded() {
        val r = connector(listOf(a, b, c), { cand, _ -> throw IOException(cand.host) }, staggerMs = 5_000).run()
        val ends = (r as RemoteConnector.Result.Failed).ends
        assertEquals(listOf(a, b, c), ends.map { it.first })
        assertEquals(listOf("100.64.0.1", "192.168.1.9", "203.0.113.9"), ends.map { it.second.message })
    }

    @Test fun theWholeDialRunsOut() {
        val t0 = System.nanoTime()
        val r = connector(listOf(a, b), { _, dial -> hang(dial) }, staggerMs = 50, wholeMs = 300).run()
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("ran $ms ms", ms in 280..1_500)
        val ends = (r as RemoteConnector.Result.Failed).ends
        assertEquals(setOf(a, b), ends.map { it.first }.toSet())
        assertTrue(ends.all { it.second is java.net.SocketTimeoutException })
    }

    @Test fun aLateWinnerIsDiscarded() {
        val release = CountDownLatch(1)
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        val done = CountDownLatch(1)
        try {
            val r = connector(listOf(a, b), { cand, _ -> if (cand == a) { release.await(); "a" } else "b" }, { discarded += it; done.countDown() }, staggerMs = 20).run()
            assertEquals("b", (r as RemoteConnector.Result.Won).value)
            release.countDown()
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertEquals(listOf("a"), discarded.toList())
        } finally {
            release.countDown()
        }
    }

    @Test fun cancelEndsTheDial() {
        val connector = connector(listOf(a), { _, dial -> hang(dial) }, staggerMs = 50, wholeMs = 10_000)
        thread { Thread.sleep(100); connector.cancel() }
        val t0 = System.nanoTime()
        assertTrue(connector.run() is RemoteConnector.Result.Failed)
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 2_000)
    }

    @Test fun noCandidatesIsAFailureWithNoEnds() =
        assertTrue((connector(emptyList(), { _, _ -> "x" }).run() as RemoteConnector.Result.Failed).ends.isEmpty())

    @Test fun aCandidateAnsweringWithAnotherKeyNeverWinsEvenFirst() {
        val done = CountDownLatch(1)
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        val r = connector(
            listOf(a, b),
            { cand, _ -> if (cand == a) "a" else { done.await(); "b" } }, // b answers only after a's wrong key was refused
            { discarded += it; done.countDown() },
            staggerMs = 5_000,
            peerKey = { if (it == "a") other else pin },
        ).run()
        assertEquals(b, (r as RemoteConnector.Result.Won).candidate)
        assertEquals(listOf("a"), discarded.toList())
    }

    @Test fun aWrongKeyFailsAsAPinMismatchEvenIfItsDiscardThrows() {
        val r = connector(listOf(a), { _, _ -> "a" }, { throw IllegalStateException("boom") }, peerKey = { other }).run()
        val e = (r as RemoteConnector.Result.Failed).ends.single().second
        assertTrue(e is PinMismatchException)
        assertTrue((e as PinMismatchException).seen.contentEquals(other))
    }

    @Test fun aSessionWithNoKeyNeverWins() {
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        val r = connector(listOf(a), { _, _ -> "a" }, { discarded += it }, peerKey = { null }).run()
        assertTrue(r is RemoteConnector.Result.Failed)
        assertEquals(listOf("a"), discarded.toList())
    }

    @Test fun aPeerKeyThatThrowsDiscardsTheSessionAndFailsTheAttempt() {
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        val r = connector(listOf(a), { _, _ -> "a" }, { discarded += it }, peerKey = { throw IllegalStateException("no key") }).run()
        val e = (r as RemoteConnector.Result.Failed).ends.single().second
        assertEquals("no key", e.message)
        assertEquals(listOf("a"), discarded.toList())
    }

    @Test fun aLateDiscardThatThrowsDoesNotReachTheThread() {
        val seen = Collections.synchronizedList(mutableListOf<Throwable>())
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> seen += e }
        try {
            val release = CountDownLatch(1)
            val called = CountDownLatch(1)
            try {
                val r = connector(listOf(a, b), { cand, _ -> if (cand == a) { release.await(); "a" } else "b" }, { called.countDown(); throw IllegalStateException("boom") }, staggerMs = 20).run()
                assertTrue(r is RemoteConnector.Result.Won)
                release.countDown()
                assertTrue(called.await(5, TimeUnit.SECONDS))
                joinRemoteThreads()
                assertTrue("uncaught: $seen", seen.isEmpty())
            } finally {
                release.countDown()
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(old)
        }
    }

    private fun joinRemoteThreads() {
        Thread.getAllStackTraces().keys.filter { it.name.startsWith("vyu-remote-") }.forEach { it.join(5_000) }
    }

    @Test fun cancelNeverReturnsAWinner() {
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        lateinit var c: RemoteConnector<String>
        c = connector(listOf(a), { _, _ -> "a" }, { discarded += it }, peerKey = { c.cancel(); pin })
        val r = c.run()
        assertTrue(r is RemoteConnector.Result.Failed)
        joinRemoteThreads()
        assertEquals(listOf("a"), discarded.toList())
    }

    @Test fun aCancelRightAfterTheWinWinsNothing() {
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        val c = connector(listOf(a), { _, _ -> "a" }, { discarded += it })
        c.afterWin = { c.cancel() } // under the lock, which is reentrant
        val r = c.run()
        assertTrue(r is RemoteConnector.Result.Failed)
        assertEquals(listOf("a"), discarded.toList())
    }

    @Test fun anInterruptedRunCancelsEveryDial() {
        val started = CountDownLatch(1)
        val dials = Collections.synchronizedList(mutableListOf<VyuTls.Dial>())
        val c = connector(listOf(a), { _, dial -> dials += dial; started.countDown(); hang(dial) }, wholeMs = 60_000)
        var thrown: Throwable? = null
        val t = thread { try { c.run() } catch (e: Throwable) { thrown = e } }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        t.interrupt()
        t.join(5_000)
        assertTrue(thrown is InterruptedException)
        assertTrue(dials.single().isCancelled)
        joinRemoteThreads()
    }

    @Test fun aPinThatIsNotAFingerprintIsRefused() {
        var refused = false
        try { RemoteConnector<String>(listOf(a), { _, _ -> "x" }, {}, ByteArray(5), { pin }) } catch (_: IllegalArgumentException) { refused = true }
        assertTrue(refused)
    }

    @Test fun aLateWrongKeyIsDiscardedOnce() {
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        val discarded = Collections.synchronizedList(mutableListOf<String>())
        try {
            val r = connector(listOf(a, b), { cand, _ -> if (cand == a) { release.await(); "a" } else "b" }, { discarded += it; done.countDown() }, staggerMs = 20, peerKey = { if (it == "a") other else pin }).run()
            assertEquals(b, (r as RemoteConnector.Result.Won).candidate)
            release.countDown()
            assertTrue(done.await(5, TimeUnit.SECONDS))
            joinRemoteThreads()
            assertEquals(listOf("a"), discarded.toList())
        } finally {
            release.countDown()
        }
    }
}
