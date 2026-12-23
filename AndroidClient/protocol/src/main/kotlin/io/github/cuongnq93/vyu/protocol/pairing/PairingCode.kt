package io.github.cuongnq93.vyu.protocol.pairing

/** The 12-digit typed code, its last digit a Damm check digit (Pairing.swift's PairingCode). */
object PairingCode {
    val TABLE: Array<IntArray> = arrayOf(
        intArrayOf(0, 3, 1, 7, 5, 9, 8, 6, 4, 2), intArrayOf(7, 0, 9, 2, 1, 5, 4, 8, 6, 3),
        intArrayOf(4, 2, 0, 6, 8, 7, 1, 3, 5, 9), intArrayOf(1, 7, 5, 0, 9, 8, 3, 4, 2, 6),
        intArrayOf(6, 1, 2, 3, 0, 4, 5, 9, 7, 8), intArrayOf(3, 6, 7, 4, 2, 0, 9, 5, 8, 1),
        intArrayOf(5, 8, 6, 9, 7, 2, 0, 1, 3, 4), intArrayOf(8, 9, 4, 5, 3, 6, 2, 0, 1, 7),
        intArrayOf(9, 4, 3, 8, 6, 1, 7, 2, 0, 5), intArrayOf(2, 5, 8, 1, 4, 3, 6, 7, 9, 0),
    )
    const val LENGTH = 12

    fun checkDigit(digits: List<Int>): Int = digits.fold(0) { interim, d -> TABLE[interim][d] }

    sealed interface Check {
        data class Ok(val code: String) : Check
        /** "A code has 12 digits." */
        data object Length : Check
        /** "That code has a typo. Check it against your Mac." */
        data object Typo : Check
    }

    /** [input] as a code: spaces, hyphens and no-break spaces removed, exactly 12 ASCII digits, the check digit valid. */
    fun check(input: String): Check {
        val kept = input.filter { it != ' ' && it != '-' && it != ' ' }
        if (kept.length != LENGTH || !kept.all { it in '0'..'9' }) return Check.Length
        if (checkDigit(kept.map { it - '0' }) != 0) return Check.Typo
        return Check.Ok(kept)
    }

    /** "4829 1355 7208". */
    fun grouped(code: String): String = code.chunked(4).joinToString(" ")
}
