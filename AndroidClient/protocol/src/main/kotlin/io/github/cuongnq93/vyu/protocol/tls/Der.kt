package io.github.cuongnq93.vyu.protocol.tls

import java.io.ByteArrayOutputStream

/** Just enough DER for one certificate (RemoteIdentity.swift's DER). */
internal object Der {
    val ECDSA_WITH_SHA256 = byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x04, 0x03, 0x02)
    val COMMON_NAME = byteArrayOf(0x55, 0x04, 0x03)

    fun length(n: Int): ByteArray {
        if (n < 0x80) return byteArrayOf(n.toByte())
        val bytes = ArrayList<Byte>()
        var v = n
        while (v > 0) {
            bytes.add(0, (v and 0xFF).toByte())
            v = v ushr 8
        }
        return byteArrayOf((0x80 or bytes.size).toByte()) + bytes.toByteArray()
    }

    fun tlv(tag: Int, content: ByteArray): ByteArray = byteArrayOf(tag.toByte()) + length(content.size) + content
    fun sequence(vararg parts: ByteArray): ByteArray = tlv(0x30, concat(parts))
    fun set(vararg parts: ByteArray): ByteArray = tlv(0x31, concat(parts))
    fun oid(bytes: ByteArray): ByteArray = tlv(0x06, bytes)
    fun bitString(bytes: ByteArray): ByteArray = tlv(0x03, byteArrayOf(0) + bytes)

    /** A non-negative INTEGER from big-endian bytes: minimal, with a 0x00 in front when the top bit is set. */
    fun integer(raw: ByteArray): ByteArray {
        var b = if (raw.isEmpty()) byteArrayOf(0) else raw
        while (b.size > 1 && b[0] == 0.toByte() && (b[1].toInt() and 0x80) == 0) b = b.copyOfRange(1, b.size)
        if ((b[0].toInt() and 0x80) != 0) b = byteArrayOf(0) + b
        return tlv(0x02, b)
    }

    private fun concat(parts: Array<out ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p, 0, p.size)
        return out.toByteArray()
    }
}
