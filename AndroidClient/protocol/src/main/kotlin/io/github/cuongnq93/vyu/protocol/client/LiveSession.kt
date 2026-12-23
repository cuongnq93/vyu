package io.github.cuongnq93.vyu.protocol.client

import io.github.cuongnq93.vyu.protocol.model.ClientStats
import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlinx.serialization.KSerializer

/**
 * A live session with a Mac (spec §8): the hello first, then one reader thread, one writer thread,
 * a ping every 0.25 s, the liveness rule (no byte for max(6 s, 4 × the worst round trip of the last
 * second that measured one) ends it) and ClientStats once a second. Only [open] blocks.
 */
class LiveSession private constructor(
    private val connection: SessionConnection,
    private val device: String,
    private val listener: Listener,
    private val livenessFloorMs: Long,
    private val lastByte: AtomicLong,
) {
    interface Listener {
        /**
         * Every message but pongs and ticks, in order, on the reader thread. A frame's payload is a
         * buffer the next frame reuses: use its first [MessageReader.Message.length] bytes before
         * returning.
         */
        fun onMessage(message: MessageReader.Message)

        /** Once a second, on the timer thread, after that second's ClientStats went out. */
        fun onSecond(second: LinkSecond) {}

        /** Once: null for a clean end, [SilentException] when the Mac fell silent. Never after [stop]. */
        fun onEnded(error: Throwable?)
    }

    class SilentException(val limitMs: Long) : IOException("nothing from the Mac for $limitMs ms")

    /** The Mac's key as this connection saw it. */
    val macFingerprint: ByteArray get() = connection.macFingerprint

    /** This end's address on the session's socket, to tell a tunnel's interface. */
    val localAddress: java.net.InetAddress? get() = connection.localAddress

    /** The worst round trip of the last second that measured one, in ms; 0 before any. */
    val worstRoundTripMs: Long get() = worstRttMs

    /**
     * Input messages (kind 8) this session has queued for the Mac, counted as each is queued: what a
     * kind 26's `seen` is judged against (Pointer.swift, §3.3). The Mac counts the ones it read on
     * this connection, and the writer keeps their order, so a report whose `seen` is below this was
     * built before the Mac read this device's latest input.
     */
    val inputsSent: Int get() = inputs.get()

    private val inputs = AtomicInteger()
    private val ended = AtomicBoolean(false)
    private val window = LinkWindow()
    @Volatile private var worstRttMs = 0L
    private var lastSecondNs = System.nanoTime() // timer thread only
    private var ticks = 0 // timer thread only
    private val writer = Executors.newSingleThreadExecutor(named("vyu-write"))
    private val timer = Executors.newSingleThreadScheduledExecutor(named("vyu-timer"))

    /** Starts reading, pinging and judging liveness. Call once, after keeping the reference. */
    fun start() {
        thread(name = "vyu-read", isDaemon = true) { read() }
        timer.scheduleAtFixedRate({ tick() }, PING_MS, PING_MS, TimeUnit.MILLISECONDS)
    }

    /** Queues a message for the writer thread, counting input ([inputsSent]); nothing once the session has ended. */
    fun send(kind: Kind, payload: ByteArray = ByteArray(0)) {
        if (ended.get()) return
        // Counted here, before the writer runs: a report judged right after this call already
        // counts the input it may have been built before.
        if (kind == Kind.INPUT) inputs.incrementAndGet()
        try {
            writer.execute {
                try {
                    connection.send(kind, payload)
                } catch (e: IOException) {
                    end(e)
                }
            }
        } catch (_: RejectedExecutionException) {
            // Ended meanwhile.
        }
    }

    fun <T> send(kind: Kind, serializer: KSerializer<T>, value: T) = send(kind, WireJson.encode(serializer, value))

    /** This device ends the session: no word to the Mac, no [Listener.onEnded]. */
    fun stop() {
        if (ended.compareAndSet(false, true)) shutDown()
    }

    private fun read() {
        try {
            while (true) {
                val m = connection.reader.next() ?: break
                when (m.header.kind) {
                    Kind.PONG -> pong(m.payload)
                    Kind.TICK -> Unit
                    Kind.FRAME -> {
                        window.frame((StreamMessage.now() - m.header.timestamp) * 1000)
                        listener.onMessage(m)
                    }
                    else -> listener.onMessage(m)
                }
            }
            end(null)
        } catch (e: Throwable) {
            end(e)
        }
    }

    private fun tick() {
        val now = System.nanoTime()
        val limit = maxOf(livenessFloorMs, 4 * worstRttMs)
        if ((now - lastByte.get()) / 1_000_000 > limit) {
            // Ended from here, not by the reader: it may be held in the decoder until the session is torn down.
            end(SilentException(limit))
            return
        }
        send(Kind.PING, ByteBuffer.allocate(8).putDouble(now / 1e9).array())
        // Every 4th tick (4 x PING_MS = 1 s), not the first tick past 1.0 s: fixed-rate ticks start
        // late by varying amounts, which made about half the windows 1.25 s long.
        if (++ticks % TICKS_PER_SECOND == 0) {
            val elapsed = (now - lastSecondNs) / 1e9
            lastSecondNs = now
            val second = window.close(elapsed)
            if (second.rttMaxMs >= 0) worstRttMs = second.rttMaxMs.toLong()
            send(Kind.CLIENT_STATS, ClientStats.serializer(), second.stats(device))
            listener.onSecond(second)
        }
    }

    private fun pong(payload: ByteArray) {
        if (payload.size != 8) return
        val sent = ByteBuffer.wrap(payload).double
        val ms = ((System.nanoTime() / 1e9 - sent) * 1000).roundToInt()
        if (ms in 0..MAX_RTT_MS) window.roundTrip(ms)
    }

    private fun end(error: Throwable?) {
        if (!ended.compareAndSet(false, true)) return
        shutDown()
        listener.onEnded(error)
    }

    private fun shutDown() {
        timer.shutdownNow()
        writer.shutdownNow()
        connection.abort()
    }

    companion object {
        const val PING_MS = 250L
        private const val TICKS_PER_SECOND = (1000 / PING_MS).toInt()
        const val LIVENESS_FLOOR_MS = 6_000L
        private const val MAX_RTT_MS = 60_000

        /**
         * Dials [address] (blocking; [dial] cancels it), shakes hands pinned to [pin] or one of
         * [alsoAccept] (null takes any P-256 key; [macFingerprint] says which answered) and says
         * [hello]. [device] names this device in ClientStats. [connectTimeoutMs] bounds the TCP
         * connect and each read of the handshake. Then [start].
         */
        fun open(
            address: InetSocketAddress,
            credentials: DeviceCredentials,
            pin: ByteArray?,
            hello: Hello,
            device: String,
            listener: Listener,
            dial: VyuTls.Dial = VyuTls.Dial(),
            livenessFloorMs: Long = LIVENESS_FLOOR_MS,
            alsoAccept: List<ByteArray> = emptyList(),
            connectTimeoutMs: Int = VyuTls.CONNECT_TIMEOUT_MS,
        ): LiveSession {
            val lastByte = AtomicLong(System.nanoTime())
            val connection = SessionConnection.open(
                address, credentials, pin, hello, onBytes = { lastByte.set(System.nanoTime()) },
                alsoAccept = alsoAccept, dial = dial, reuseFrameBuffer = true, connectTimeoutMs = connectTimeoutMs,
            )
            lastByte.set(System.nanoTime())
            return LiveSession(connection, device, listener, livenessFloorMs, lastByte)
        }

        private fun named(name: String) = ThreadFactory { r -> Thread(r, name).apply { isDaemon = true } }
    }
}
