package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import java.io.IOException

/**
 * A vyu://pair link's pairing (Android spec §12, password spec §4): its addresses in the dial order, one at
 * a time (its secret is single-use), every one pinned to the link's key and to no other; the first that
 * answers decides. Blocking: the caller runs it off the main thread. Never an ask.
 */
object LinkPairing {
    sealed interface Result<out T> {
        data class Answered<T>(val candidate: RemoteDialPolicy.Candidate, val answer: T) : Result<T>

        /** None answered; [otherKey]: one of them answered with another key ("not that Mac", not "unreachable"). */
        data class None(val otherKey: Boolean) : Result<Nothing>
    }

    /**
     * [attempt] pairs at one address pinned to the key it is handed (a copy of [pin] each time); an IOException
     * (another key, PinMismatchException, among them) moves on to the next address. [cancelled] stops it between them.
     */
    fun <T> run(
        candidates: List<RemoteDialPolicy.Candidate>,
        pin: ByteArray,
        cancelled: () -> Boolean,
        attempt: (RemoteDialPolicy.Candidate, ByteArray) -> T,
    ): Result<T> {
        var otherKey = false
        for (c in candidates) {
            if (cancelled()) break
            try {
                return Result.Answered(c, attempt(c, pin.copyOf()))
            } catch (e: PinMismatchException) {
                otherKey = true
            } catch (_: IOException) {
            }
        }
        return Result.None(otherKey)
    }
}
