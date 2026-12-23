package io.github.cuongnq93.vyu.protocol.input

/**
 * A held key that repeats (delete, the arrows, space, return; MacKeyboard's `repeats`): one press as
 * it goes down, another after [DELAY_MS], then one every [INTERVAL_MS], each a whole press (down and
 * up), since the Mac does not repeat a key a device sends. Android's ViewConfiguration values.
 */
object KeyRepeat {
    const val DELAY_MS = 500L
    const val INTERVAL_MS = 50L

    /** How many presses a key held for [heldMs] has sent. */
    fun presses(heldMs: Long): Int =
        if (heldMs < DELAY_MS) 1 else 2 + ((heldMs - DELAY_MS) / INTERVAL_MS).toInt()

    /** When the press after [count] presses is due, in ms after the key went down. */
    fun nextAt(count: Int): Long = DELAY_MS + (count - 1).coerceAtLeast(0) * INTERVAL_MS
}
