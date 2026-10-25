package app.sill.protocol.client

import app.sill.protocol.model.Hello
import app.sill.protocol.model.WireJson
import app.sill.protocol.tls.DeviceCredentials
import app.sill.protocol.tls.SillTls
import app.sill.protocol.wire.Caps
import app.sill.protocol.wire.Kind
import app.sill.protocol.wire.MessageReader
import app.sill.protocol.wire.StreamMessage
import java.io.Closeable
import java.io.IOException
import kotlinx.serialization.KSerializer

/**
 * A session connection to a Mac (ALPN sill/1): the hello goes first, before anything else
 * (Compatibility.swift), then anything from any thread through [send]; one thread reads [reader].
 */
class SessionConnection private constructor(private val tls: SillTls.TlsConnection, onBytes: (Int) -> Unit) : Closeable {
    /** The Mac's key as this connection saw it. */
    val macFingerprint: ByteArray get() = tls.peerFingerprint

    val reader = MessageReader(tls.input, Caps.DEVICE, onBytes)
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
        ): SessionConnection {
            val tls = SillTls.connect(host, port, SillTls.SESSION_ALPN, credentials, pin, alsoAccept = alsoAccept)
            val session = SessionConnection(tls, onBytes)
            try {
                session.send(Kind.HELLO, Hello.serializer(), hello)
            } catch (e: IOException) {
                session.close()
                throw e
            }
            return session
        }
    }
}
