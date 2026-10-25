package app.sill.android.identity

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.sill.protocol.Hex
import app.sill.protocol.pairing.Spki
import app.sill.protocol.tls.DeviceCredentials
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.security.auth.x500.X500Principal

/**
 * This device's P-256 key, made once in AndroidKeyStore and never exportable. The keystore makes the
 * self-signed certificate itself: a random CN that names nothing, valid 2026–9999. The Mac pins the
 * key alone (docs/superpowers/specs/2026-10-25-android-client-design.md §5).
 */
class KeystoreCredentials private constructor(
    override val certificate: X509Certificate,
    override val privateKey: PrivateKey,
    override val fingerprint: ByteArray,
) : DeviceCredentials {
    companion object {
        const val ALIAS = "sill-device"
        private const val NOT_BEFORE_MS = 1_767_225_600_000L // 2026-01-01T00:00:00Z
        private const val NOT_AFTER_MS = 253_402_300_799_000L // 9999-12-31T23:59:59Z

        @Synchronized
        fun getOrCreate(): KeystoreCredentials {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!store.containsAlias(ALIAS)) {
                val random = SecureRandom()
                val cn = ByteArray(8).also(random::nextBytes)
                val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                generator.initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        // DIGEST_NONE must stay: Conscrypt may sign TLS 1.3's CertificateVerify as
                        // NONEwithECDSA over a digest it computed itself.
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_NONE)
                        .setCertificateSubject(X500Principal("CN=${Hex.encode(cn)}"))
                        .setCertificateSerialNumber(BigInteger(64, random).add(BigInteger.ONE))
                        .setCertificateNotBefore(Date(NOT_BEFORE_MS))
                        .setCertificateNotAfter(Date(NOT_AFTER_MS))
                        .build(),
                )
                generator.generateKeyPair()
            }
            val entry = store.getEntry(ALIAS, null) as KeyStore.PrivateKeyEntry
            val certificate = entry.certificate as X509Certificate
            val fingerprint = Spki.fingerprint(certificate.publicKey) ?: error("the keystore key is not P-256")
            return KeystoreCredentials(certificate, entry.privateKey, fingerprint)
        }
    }
}
