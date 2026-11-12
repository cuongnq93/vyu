package app.sill.protocol.client

import app.sill.protocol.policy.RemoteDialPolicy
import app.sill.protocol.policy.RemoteDialPolicy.Candidate
import app.sill.protocol.tls.PinMismatchException
import app.sill.protocol.tls.SillTls
import java.net.SocketTimeoutException
import kotlin.concurrent.thread

/**
 * A saved Mac's dial from afar (Android spec §12, iOS's RemoteConnector): its candidates raced, each
 * [staggerMs] after the one before or at once when one fails; the first [attempt] to return (pinned,
 * its handshake done) wins, every other is cancelled and a late one [discard]ed; [wholeMs] in all.
 * Blocking: call [run] off the main thread; [cancel] from any thread.
 *
 * Every attempt is pinned to the saved Mac's own [pin] (never null, spec Q1). Beside the TLS layer's
 * own pin, a returned value counts only when [peerKey] says a key that [RemoteDialPolicy.takesKey]
 * takes for [pin]; any other is discarded and ends as a [PinMismatchException].
 */
class RemoteConnector<T : Any>(
    private val candidates: List<Candidate>,
    private val attempt: (Candidate, SillTls.Dial) -> T,
    private val discard: (T) -> Unit,
    private val pin: ByteArray,
    private val peerKey: (T) -> ByteArray?,
    private val staggerMs: Long = RemoteDialPolicy.STAGGER_MS,
    private val wholeMs: Long = RemoteDialPolicy.WHOLE_DIAL_MS,
) {
    sealed interface Result<out T> {
        class Won<T>(val value: T, val candidate: Candidate) : Result<T>

        /** Every attempt's end, in the order they ended; one still running when the dial ran out ends with a SocketTimeoutException. */
        class Failed(val ends: List<Pair<Candidate, Throwable>>) : Result<Nothing>
    }

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = Object()
    private val dials = arrayOfNulls<SillTls.Dial>(candidates.size)
    private val ended = BooleanArray(candidates.size)
    private val ends = ArrayList<Pair<Candidate, Throwable>>()
    private var winner: Result.Won<T>? = null
    private var winnerIndex = -1
    private var started = 0
    private var nextStartAt = 0L
    private var over = false
    private var cancelled = false

    fun cancel() = synchronized(lock) {
        cancelled = true
        lock.notifyAll()
    }

    fun run(): Result<T> {
        if (candidates.isEmpty()) return Result.Failed(emptyList())
        val deadline = System.nanoTime() + wholeMs * 1_000_000
        synchronized(lock) {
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
                lock.wait(maxOf(1L, (until - now) / 1_000_000))
            }
            over = true
            for (i in 0 until started) {
                if (i == winnerIndex) continue
                dials[i]?.cancel()
                if (!ended[i] && winner == null) {
                    ended[i] = true
                    ends += candidates[i] to SocketTimeoutException(if (cancelled) "cancelled" else "the dial ran out")
                }
            }
            return winner ?: Result.Failed(ends.toList())
        }
    }

    /** Under [lock]. */
    private fun start(i: Int) {
        val c = candidates[i]
        val dial = SillTls.Dial().also { dials[i] = it }
        thread(isDaemon = true, name = "sill-remote-$i") {
            val outcome = runCatching { attempt(c, dial) }
            // A value counts only with the pinned key, whatever the TLS layer said.
            val checked = outcome.mapCatching { v ->
                val fp = peerKey(v)
                if (!RemoteDialPolicy.takesKey(fp, pin)) {
                    discard(v)
                    throw PinMismatchException(fp ?: ByteArray(0), null)
                }
                v
            }
            var late: T? = null
            synchronized(lock) {
                if (ended[i]) {
                    late = checked.getOrNull()
                } else {
                    ended[i] = true
                    checked.fold(
                        { v -> if (winner == null && !over) { winner = Result.Won(v, c); winnerIndex = i } else late = v },
                        { e -> if (!over) { ends += c to e; nextStartAt = System.nanoTime() } },
                    )
                }
                lock.notifyAll()
            }
            late?.let(discard)
        }
    }
}
