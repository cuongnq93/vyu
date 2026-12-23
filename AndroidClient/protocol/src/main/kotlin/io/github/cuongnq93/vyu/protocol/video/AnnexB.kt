package io.github.cuongnq93.vyu.protocol.video

import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import java.io.ByteArrayOutputStream

/** Length-prefixed NAL units, as VideoToolbox writes them (kinds 0 and 1), to Annex B start codes, as MediaCodec reads them. */
object AnnexB {
    private val START = byteArrayOf(0, 0, 0, 1)

    class Converted(val bytes: ByteArray, val length: Int)

    /** csd-0: each parameter set after a start code, in their order (VPS, SPS, PPS). */
    fun csd(sets: ParameterSets): ByteArray {
        val out = ByteArrayOutputStream()
        for (s in sets.sets) {
            out.write(START)
            out.write(s)
        }
        return out.toByteArray()
    }

    /**
     * The access unit in [data]'s first [length] bytes with start codes: a 4-byte length becomes
     * 00 00 00 01 in place; a shorter one needs a longer copy. Null when a length runs past the end.
     */
    fun convert(data: ByteArray, length: Int, nalLength: Int): Converted? {
        require(nalLength in 1..4) { "a NAL length prefix is 1 to 4 bytes" }
        if (nalLength == 4) {
            var o = 0
            while (o < length) {
                if (o + 4 > length) return null
                val n = ((data[o].toInt() and 0xFF) shl 24) or ((data[o + 1].toInt() and 0xFF) shl 16) or
                    ((data[o + 2].toInt() and 0xFF) shl 8) or (data[o + 3].toInt() and 0xFF)
                if (n < 0 || n > length - o - 4) return null
                data[o] = 0
                data[o + 1] = 0
                data[o + 2] = 0
                data[o + 3] = 1
                o += 4 + n
            }
            return Converted(data, length)
        }
        val out = ByteArrayOutputStream(length + 16)
        var o = 0
        while (o < length) {
            if (o + nalLength > length) return null
            var n = 0
            repeat(nalLength) { n = (n shl 8) or (data[o + it].toInt() and 0xFF) }
            o += nalLength
            if (n > length - o) return null
            out.write(START)
            out.write(data, o, n)
            o += n
        }
        val bytes = out.toByteArray()
        return Converted(bytes, bytes.size)
    }
}
