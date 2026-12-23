package io.github.cuongnq93.vyu.protocol.pairing

/** The code as it is typed, one digit at a time (the pairing card and the number pad): digits only, at most [LENGTH]. */
object PairingEntry {
    const val LENGTH = PairingCode.LENGTH
    private const val TEMPLATE = "0000 0000 0000"

    fun sanitize(input: String): String = input.filter { it in '0'..'9' }.take(LENGTH)

    fun append(code: String, c: Char): String = if (c in '0'..'9' && code.length < LENGTH) code + c else code

    fun delete(code: String): String = code.dropLast(1)

    fun remaining(code: String): Int = (LENGTH - code.length).coerceAtLeast(0)

    fun complete(code: String): Boolean = code.length == LENGTH

    /** The length of [digits] typed digits once grouped by fours with spaces. */
    fun groupedLength(digits: Int): Int = if (digits <= 0) 0 else digits + (digits - 1) / 4

    /** What of "0000 0000 0000" is not typed yet, from where the grouped typed digits end. */
    fun rest(code: String): String = TEMPLATE.drop(groupedLength(code.length))
}
