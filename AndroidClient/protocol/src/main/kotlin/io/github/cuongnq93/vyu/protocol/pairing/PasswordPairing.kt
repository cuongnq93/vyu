package io.github.cuongnq93.vyu.protocol.pairing

import io.github.cuongnq93.vyu.protocol.model.PairRequest
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.text.Normalizer

/**
 * Pairing with a password (Pairing.swift's PasswordPairing, password spec 4): kind 19's second
 * generation, whose methods are `password` (the Mac's unattended password: paired for good) and
 * `oneTime` (the one-time password its menu shows: one guest session). One field takes both:
 * what was typed says which ([classify]).
 *
 * What was typed stays in CharArrays that the caller and [Typed.wipe] zero; no String of it is made,
 * but for [classify]'s NFC of a password with a character at or above U+0300, which goes through a
 * String (java.text.Normalizer takes and returns Strings; they cannot be zeroed). Swift folds by grapheme cluster; here a code point followed by
 * combining marks is kept as it is, which is what Swift's cluster does with it, up to clusters that
 * Unicode joins by other rules than combining marks (which no one types in a one-time password).
 */
object PasswordPairing {
    const val ONE_TIME_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val ONE_TIME_LENGTH = 8
    /** A protocol constant kept from Sill byte for byte: renaming it would break pairing with every build, Sill's own included (NOTICE). */
    const val GENERATION = "sill-pair-v2"

    /** The hyphen-like characters a person may type between the one-time password's groups. */
    private val DASHES = setOf(0x2D, 0x2010, 0x2011, 0x2012, 0x2013, 0x2014, 0x2212)

    sealed interface Typed {
        /** Kind 19's method; null for [Empty], which sends nothing. */
        val method: String?

        /** Zeroes what this holds. */
        fun wipe()

        data object Empty : Typed {
            override val method: String? = null
            override fun wipe() = Unit
        }

        /** The unattended password as typed (case and spaces kept), in NFC. */
        class Password(val chars: CharArray) : Typed {
            override val method: String = PairRequest.PASSWORD
            override fun wipe() = chars.fill('\u0000')
        }

        /** The one-time password, folded: its 8 characters, upper case. */
        class OneTime(val chars: CharArray) : Typed {
            override val method: String = PairRequest.ONE_TIME
            override fun wipe() = chars.fill('\u0000')
        }
    }

    /** What extends the grapheme cluster before it: marks, ZWNJ and ZWJ, emoji modifiers and tag characters. */
    private fun isMark(cp: Int): Boolean = when {
        cp == 0x200C || cp == 0x200D -> true
        cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F -> true
        else -> when (Character.getType(cp).toByte()) {
            Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> true
            else -> false
        }
    }

    /** The index after the extenders that follow the code point at [from] (which is [count] chars long). */
    private fun clusterEnd(typed: CharArray, from: Int, count: Int): Int {
        var end = from + count
        while (end < typed.size) {
            val next = Character.codePointAt(typed, end)
            if (!isMark(next)) break
            end += Character.charCount(next)
        }
        return end
    }

    /** [typed] without white space (U+00A0 included) or hyphen-like characters, its ASCII letters upper case. */
    fun fold(typed: CharArray): CharArray {
        val out = CharArray(typed.size)
        var n = 0
        var i = 0
        while (i < typed.size) {
            val cp = Character.codePointAt(typed, i)
            val end = clusterEnd(typed, i, Character.charCount(cp))
            val marked = end > i + Character.charCount(cp)
            // Swift reads a cluster's white space from its first scalar; a dash or a letter with
            // extenders is no longer that character and is kept.
            if (SafeText.isWhitespace(cp)) {
                // dropped, extenders and all
            } else if (marked) {
                for (k in i until end) out[n++] = typed[k]
            } else if (!SafeText.isWhitespace(cp) && cp !in DASHES) {
                out[n++] = if (cp in 'a'.code..'z'.code) (cp - 32).toChar() else typed[i]
                if (Character.charCount(cp) == 2) out[n++] = typed[i + 1]
            }
            i = end
        }
        val folded = out.copyOf(n)
        out.fill('\u0000')
        return folded
    }

