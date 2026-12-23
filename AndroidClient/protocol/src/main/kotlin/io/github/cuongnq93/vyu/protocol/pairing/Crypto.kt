package io.github.cuongnq93.vyu.protocol.pairing

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal object Crypto {
    fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(message)
    }

    fun sha256(d: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(d)

    /**
     * PBKDF2-HMAC-SHA256 over bytes (RFC 8018), [length] <= 32: the password keys' (password spec 4.3),
     * which hash the UTF-8 of what was typed. javax.crypto's PBKDF2WithHmacSHA256 takes a char[] and
     * does not encode it as UTF-8 beyond ASCII. The HMAC key (the password) is copied into SecretKeySpec
     * and so into the Mac object, which nothing outside can wipe: both live only inside this call.
     */
    fun pbkdf2HmacSha256(password: ByteArray, salt: ByteArray, rounds: Int, length: Int = 32): ByteArray {
        require(password.isNotEmpty() && rounds > 0 && length in 1..32)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val u = ByteArray(32)
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        mac.doFinal(u, 0)
        val t = u.copyOf()
        repeat(rounds - 1) {
            mac.update(u)
            mac.doFinal(u, 0)
            for (i in 0 until 32) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
        }
        u.fill(0)
        val out = t.copyOf(length)
        t.fill(0)
        return out
    }
}
