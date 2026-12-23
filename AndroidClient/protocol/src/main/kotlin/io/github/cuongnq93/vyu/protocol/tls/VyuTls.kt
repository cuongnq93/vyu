package io.github.cuongnq93.vyu.protocol.tls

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
 * only, one ALPN (`sill/1` for a session, `sill-pair/1` for pairing), SNI "vyu", this device's
 * certificate, the Mac's key pinned. A fresh SSLContext per connection, so there is never a
 * session to resume (a removed device must never come back on an old ticket).
 */
object VyuTls {
    /** A protocol constant kept from Sill byte for byte: renaming it would break pairing with every build, Sill's own included (NOTICE). */
    const val SESSION_ALPN = "sill/1"
    const val PAIRING_ALPN = "sill-pair/1"
    const val SERVER_NAME = "vyu"
    const val CONNECT_TIMEOUT_MS = 10_000

    /** A connection whose handshake is done. */
    class TlsConnection(
        val socket: SSLSocket,
        val peerFingerprint: ByteArray,
        val alpn: String?,
        private val raw: Socket = socket,
    ) : Closeable {
        val input: InputStream get() = socket.inputStream
        val output: OutputStream get() = socket.outputStream

        /** Sends close_notify (which can block on a stuck peer), then closes. */
        override fun close() {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }

        /** Closes the raw socket without a word: never blocks, and a read blocked on it throws. */
        fun abort() {
            try {
                raw.close()
            } catch (_: IOException) {
            }
        }
    }

    /** The Mac negotiated another protocol than the one asked for. */
    class AlpnMismatchException(val asked: String, val got: String?) : IOException("asked for $asked, the Mac chose ${got ?: "none"}")

    /** One cancellable connect. */
    class Dial {
        private val lock = Any()
        private var raw: Socket? = null
        private var cancelled = false

        /** True once [cancel] was called. */
        val isCancelled: Boolean get() = synchronized(lock) { cancelled }

        /** Thread-safe: closes the socket in flight, so [connect] throws promptly; before [connect], it throws at once. */
        fun cancel() {
            synchronized(lock) {
                cancelled = true
                try {
                    raw?.close()
                } catch (_: IOException) {
                }
            }
        }

        fun connect(
            address: InetSocketAddress,
            alpn: String,
            credentials: DeviceCredentials,
            pin: ByteArray?,
            connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
            alsoAccept: List<ByteArray> = emptyList(),
        ): TlsConnection {
            val socket = Socket()
            synchronized(lock) {
                if (cancelled) {
                    socket.close()
                    throw IOException("cancelled")
                }
                raw = socket
            }
            try {
                val trust = PinnedTrustManager(pin, alsoAccept)
                val context = SSLContext.getInstance("TLSv1.3")
                context.init(arrayOf(SingleKeyManager(credentials)), arrayOf(trust), SecureRandom())
                socket.tcpNoDelay = true
                socket.keepAlive = true
                socket.connect(address, connectTimeoutMs)
                // SNI "vyu" is requested; the platform may omit it, and the Mac does not need it.
                val ssl = context.socketFactory.createSocket(socket, SERVER_NAME, address.port, true) as SSLSocket
                ssl.enabledProtocols = arrayOf("TLSv1.3")
                ssl.sslParameters = ssl.sslParameters.apply {
                    applicationProtocols = arrayOf(alpn)
                    serverNames = listOf(SNIHostName(SERVER_NAME))
                }
                ssl.soTimeout = connectTimeoutMs
                try {
                    ssl.startHandshake()
                } catch (e: SSLException) {
                    trust.refused?.let { throw PinMismatchException(it, e) }
                    throw e
                }
                ssl.soTimeout = 0
                val seen = trust.seen ?: throw SSLHandshakeException("the Mac showed no key")
                val got = ssl.applicationProtocol?.takeIf { it.isNotEmpty() }
                if (got != alpn) throw AlpnMismatchException(alpn, got)
                return TlsConnection(ssl, seen, got, socket)
            } catch (t: Throwable) {
                try {
                    socket.close()
                } catch (_: IOException) {
                }
                throw t
            }
        }
    }

    /**
     * Connects and shakes hands. Throws [PinMismatchException] when [pin] refused the key that
     * answered, [AlpnMismatchException] when the Mac chose another protocol, another IOException for
     * anything else. With TLS 1.3 the Mac judges this device's key after the handshake is done here:
     * its refusal comes at the first read ([peerRefusedOurKey]). A Mac refusing this device's key may
     * also surface as a SocketException (broken pipe or reset) during the handshake when it closes
     * promptly; that is not classified as a refusal here.
     */
    fun connect(
        host: String,
        port: Int,
        alpn: String,
        credentials: DeviceCredentials,
        pin: ByteArray?,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        alsoAccept: List<ByteArray> = emptyList(),
    ): TlsConnection = Dial().connect(InetSocketAddress(host, port), alpn, credentials, pin, connectTimeoutMs, alsoAccept)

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
