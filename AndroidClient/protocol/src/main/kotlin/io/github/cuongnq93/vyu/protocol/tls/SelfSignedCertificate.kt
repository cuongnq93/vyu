package io.github.cuongnq93.vyu.protocol.tls

import io.github.cuongnq93.vyu.protocol.Hex
import io.github.cuongnq93.vyu.protocol.pairing.Spki
import java.io.ByteArrayInputStream
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * A minimal X.509 v3 certificate, as RemoteIdentity.swift's SelfSignedCertificate makes it: no
 * extensions, a random 16-byte serial, a CN of 16 random hex characters that names nothing, valid
 * from 2026-01-01 to 9999-12-31, ECDSA with SHA-256. Rebuilt from the key whenever needed.
 */
object SelfSignedCertificate {
    fun make(privateKey: PrivateKey, publicPoint: ByteArray, random: SecureRandom = SecureRandom()): X509Certificate {
        val cn = ByteArray(8).also(random::nextBytes)
        val serial = ByteArray(16).also(random::nextBytes)
        serial[0] = ((serial[0].toInt() and 0x7F) or 0x01).toByte()
        val name = Der.sequence(Der.set(Der.sequence(Der.oid(Der.COMMON_NAME), Der.tlv(0x0C, Hex.encode(cn).toByteArray(Charsets.US_ASCII)))))
        val algorithm = Der.sequence(Der.oid(Der.ECDSA_WITH_SHA256))
        val tbs = Der.sequence(
            Der.tlv(0xA0, Der.integer(byteArrayOf(2))),
            Der.integer(serial),
            algorithm,
            name,
            Der.sequence(Der.tlv(0x17, "260101000000Z".toByteArray(Charsets.US_ASCII)), Der.tlv(0x18, "99991231235959Z".toByteArray(Charsets.US_ASCII))),
            name,
            Spki.der(publicPoint),
        )
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(tbs)
            sign()
        }
        val der = Der.sequence(tbs, algorithm, Der.bitString(signature))
        return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
    }
}
