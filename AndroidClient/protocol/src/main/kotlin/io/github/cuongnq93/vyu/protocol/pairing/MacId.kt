package io.github.cuongnq93.vyu.protocol.pairing

/** The Mac ID: Crockford base32 of the fingerprint's first 10 bytes, 16 characters. It keys saved Macs. */
object MacId {
    const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun make(fingerprint: ByteArray): String {
        if (fingerprint.size < 10) return ""
        val out = StringBuilder(16)
        var buffer = 0
        var bits = 0
        for (i in 0 until 10) {
            buffer = (buffer shl 8) or (fingerprint[i].toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(ALPHABET[(buffer shr bits) and 31])
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        return out.toString()
    }

    fun isWellFormed(text: String): Boolean = text.length == 16 && text.all { it in ALPHABET }

    /** "5KD2Q7": the first characters of a Mac ID, for logs. */
    fun shortName(fingerprint: ByteArray): String = make(fingerprint).take(6)
}
