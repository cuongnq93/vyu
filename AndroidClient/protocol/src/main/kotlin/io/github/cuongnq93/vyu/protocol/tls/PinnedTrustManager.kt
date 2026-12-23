package io.github.cuongnq93.vyu.protocol.tls

import io.github.cuongnq93.vyu.protocol.pairing.Spki
import java.net.Socket
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedTrustManager

/**
 * The pin is the whole of trust (RemoteTLS.swift): no chain, name or date is evaluated. The Mac's
 * leaf must be a P-256 key whose SPKI fingerprint is [pin] (or one of [alsoAccept]); with no pin,
 * any P-256 key, which [seen] then reports. Extended, so JSSE adds no checks of its own.
 */
class PinnedTrustManager(private val pin: ByteArray?, private val alsoAccept: List<ByteArray> = emptyList()) : X509ExtendedTrustManager() {
    /** The fingerprint of the key the Mac showed. */
    @Volatile var seen: ByteArray? = null
        private set

    /** Set when [pin] refused the key that answered: its fingerprint. */
    @Volatile var refused: ByteArray? = null
        private set

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = check(chain)

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("a device trusts no clients")
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = throw CertificateException("a device trusts no clients")
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = throw CertificateException("a device trusts no clients")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    private fun check(chain: Array<out X509Certificate>?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("the Mac showed no certificate")
        val fp = Spki.fingerprint(leaf.publicKey) ?: throw CertificateException("the Mac's key is not P-256")
        seen = fp
        if (pin == null || fp.contentEquals(pin) || alsoAccept.any { it.contentEquals(fp) }) return
        refused = fp
        throw CertificateException("the Mac's key is not the one this device paired with")
    }
}
