package io.github.cuongnq93.vyu.protocol.pairing

import java.text.BreakIterator

/** Text a Mac or a device supplies, made one safe line (SafeText.swift). */
object SafeText {
    const val LABEL_LIMIT = 64

    /** Unicode's White_Space property, which Swift's `Unicode.Scalar.Properties.isWhitespace` reads. */
    fun isWhitespace(codePoint: Int): Boolean =
        codePoint in 0x09..0x0D || codePoint == 0x20 || codePoint == 0x85 || codePoint == 0xA0 || codePoint == 0x1680 ||
            codePoint in 0x2000..0x200A || codePoint == 0x2028 || codePoint == 0x2029 || codePoint == 0x202F ||
            codePoint == 0x205F || codePoint == 0x3000

    /**
     * Whitespace of every kind becomes one space, control, format, surrogate, private-use and
     * unassigned characters go, runs of spaces collapse, the ends are trimmed, and at most [limit]
     * characters (grapheme clusters) are kept.
     */
    fun label(text: String, limit: Int = LABEL_LIMIT): String {
        val out = StringBuilder()
        var pendingSpace = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (isWhitespace(cp)) {
                pendingSpace = out.isNotEmpty()
                continue
            }
            when (Character.getType(cp)) {
                Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.SURROGATE.toInt(),
                Character.PRIVATE_USE.toInt(), Character.UNASSIGNED.toInt() -> continue
            }
            if (pendingSpace) {
                out.append(' ')
                pendingSpace = false
            }
            out.appendCodePoint(cp)
        }
        val s = out.toString()
        val boundaries = graphemeBoundaries(s)
        if (boundaries.size - 1 <= limit) return s
        return s.substring(0, boundaries[limit]).trimEnd(' ')
    }

    private fun graphemeBoundaries(s: String): List<Int> {
        val it = BreakIterator.getCharacterInstance()
        it.setText(s)
        val list = ArrayList<Int>()
        var b = it.first()
        while (b != BreakIterator.DONE) {
            list.add(b)
            b = it.next()
        }
        return list
    }
}
