package io.github.cuongnq93.vyu.protocol.client

import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.wire.Caps
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import kotlinx.serialization.KSerializer

/**
 * The Mac closed the connection right after the handshake, before the hello went out: how a real
 * Mac refuses a key it does not know, with no alert to read (plan 1's results). [macFingerprint]:
 * the key that answered, which the pin took (for a dial that took any of a set, which Mac it was).
 */
class ClosedAfterHandshakeException(cause: IOException, val macFingerprint: ByteArray = ByteArray(0)) :
    IOException("the Mac closed the connection right after the handshake", cause)

/**
 * A session connection to a Mac (ALPN sill/1): the hello goes first, before anything else
 * (Compatibility.swift), then anything from any thread through [send]; one thread reads [reader].
 */
class SessionConnection private constructor(
    private val tls: VyuTls.TlsConnection,
    onBytes: (Int) -> Unit,
    reuseFrameBuffer: Boolean,
) : Closeable {
    /** The Mac's key as this connection saw it. */
    val macFingerprint: ByteArray get() = tls.peerFingerprint

    /** This end's address on the connection (which interface carried it: a tunnel's, say). */
    val localAddress: java.net.InetAddress? get() = tls.socket.localAddress

    val reader = MessageReader(tls.input, Caps.DEVICE, onBytes, reuseFrameBuffer)
    private val writeLock = Any()

    fun send(kind: Kind, payload: ByteArray = ByteArray(0)) {
        require(payload.size <= StreamMessage.MAX_CLIENT_PAYLOAD) { "a device's message is at most 1 MiB" }
        val bytes = StreamMessage.serialize(kind, payload)
        synchronized(writeLock) {
            tls.output.write(bytes)
            tls.output.flush()
        }
    }

    fun <T> send(kind: Kind, serializer: KSerializer<T>, value: T) = send(kind, WireJson.encode(serializer, value))

    override fun close() = tls.close()

    /** Drops the connection without close_notify; never blocks, and a blocked read throws. */
    fun abort() = tls.abort()

    companion object {
        fun open(
            host: String,
            port: Int,
            credentials: DeviceCredentials,
            pin: ByteArray?,
            hello: Hello,
            onBytes: (Int) -> Unit = {},
            alsoAccept: List<ByteArray> = emptyList(),
        ): SessionConnection = open(InetSocketAddress(host, port), credentials, pin, hello, onBytes, alsoAccept)

        /**
         * Dials [address] through [dial] (another thread can cancel it), shakes hands and says hello.
         * [pin] and [alsoAccept] are the keys the Mac may answer with ([macFingerprint] says which did);
         * [connectTimeoutMs] bounds the TCP connect and each read of the handshake.
         */
        fun open(
            address: InetSocketAddress,
            credentials: DeviceCredentials,
            pin: ByteArray?,
            hello: Hello,
            onBytes: (Int) -> Unit = {},
            alsoAccept: List<ByteArray> = emptyList(),
            dial: VyuTls.Dial = VyuTls.Dial(),
            reuseFrameBuffer: Boolean = false,
            connectTimeoutMs: Int = VyuTls.CONNECT_TIMEOUT_MS,
        ): SessionConnection {
            val tls = dial.connect(address, VyuTls.SESSION_ALPN, credentials, pin, connectTimeoutMs, alsoAccept)
            val session = SessionConnection(tls, onBytes, reuseFrameBuffer)
            try {
                session.send(Kind.HELLO, Hello.serializer(), hello)
            } catch (e: IOException) {
                session.abort()
                throw ClosedAfterHandshakeException(e, tls.peerFingerprint)
            }
            return session
        }
    }
}
