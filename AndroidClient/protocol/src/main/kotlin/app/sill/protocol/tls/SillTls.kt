package app.sill.protocol.tls

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket

/** The pin refused the key that answered: another machine, or the Mac set up again. Nothing was sent. */
class PinMismatchException(val seen: ByteArray, cause: Throwable?) : IOException("the Mac's key is not the pinned one", cause)

/**
 * Every connection this device opens to a Mac (RemoteTLS.swift and iOSClient's DeviceTLS): TLS 1.3
 * only, one ALPN (`sill/1` for a session, `sill-pair/1` for pairing), SNI "sill", this device's
 * certificate, the Mac's key pinned. A fresh SSLContext per connection, so there is never a
 * session to resume (a removed device must never come back on an old ticket).
 */
object SillTls {
    const val SESSION_ALPN = "sill/1"
    const val PAIRING_ALPN = "sill-pair/1"
    const val SERVER_NAME = "sill"
    const val CONNECT_TIMEOUT_MS = 10_000

    /** A connection whose handshake is done. */
    class TlsConnection(val socket: SSLSocket, val peerFingerprint: ByteArray, val alpn: String?) : Closeable {
        val input: InputStream get() = socket.inputStream
        val output: OutputStream get() = socket.outputStream

        override fun close() {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    /**
     * Connects and shakes hands. Throws [PinMismatchException] when [pin] refused the key that
     * answered, another IOException for anything else. With TLS 1.3 the Mac judges this device's
     * key after the handshake is done here: its refusal comes at the first read
     * ([peerRefusedOurKey]). A Mac refusing this device's key may also surface as a SocketException
     * (broken pipe or reset) during the handshake when it closes promptly; that is not classified as
     * a refusal here (callers treat it as a lost connection; the session layer tries an unpaired key
     * against a real Sill host later).
     */
    fun connect(
        host: String,
        port: Int,
        alpn: String,
        credentials: DeviceCredentials,
        pin: ByteArray?,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        alsoAccept: List<ByteArray> = emptyList(),
    ): TlsConnection {
        val trust = PinnedTrustManager(pin, alsoAccept)
        val context = SSLContext.getInstance("TLSv1.3")
        context.init(arrayOf(SingleKeyManager(credentials)), arrayOf(trust), SecureRandom())
        val raw = Socket()
        try {
            raw.tcpNoDelay = true
            raw.keepAlive = true
            raw.connect(InetSocketAddress(host, port), connectTimeoutMs)
            val ssl = context.socketFactory.createSocket(raw, SERVER_NAME, port, true) as SSLSocket
            ssl.enabledProtocols = arrayOf("TLSv1.3")
            ssl.sslParameters = ssl.sslParameters.apply {
                applicationProtocols = arrayOf(alpn)
                serverNames = listOf(SNIHostName(SERVER_NAME))
            }
            ssl.soTimeout = connectTimeoutMs
            try {
                ssl.startHandshake()
            } catch (e: SSLException) {
                ssl.close()
                trust.refused?.let { throw PinMismatchException(it, e) }
                throw e
            }
            ssl.soTimeout = 0
            val seen = trust.seen ?: run {
                ssl.close()
                throw SSLHandshakeException("the Mac showed no key")
            }
            return TlsConnection(ssl, seen, ssl.applicationProtocol?.takeIf { it.isNotEmpty() })
        } catch (e: IOException) {
            try {
                raw.close()
            } catch (_: IOException) {
            }
            throw e
        }
    }

    /** Whether [error] is the Mac refusing this device's key (a TLS alert: bad, unknown or required certificate). */
    fun peerRefusedOurKey(error: Throwable): Boolean {
        var e: Throwable? = error
        while (e != null) {
            val message = e.message?.lowercase() ?: ""
            if ("bad_certificate" in message || "certificate_unknown" in message || "certificate_required" in message) return true
            e = e.cause
        }
        return false
    }
}
