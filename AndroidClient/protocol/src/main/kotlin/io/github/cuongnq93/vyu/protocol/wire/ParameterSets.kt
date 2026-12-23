package io.github.cuongnq93.vyu.protocol.wire

import java.io.ByteArrayOutputStream

/** HEVC VPS/SPS/PPS as VideoToolbox delivers them (kind 0): nalLen(1) count(1), then per set length(2, BE) bytes. */
class ParameterSets(val nalUnitHeaderLength: Int, val sets: List<ByteArray>) {
    fun encoded(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(nalUnitHeaderLength)
        out.write(sets.size)
        for (s in sets) {
            out.write(s.size ushr 8)
            out.write(s.size and 0xFF)
            out.write(s, 0, s.size)
        }
        return out.toByteArray()
    }

    override fun equals(other: Any?): Boolean =
        other is ParameterSets && other.nalUnitHeaderLength == nalUnitHeaderLength && other.sets.size == sets.size &&
            sets.indices.all { other.sets[it].contentEquals(sets[it]) }

    override fun hashCode(): Int = sets.fold(nalUnitHeaderLength) { h, s -> h * 31 + s.contentHashCode() }

    companion object {
        fun decode(d: ByteArray): ParameterSets? {
            if (d.size < 2) return null
            val nal = d[0].toInt() and 0xFF
            val count = d[1].toInt() and 0xFF
            var offset = 2
            val sets = ArrayList<ByteArray>(count)
            repeat(count) {
                if (d.size < offset + 2) return null
                val length = ((d[offset].toInt() and 0xFF) shl 8) or (d[offset + 1].toInt() and 0xFF)
                offset += 2
                if (d.size < offset + length) return null
                sets.add(d.copyOfRange(offset, offset + length))
                offset += length
            }
            return ParameterSets(nal, sets)
        }
    }
}
