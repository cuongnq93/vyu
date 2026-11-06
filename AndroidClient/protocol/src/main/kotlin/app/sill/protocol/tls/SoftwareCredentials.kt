package app.sill.protocol.tls

import app.sill.protocol.pairing.Spki
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/** A P-256 key in memory or in a folder: the JVM client and the tests. The Android app keeps its key in AndroidKeyStore. */
class SoftwareCredentials private constructor(
    override val privateKey: PrivateKey,
    override val certificate: X509Certificate,
    override val fingerprint: ByteArray,
) : DeviceCredentials {
    companion object {
        fun generate(): SoftwareCredentials {
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            return from(pair.private, pair.public)
        }

        fun from(privateKey: PrivateKey, publicKey: PublicKey): SoftwareCredentials {
            val point = Spki.point(publicKey) ?: throw IllegalArgumentException("not a P-256 key")
            return SoftwareCredentials(privateKey, SelfSignedCertificate.make(privateKey, point), Spki.fingerprint(point))
        }

        /** The key kept in [dir] (device-key.pk8 and device-key.spki, owner-only), made on first use. */
        fun loadOrCreate(dir: File): SoftwareCredentials {
            dir.mkdirs()
            val privateFile = File(dir, "device-key.pk8")
            val publicFile = File(dir, "device-key.spki")
            if (privateFile.exists() && publicFile.exists()) {
                val factory = KeyFactory.getInstance("EC")
                return from(
                    factory.generatePrivate(PKCS8EncodedKeySpec(privateFile.readBytes())),
                    factory.generatePublic(X509EncodedKeySpec(publicFile.readBytes())),
                )
            }
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            for ((file, bytes) in listOf(privateFile to pair.private.encoded, publicFile to pair.public.encoded)) {
                file.writeBytes(bytes)
                file.setReadable(false, false)
                file.setReadable(true, true)
                file.setWritable(false, false)
                file.setWritable(true, true)
            }
            return from(pair.private, pair.public)
        }
    }
}
