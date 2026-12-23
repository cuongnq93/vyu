package io.github.cuongnq93.vyu.protocol.pairing

/**
 * A password typed on the deck's Mac keyboard (the laptop posture: no text field, no input method),
 * in a CharArray that [take] and [clear] zero. At most [capacity] characters: the Mac's rules set no
 * upper bound, and nobody types 256.
 */
class PasswordBuffer(private val capacity: Int = MAX) {
    private val chars = CharArray(capacity)
    var length = 0
        private set
    val isEmpty: Boolean get() = length == 0

    fun append(c: Char): Boolean {
        if (length >= capacity) return false
        chars[length++] = c
        return true
    }

    fun delete() {
        if (length == 0) return
        // A low surrogate after a high one is one character: both go.
        val pair = length >= 2 && chars[length - 1].isLowSurrogate() && chars[length - 2].isHighSurrogate()
        repeat(if (pair) 2 else 1) { chars[--length] = '\u0000' }
    }

    /** What was typed, as a new array the caller zeroes; this buffer is zeroed and empty after. */
    fun take(): CharArray {
        val out = chars.copyOf(length)
        clear()
        return out
    }

    fun clear() {
        chars.fill('\u0000')
        length = 0
    }

    /** The backing array, for the test that proves [take] and [clear] zero it. */
    internal fun backing(): CharArray = chars

    companion object {
        const val MAX = 256
    }
}
