package io.github.cuongnq93.vyu.protocol.pairing

/**
 * A vyu://pair link as a field shows it once pasted (Task 15's review): the value of every parameter that
 * proves a pairing (`s`, the single-use secret, and any `code`, `proof` or `secret` a link may carry) as
 * bullets, one a character, so the text keeps its length and the field's offsets map one to one. The Mac's
 * name, key, port and addresses stay readable. Text that is not a link is as typed.
 */
object PairLinkMask {
    private val SECRET_KEYS = setOf("s", "code", "proof", "secret")
    private const val BULLET = '\u2022'

    fun mask(text: String): String {
        if (!text.trim().startsWith("vyu://", ignoreCase = true)) return text
        val query = text.indexOf('?')
        if (query < 0) return text
        val end = text.indexOf('#', query).let { if (it < 0) text.length else it }
        val out = StringBuilder(text)
        var start = query + 1
        while (start <= end) {
            val amp = text.indexOf('&', start).let { if (it < 0 || it > end) end else it }
            val eq = text.indexOf('=', start)
            if (eq in start until amp && text.substring(start, eq).lowercase() in SECRET_KEYS) {
                for (i in eq + 1 until amp) out.setCharAt(i, BULLET)
            }
            start = amp + 1
        }
        return out.toString()
    }
}
