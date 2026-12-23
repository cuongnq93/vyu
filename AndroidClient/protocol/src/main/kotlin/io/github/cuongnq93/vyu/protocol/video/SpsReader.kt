package io.github.cuongnq93.vyu.protocol.video

import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import java.io.ByteArrayOutputStream

/** The picture size an HEVC SPS gives (H.265 §7.3.2.2): the coded size less the conformance window. */
object SpsReader {
    data class Size(val width: Int, val height: Int)

    const val SPS_TYPE = 33

    /** The type of a NAL unit from its 2-byte header; -1 for an empty one. */
    fun nalType(nal: ByteArray): Int = if (nal.isEmpty()) -1 else (nal[0].toInt() shr 1) and 0x3F

    /** The size from the SPS among [sets]; null when there is none or it does not parse. */
    fun size(sets: ParameterSets): Size? = sets.sets.firstOrNull { nalType(it) == SPS_TYPE }?.let { size(it) }

    /** [sps]: one SPS NAL unit with its 2-byte header and its emulation prevention bytes. */
    fun size(sps: ByteArray): Size? = try {
        val r = Bits(unescape(sps, 2))
        r.skip(4) // sps_video_parameter_set_id
        val maxSubLayersMinus1 = r.u(3)
        r.skip(1) // sps_temporal_id_nesting_flag
        profileTierLevel(r, maxSubLayersMinus1)
        r.ue() // sps_seq_parameter_set_id
        val chroma = r.ue()
        if (chroma == 3) r.skip(1) // separate_colour_plane_flag
        val width = r.ue()
        val height = r.ue()
        var left = 0
        var right = 0
        var top = 0
        var bottom = 0
        if (r.u(1) == 1) {
            left = r.ue()
            right = r.ue()
            top = r.ue()
            bottom = r.ue()
        }
        val subWidth = if (chroma == 1 || chroma == 2) 2 else 1
        val subHeight = if (chroma == 1) 2 else 1
        val w = width - subWidth * (left + right)
        val h = height - subHeight * (top + bottom)
        if (w > 0 && h > 0) Size(w, h) else null
    } catch (e: IllegalStateException) {
        null
    }

    private fun profileTierLevel(r: Bits, maxSubLayersMinus1: Int) {
        r.skip(96) // the general profile (2 + 1 + 5 + 32 + 4 + 43 + 1 bits) and general_level_idc (8)
        val profilePresent = BooleanArray(maxSubLayersMinus1)
        val levelPresent = BooleanArray(maxSubLayersMinus1)
        for (i in 0 until maxSubLayersMinus1) {
            profilePresent[i] = r.u(1) == 1
            levelPresent[i] = r.u(1) == 1
        }
        if (maxSubLayersMinus1 > 0) r.skip(2 * (8 - maxSubLayersMinus1))
        for (i in 0 until maxSubLayersMinus1) {
            if (profilePresent[i]) r.skip(88)
            if (levelPresent[i]) r.skip(8)
        }
    }

    /** The NAL unit from [from] on, without its emulation prevention bytes (00 00 03 → 00 00). */
    internal fun unescape(nal: ByteArray, from: Int): ByteArray {
        val out = ByteArrayOutputStream(nal.size)
        var zeros = 0
        for (i in from until nal.size) {
            val b = nal[i].toInt() and 0xFF
            if (zeros >= 2 && b == 3) {
                zeros = 0
                continue
            }
            out.write(b)
            zeros = if (b == 0) zeros + 1 else 0
        }
        return out.toByteArray()
    }

    /** A bit reader; reading past the end is an IllegalStateException. */
    private class Bits(private val d: ByteArray) {
        private var p = 0

        fun u(n: Int): Int {
            var v = 0
            repeat(n) { v = (v shl 1) or bit() }
            return v
        }

        fun skip(n: Int) {
            p += n
            check(p <= d.size * 8) { "past the end" }
        }

        /** An unsigned exp-Golomb code. */
        fun ue(): Int {
            var zeros = 0
            while (bit() == 0) {
                zeros++
                check(zeros <= 30) { "an exp-Golomb code too long" }
            }
            return (1 shl zeros) - 1 + u(zeros)
        }

        private fun bit(): Int {
            check(p < d.size * 8) { "past the end" }
            val v = (d[p ushr 3].toInt() shr (7 - (p and 7))) and 1
            p++
            return v
        }
    }
}
