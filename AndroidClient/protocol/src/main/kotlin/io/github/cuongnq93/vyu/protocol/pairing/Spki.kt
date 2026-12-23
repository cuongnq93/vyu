package io.github.cuongnq93.vyu.protocol.pairing

import io.github.cuongnq93.vyu.protocol.Hex
import java.math.BigInteger
import java.security.PublicKey
import java.security.interfaces.ECPublicKey

/** A P-256 key's SubjectPublicKeyInfo and its SHA-256, the fingerprint every pin compares. */
object Spki {
    /** Everything before the 65-byte point: SEQUENCE { SEQUENCE { ecPublicKey, prime256v1 }, BIT STRING 0x00 ‖ … }. */
    private val PREFIX = Hex.decode("3059301306072a8648ce3d020106082a8648ce3d030107034200")
    private val P256_ORDER = BigInteger("ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551", 16)

    fun der(point: ByteArray): ByteArray {
        require(point.size == 65 && point[0] == 4.toByte()) { "an uncompressed P-256 point is 65 bytes" }
        return PREFIX + point
    }

    fun fingerprint(point: ByteArray): ByteArray = Crypto.sha256(der(point))

    /** The 65-byte uncompressed point of a P-256 key; null for any other key. */
    fun point(key: PublicKey): ByteArray? {
        val ec = key as? ECPublicKey ?: return null
        if (ec.params.curve.field.fieldSize != 256 || ec.params.order != P256_ORDER) return null
        return byteArrayOf(4) + fixed32(ec.w.affineX) + fixed32(ec.w.affineY)
    }

    fun fingerprint(key: PublicKey): ByteArray? = point(key)?.let(::fingerprint)

    private fun fixed32(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size == 33 && raw[0] == 0.toByte() -> raw.copyOfRange(1, 33)
            raw.size < 32 -> ByteArray(32 - raw.size) + raw
            else -> throw IllegalArgumentException("a P-256 coordinate is at most 32 bytes")
        }
    }
}
