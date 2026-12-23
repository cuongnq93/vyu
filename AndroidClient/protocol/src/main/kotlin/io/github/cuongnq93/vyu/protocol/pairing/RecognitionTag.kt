package io.github.cuongnq93.vyu.protocol.pairing

import java.security.MessageDigest

/** The Bonjour TXT record's `r`: base64url of nonce(6) ‖ HMAC-SHA256(recognitionKey, "sill-tag-v1" ‖ nonce)[0..<6]. A hint, never authentication. */
object RecognitionTag {
    const val TXT_KEY = "r"
    /** A protocol constant kept from Sill byte for byte: renaming it would break every Mac's tag (NOTICE). */
    private val LABEL = "sill-tag-v1".toByteArray(Charsets.UTF_8)

    fun make(recognitionKey: ByteArray, nonce: ByteArray): String {
        require(nonce.size == 6) { "a tag's nonce is 6 bytes" }
        return Base64Url.encode(nonce + mac(recognitionKey, nonce))
    }

    /** Whether [tag] was made with [recognitionKey]; constant time in the 6 compared bytes. */
    fun matches(tag: String, recognitionKey: ByteArray): Boolean {
        val bytes = Base64Url.decode(tag) ?: return false
        if (bytes.size != 12) return false
        return MessageDigest.isEqual(mac(recognitionKey, bytes.copyOfRange(0, 6)), bytes.copyOfRange(6, 12))
    }

    private fun mac(key: ByteArray, nonce: ByteArray): ByteArray = Crypto.hmacSha256(key, LABEL + nonce).copyOfRange(0, 6)
}
