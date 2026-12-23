package io.github.cuongnq93.vyu.android.identity

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.Hex
import io.github.cuongnq93.vyu.protocol.pairing.Spki
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.ProviderException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.security.auth.x500.X500Principal

/**
 * This device's P-256 key, made once in AndroidKeyStore and never exportable. The keystore makes the
 * self-signed certificate itself: a random CN that names nothing, valid 2026–9999. The Mac pins the
 * key alone (spec §5). No StrongBox and no user authentication: the key signs every TLS handshake.
 */
class KeystoreCredentials private constructor(
    override val certificate: X509Certificate,
    override val privateKey: PrivateKey,
    override val fingerprint: ByteArray,
) : DeviceCredentials {
    /** The key, and whether it was made just now (then no saved Mac knows it). */
    class Loaded(val credentials: KeystoreCredentials, val created: Boolean)

    companion object {
        const val ALIAS = "vyu-device"
        private const val NOT_BEFORE_MS = 1_767_225_600_000L // 2026-01-01T00:00:00Z
        private const val NOT_AFTER_MS = 253_402_300_799_000L // 9999-12-31T23:59:59Z

        /** A keystore error on reading the key is tried again this many times, after 100, then 200 ms. */
        private const val READ_RETRIES = 2
        private const val READ_RETRY_MS = 100L

        /**
         * The device key, made now if there is none or if its entry no longer reads (made again: every
         * Mac pairs again). Serialized, so two first calls make one key.
         */
        @Synchronized
        fun load(): Loaded {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(ALIAS)) {
                readSaved(store)?.let { return Loaded(it, created = false) }
                store.deleteEntry(ALIAS)
            }
            generate()
            return Loaded(read(store) ?: error("the keystore did not keep the key it made"), created = true)
        }

        /**
         * The saved key. A keystore error can pass, and making a new key costs every pairing, so the
         * read is tried again after a short wait before it counts as lost; an entry that is no key of
         * this kind is lost at once. Says once why a new key is made (the error's kind, nothing of the key).
         */
        private fun readSaved(store: KeyStore): KeystoreCredentials? {
            var error: Exception? = null
            for (attempt in 0..READ_RETRIES) {
                if (attempt > 0) Thread.sleep(READ_RETRY_MS * attempt)
                try {
                    read(store)?.let { return it }
                    error = null
                    break
                } catch (e: GeneralSecurityException) {
                    error = e
                } catch (e: ProviderException) {
                    error = e
                }
            }
            Log.w(TAG, "identity: the device key does not read (${error?.javaClass?.simpleName ?: "not a key entry"}); making a new one")
            return null
        }

        /** The key; null when the entry is no key of this kind. Throws the keystore's errors. */
        private fun read(store: KeyStore): KeystoreCredentials? {
            val entry = store.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry
            val certificate = entry?.certificate as? X509Certificate
            val fingerprint = certificate?.publicKey?.let { Spki.fingerprint(it) }
            return if (entry == null || certificate == null || fingerprint == null) null else KeystoreCredentials(certificate, entry.privateKey, fingerprint)
        }

        private fun generate() {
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
    }
}
