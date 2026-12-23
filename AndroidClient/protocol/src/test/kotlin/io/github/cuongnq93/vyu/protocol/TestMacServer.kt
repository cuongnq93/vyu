package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Spki
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.tls.SingleKeyManager
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
import java.io.Closeable
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedTrustManager
import kotlin.concurrent.thread

/**
 * A stand-in Mac for the TLS and pairing tests: TLS 1.3 on 127.0.0.1, both ALPNs, a client
 * certificate required, any P-256 client key taken unless [refuseClients].
 */
class TestMacServer(
    val credentials: SoftwareCredentials = SoftwareCredentials.generate(),
    private val refuseClients: Boolean = false,
    private val alpns: Array<String> = arrayOf(VyuTls.SESSION_ALPN, VyuTls.PAIRING_ALPN),
) : Closeable {
    @Volatile var lastClientFingerprint: ByteArray? = null
        private set

    /** Every handshake's SSLSession, in order. */
    val sessions = java.util.concurrent.CopyOnWriteArrayList<javax.net.ssl.SSLSession>()

    @Volatile var failure: Throwable? = null
        private set

    private val server: SSLServerSocket
    val port: Int get() = server.localPort

    init {
        val clientTrust = object : X509ExtendedTrustManager() {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = check(chain)
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = check(chain)
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = check(chain)
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("a Mac trusts no servers")
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) = throw CertificateException("a Mac trusts no servers")
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) = throw CertificateException("a Mac trusts no servers")
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

            private fun check(chain: Array<out X509Certificate>?) {
                val fp = chain?.firstOrNull()?.publicKey?.let(Spki::fingerprint) ?: throw CertificateException("no P-256 client key")
                lastClientFingerprint = fp
                if (refuseClients) {
                    // Like a real Mac's alert, which follows the client's Finished: refusing at once closes
                    // the socket under the client's last handshake write (a broken pipe, no alert to read).
                    Thread.sleep(300)
                    throw CertificateException("this device is not paired")
                }
            }
        }
        val context = SSLContext.getInstance("TLSv1.3")
        context.init(arrayOf(SingleKeyManager(credentials)), arrayOf(clientTrust), SecureRandom())
        server = context.serverSocketFactory.createServerSocket(0, 8, InetAddress.getLoopbackAddress()) as SSLServerSocket
        server.enabledProtocols = arrayOf("TLSv1.3")
        server.sslParameters = server.sslParameters.apply {
            applicationProtocols = alpns
            needClientAuth = true
        }
    }

    /** Accepts one connection on a background thread and runs [handler] once its handshake is done. */
    fun acceptOnce(handler: (SSLSocket) -> Unit): Thread = thread(isDaemon = true, name = "test-mac") {
        try {
            (server.accept() as SSLSocket).use { s ->
                // No ALPN offered: complete the handshake with no protocol chosen, for the client to judge.
                if (alpns.isEmpty()) s.handshakeApplicationProtocolSelector = java.util.function.BiFunction { _, _ -> "" }
                s.startHandshake()
                sessions.add(s.session)
                handler(s)
            }
        } catch (e: Throwable) {
            failure = e
        }
    }

    override fun close() = server.close()
}