    /**
     * Which password [typed] is: nothing (only white space); the one-time password (folded, exactly
     * [ONE_TIME_LENGTH] characters of [ONE_TIME_ALPHABET]); else the unattended password, in NFC.
     * Copies: the caller zeroes [typed], and the result's [Typed.wipe] its own.
     */
    fun classify(typed: CharArray): Typed {
        var i = 0
        var blank = true
        while (i < typed.size) {
            val cp = Character.codePointAt(typed, i)
            if (!SafeText.isWhitespace(cp)) { blank = false; break }
            i = clusterEnd(typed, i, Character.charCount(cp))
        }
        if (blank) return Typed.Empty
        val folded = fold(typed)
        val oneTime = folded.size == ONE_TIME_LENGTH && folded.all { it in ONE_TIME_ALPHABET }
        if (oneTime) return Typed.OneTime(folded)
        folded.fill('\u0000')
        val wrapped = CharBuffer.wrap(typed)
        // Everything below U+0300 is already NFC with whatever follows it (nothing below composes),
        // so such a password never becomes a String.
        val nfc = if (typed.all { it < '\u0300' }) typed.copyOf()
        else Normalizer.normalize(wrapped, Normalizer.Form.NFC).toCharArray()
        return Typed.Password(nfc)
    }

    /**
     * K for [typed] at the Mac whose key is [macFingerprint] (password spec 4.3): PBKDF2-HMAC-SHA256
     * of its UTF-8, salted with "sill-pair-v2 password" (or "sill-pair-v2 oneTime") and the
     * fingerprint, 600,000 rounds, 32 bytes. Seconds on a phone: off the main thread, and before the
     * connection opens. Null for [Typed.Empty]. Does not wipe [typed].
     */
    fun key(typed: Typed, macFingerprint: ByteArray): ByteArray? {
        val (chars, salt) = when (typed) {
            Typed.Empty -> return null
            is Typed.Password -> typed.chars to "$GENERATION password"
            is Typed.OneTime -> typed.chars to "$GENERATION oneTime"
        }
        val utf8 = utf8(chars)
        if (utf8.isEmpty()) {
            utf8.fill(0)
            return null
        }
        return try {
            Crypto.pbkdf2HmacSha256(utf8, salt.toByteArray(Charsets.UTF_8) + macFingerprint, PairingProof.ROUNDS)
        } finally {
            utf8.fill(0)
        }
    }

    /** The one-time password as the Mac shows it, "K7M2‑X9PQ" (a non-breaking hyphen); anything not 8 characters as it is. */
    fun display(oneTime: String): String =
        if (oneTime.length != ONE_TIME_LENGTH) oneTime else oneTime.take(4) + "‑" + oneTime.takeLast(4)

    /** TEST ONLY: the byte-wise PBKDF2 at 600,000 rounds, for the check against PBEKeySpec. */
    internal fun pbkdf2ForTest(password: ByteArray, salt: ByteArray): ByteArray =
        Crypto.pbkdf2HmacSha256(password, salt, PairingProof.ROUNDS)

    private fun utf8(chars: CharArray): ByteArray {
        val encoder = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
            .replaceWith(byteArrayOf(0xEF.toByte(), 0xBF.toByte(), 0xBD.toByte()))
        // One buffer, big enough for every case (a char is at most 3 bytes), so nothing is reallocated
        // and left behind unzeroed.
        val out = ByteBuffer.allocate(chars.size * 3 + 3)
        try {
            encoder.encode(CharBuffer.wrap(chars), out, true)
            encoder.flush(out)
            return out.array().copyOf(out.position())
        } finally {
            out.array().fill(0)
        }
    }
}
