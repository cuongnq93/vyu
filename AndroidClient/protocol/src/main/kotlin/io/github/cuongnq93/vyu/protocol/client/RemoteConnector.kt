package io.github.cuongnq93.vyu.protocol.client

import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy.Candidate
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import java.net.SocketTimeoutException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * A saved Mac's dial from afar (Android spec §12, iOS's RemoteConnector): its candidates raced, each
 * [staggerMs] after the one before or at once when one fails; the first [attempt] to return (pinned,
 * its handshake done) wins, every other is cancelled and a late one [discard]ed; [wholeMs] in all.
 * Blocking: call [run] off the main thread; [cancel] from any thread. After [cancel] (or an interrupt)
 * [run] never returns a winner: it is discarded.
 *
 * Every attempt is pinned to the saved Mac's own [pin] (never null, spec Q1). Beside the TLS layer's
 * own pin, a returned value counts only when [peerKey] says a key that [RemoteDialPolicy.takesKey]
 * takes for [pin]; any other is discarded and ends as a [PinMismatchException]. [discard] may throw:
 * it never reaches a thread or replaces an attempt's end.
 */
class RemoteConnector<T : Any>(
    private val candidates: List<Candidate>,
    private val attempt: (Candidate, VyuTls.Dial) -> T,
    private val discard: (T) -> Unit,
    private val pin: ByteArray,
    private val peerKey: (T) -> ByteArray?,
    private val staggerMs: Long = RemoteDialPolicy.STAGGER_MS,
    private val wholeMs: Long = RemoteDialPolicy.WHOLE_DIAL_MS,
) {
    init {
        require(pin.size == 32) { "a pin is a SHA-256 fingerprint" }
    }

    sealed interface Result<out T> {
        class Won<T>(val value: T, val candidate: Candidate) : Result<T>

        /** Every attempt's end, in the order they ended; one still running when the dial ran out ends with a SocketTimeoutException. */
        class Failed(val ends: List<Pair<Candidate, Throwable>>) : Result<Nothing>
    }

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val dials = arrayOfNulls<VyuTls.Dial>(candidates.size)
    private val ended = BooleanArray(candidates.size)
    private val ends = ArrayList<Pair<Candidate, Throwable>>()
    private var winner: Result.Won<T>? = null
    private var winnerIndex = -1
    private var started = 0
    private var nextStartAt = 0L
    private var over = false
    private var cancelled = false

    /** Test hook: called under the lock right after a winner is set. Nothing in production. */
    internal var afterWin: (() -> Unit)? = null

    fun cancel() = lock.withLock {
        cancelled = true
        changed.signalAll()
    }

    fun run(): Result<T> {
        if (candidates.isEmpty()) return Result.Failed(emptyList())
        val deadline = System.nanoTime() + wholeMs * 1_000_000
        var dropped: T? = null
        val result: Result<T>
        try {
            result = lock.withLock {
                try {
                    nextStartAt = System.nanoTime()
                    while (winner == null && !cancelled) {
                        val now = System.nanoTime()
                        if (now >= deadline) break
                        if (started < candidates.size && now >= nextStartAt) {
                            start(started++)
                            nextStartAt = now + staggerMs * 1_000_000
                            continue
                        }
                        if (started == candidates.size && ended.all { it }) break
                        val until = if (started < candidates.size) minOf(nextStartAt, deadline) else deadline
                        changed.awaitNanos(maxOf(1L, until - now))
                    }
                } finally {
                    over = true
                    val w = winner
                    for (i in 0 until started) {
                        if (i == winnerIndex) continue
                        dials[i]?.cancel()
                        if (!ended[i] && w == null) {
                            ended[i] = true
                            ends += candidates[i] to SocketTimeoutException(if (cancelled) "cancelled" else "the dial ran out")
                        }
                    }
                }
                val w = winner
                if (w != null && cancelled) {
                    winner = null
                    dropped = w.value
                    ends += w.candidate to SocketTimeoutException("cancelled")
                    Result.Failed(ends.toList())
                } else w ?: Result.Failed(ends.toList())
            }
        } catch (t: Throwable) {
            // Interrupted (or worse): nothing is returned, so a winner would leak.
            val w = lock.withLock { winner.also { winner = null } }
            w?.let { runCatching { discard(it.value) } }
            throw t
        }
        dropped?.let { runCatching { discard(it) } }
        return result
    }

    /** Under [lock]. */
    private fun start(i: Int) {
        val c = candidates[i]
        val dial = VyuTls.Dial().also { dials[i] = it }
        thread(isDaemon = true, name = "vyu-remote-$i") {
            val outcome = runCatching { attempt(c, dial) }
            // A value counts only with the pinned key, whatever the TLS layer said.
            val checked = outcome.mapCatching { v ->
                val fp = try {
                    peerKey(v)
                } catch (t: Throwable) {
                    runCatching { discard(v) }
                    throw t
                }
                if (!RemoteDialPolicy.takesKey(fp, pin)) {
                    runCatching { discard(v) }
                    throw PinMismatchException(fp ?: ByteArray(0), null)
                }
                v
            }
            var late: T? = null
            lock.withLock {
                if (ended[i]) {
                    late = checked.getOrNull()
                } else {
                    ended[i] = true
                    checked.fold(
                        { v -> if (winner == null && !over) { winner = Result.Won(v, c); winnerIndex = i; afterWin?.invoke() } else late = v },
                        { e -> if (!over) { ends += c to e; nextStartAt = System.nanoTime() } },
                    )
                }
                changed.signalAll()
            }
            late?.let { runCatching { discard(it) } }
        }
    }
}
