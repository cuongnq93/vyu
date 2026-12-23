package io.github.cuongnq93.vyu.protocol

import java.io.ByteArrayInputStream
import java.security.KeyPair
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** TEST ONLY: hand-built self-signed certificates for key types a Vyu device never makes. */
object TestCerts {
    private fun len(n: Int): ByteArray = when {
        n < 128 -> byteArrayOf(n.toByte())
        n < 256 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }

    private fun tlv(tag: Int, vararg parts: ByteArray): ByteArray {
        val body = parts.fold(ByteArray(0)) { a, b -> a + b }
        return byteArrayOf(tag.toByte()) + len(body.size) + body
    }

    private fun algorithm(oid: ByteArray, nullParams: Boolean) =
        tlv(0x30, tlv(0x06, oid), if (nullParams) byteArrayOf(0x05, 0x00) else ByteArray(0))

    private fun name() = tlv(0x30, tlv(0x31, tlv(0x30, tlv(0x06, byteArrayOf(0x55, 0x04, 0x03)), tlv(0x0c, "test".toByteArray()))))

    private fun time(s: String) = tlv(0x18, s.toByteArray())

    fun selfSigned(pair: KeyPair, sigAlg: String, sigOid: ByteArray, nullParams: Boolean): X509Certificate {
        val sigAlgId = algorithm(sigOid, nullParams)
        val tbs = tlv(
            0x30,
            tlv(0xa0, tlv(0x02, byteArrayOf(2))),
            tlv(0x02, byteArrayOf(1)),
            sigAlgId,
            name(),
            tlv(0x30, time("20260101000000Z"), time("20990101000000Z")),
            name(),
            pair.public.encoded,
        )
        val signature = Signature.getInstance(sigAlg).run {
            initSign(pair.private)
            update(tbs)
            sign()
        }
        val der = tlv(0x30, tbs, sigAlgId, tlv(0x03, byteArrayOf(0), signature))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }
}
