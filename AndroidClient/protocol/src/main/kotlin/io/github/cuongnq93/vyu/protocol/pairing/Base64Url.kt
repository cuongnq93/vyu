package io.github.cuongnq93.vyu.protocol.pairing

import java.util.Base64

/** base64url without padding (RFC 4648 §5): every byte string of the link, kind 19 and kind 20. */
object Base64Url {
    fun encode(d: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(d)

    /** Null for anything but canonical unpadded base64url, as RemoteIdentity.swift's Base64URL. */
    fun decode(text: String): ByteArray? {
        val alphabet = text.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }
        if (!alphabet || text.length % 4 == 1) return null
        val d = try {
            Base64.getUrlDecoder().decode(text)
        } catch (e: IllegalArgumentException) {
            return null
        }
        return if (encode(d) == text) d else null
    }
}
