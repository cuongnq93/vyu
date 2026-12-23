package io.github.cuongnq93.vyu.protocol.pairing

import io.github.cuongnq93.vyu.protocol.model.PairRequest
import java.security.MessageDigest
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The keys and proofs of one pairing exchange (Pairing.swift's PairingProof). Each side takes the
 * other's fingerprint from the TLS session, never from a message, so a relay in the middle makes
 * the proof bind the wrong key and the Mac refuses it.
 */
object PairingProof {
    const val ROUNDS = 600_000
    /** A protocol constant kept from Sill byte for byte: renaming it would break pairing with every build, Sill's own included (NOTICE). */
    const val LABEL_V1 = "sill-pair-v1"

    /** K = PBKDF2-HMAC-SHA256(the 12 ASCII digits, "sill-pair-v1" ‖ fp_mac, 600,000 rounds, 32 bytes). */
    fun codeKey(code: String, macFingerprint: ByteArray): ByteArray? {
        if (code.length != PairingCode.LENGTH || !code.all { it in '0'..'9' }) return null
        val spec = PBEKeySpec(code.toCharArray(), LABEL_V1.toByteArray(Charsets.UTF_8) + macFingerprint, ROUNDS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** The QR path's key: the link's 16-byte secret. */
    fun qrKey(secret: ByteArray): ByteArray = secret.copyOf()

    /** proof_D, which the device sends in kind 19. */
    fun deviceProof(key: ByteArray, deviceFingerprint: ByteArray, macFingerprint: ByteArray, generation: String = LABEL_V1): ByteArray =
        Crypto.hmacSha256(key, message("device", deviceFingerprint, macFingerprint, generation))

    /** proof_M, which the Mac sends in kind 20. */
    fun macProof(key: ByteArray, macFingerprint: ByteArray, deviceFingerprint: ByteArray, generation: String = LABEL_V1): ByteArray =
        Crypto.hmacSha256(key, message("mac", macFingerprint, deviceFingerprint, generation))

    /** The device's check of proof_M, in constant time. */
    fun isValidMacProof(proof: ByteArray, key: ByteArray, macFingerprint: ByteArray, deviceFingerprint: ByteArray, generation: String = LABEL_V1): Boolean =
        MessageDigest.isEqual(macProof(key, macFingerprint, deviceFingerprint, generation), proof)

    /**
     * The label a method's proofs are made under (Pairing.swift's PairingProof.generation(forMethod:)):
     * the second generation's for `password` and `oneTime`, the first's for every other method, whose
     * proofs stay byte for byte what they were. A proof of one generation never passes as the other's.
     */
    fun generationFor(method: String): String =
        if (PairRequest.versionFor(method) == PairRequest.PASSWORD_VERSION) PasswordPairing.GENERATION else LABEL_V1

    private fun message(role: String, first: ByteArray, second: ByteArray, generation: String): ByteArray =
        "$generation $role".toByteArray(Charsets.UTF_8) + byteArrayOf(0) + first + second
}
