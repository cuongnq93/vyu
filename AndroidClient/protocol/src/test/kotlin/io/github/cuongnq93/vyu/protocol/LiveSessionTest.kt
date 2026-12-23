package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.client.LinkSecond
import io.github.cuongnq93.vyu.protocol.client.LiveSession
import io.github.cuongnq93.vyu.protocol.model.ClientStats
import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.InputEventSerializer
import io.github.cuongnq93.vyu.protocol.model.PointerAction
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.Viewport
import io.github.cuongnq93.vyu.protocol.model.WindowList
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.tls.SoftwareCredentials
import io.github.cuongnq93.vyu.protocol.wire.Caps
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSessionTest {
    private val device = SoftwareCredentials.generate()
    private val hello = Hello("0.1.0", "1", 1, "Test Fold (JVM)")

    /** What the listener heard, in order. */
    private class Heard : LiveSession.Listener {
        val messages = CopyOnWriteArrayList<String>()
        val seconds = LinkedBlockingQueue<LinkSecond>()
        val ended = LinkedBlockingQueue<Result<Unit>>()
        @Volatile var firstFrame: ByteArray? = null
        @Volatile var sameFrameArray = false

        override fun onMessage(message: MessageReader.Message) {
            if (message.header.kind == Kind.FRAME) {
                val first = firstFrame
                if (first == null) firstFrame = message.payload else sameFrameArray = first === message.payload
            }
            messages.add("${message.header.kind} ${message.length}")
        }

        override fun onSecond(second: LinkSecond) {
            seconds.add(second)
        }

        override fun onEnded(error: Throwable?) {
            ended.add(if (error == null) Result.success(Unit) else Result.failure(error))
        }
    }

    private fun SSLSocket.write(kind: Kind, payload: ByteArray = ByteArray(0)) {
        outputStream.write(StreamMessage.serialize(kind, payload))
        outputStream.flush()
    }

    private fun SSLSocket.reader() = MessageReader(inputStream, Caps(StreamMessage.MAX_CLIENT_PAYLOAD, StreamMessage.MAX_CLIENT_PAYLOAD))

    private fun open(mac: TestMacServer, heard: Heard, floorMs: Long = LiveSession.LIVENESS_FLOOR_MS) = LiveSession.open(
        InetSocketAddress("127.0.0.1", mac.port), device, mac.credentials.fingerprint, hello, "Test Fold (JVM)", heard,
        livenessFloorMs = floorMs,
    )

    @Test fun pingsComeBackAsRoundTripsAndStatsGoOutEachSecond() {
        TestMacServer().use { mac ->
            val first = AtomicReference<Kind>()
            val stats = AtomicReference<ClientStats>()
            val statsIn = CountDownLatch(1)
            mac.acceptOnce { s ->
                val r = s.reader()
                first.set(r.next()!!.header.kind)
                while (true) {
                    val m = r.next() ?: break
                    when (m.header.kind) {
                        Kind.PING -> s.write(Kind.PONG, m.payload)
                        Kind.CLIENT_STATS -> {
                            stats.set(WireJson.decode<ClientStats>(m.payload))
                            statsIn.countDown()
                            break
                        }
                        else -> Unit
                    }
                }
            }
            val heard = Heard()
            val session = open(mac, heard)
            session.start()
            val second = heard.seconds.poll(4, TimeUnit.SECONDS)!!
            assertTrue("a round trip was measured: $second", second.rttMs >= 0)
            assertEquals(-1, second.frameAgeMs)
            assertTrue(statsIn.await(4, TimeUnit.SECONDS))
            session.stop()
            assertEquals(Kind.HELLO, first.get())
            assertEquals("Test Fold (JVM)", stats.get()!!.device)
        }
    }

    @Test fun messagesArriveInOrderWithoutPongsOrTicks() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s ->
                s.reader().next() // the hello
                s.write(Kind.WINDOW_LIST, WireJson.encode(WindowList("Mac", emptyList(), StreamSource.None)))
                s.write(Kind.FRAME, ByteArray(10))
                s.write(Kind.TICK)
                s.write(Kind.FRAME, ByteArray(5))
                s.write(Kind.PONG, ByteArray(8))
                s.write(Kind.GOODBYE, WireJson.encode(Goodbye(Goodbye.QUIT)))
            }
            val heard = Heard()
            open(mac, heard).start()
            val end = heard.ended.poll(4, TimeUnit.SECONDS)!!
            assertTrue("a clean end: $end", end.isSuccess)
            assertEquals(listOf("WINDOW_LIST", "FRAME", "FRAME", "GOODBYE"), heard.messages.map { it.substringBefore(' ') })
            assertEquals("FRAME 10", heard.messages[1])
            assertEquals("FRAME 5", heard.messages[2])
            assertTrue(heard.sameFrameArray)
        }
    }

    @Test fun aSilentMacEndsTheSession() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s ->
                s.reader().next()
                Thread.sleep(3_000)
            }
            val heard = Heard()
            val started = System.nanoTime()
            open(mac, heard, floorMs = 500).start()
            val end = heard.ended.poll(3, TimeUnit.SECONDS)!!
            assertTrue("$end", end.exceptionOrNull() is LiveSession.SilentException)
            assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
        }
    }

    @Test fun stopEndsWithoutAWordToEitherSide() {
        TestMacServer().use { mac ->
            val serverSawTheEnd = CountDownLatch(1)
            mac.acceptOnce { s ->
                val r = s.reader()
                try {
                    while (r.next() != null) Unit
                } catch (_: IOException) {
                }
                serverSawTheEnd.countDown()
            }
            val heard = Heard()
            val session = open(mac, heard)
            session.start()
            Thread.sleep(300)
            session.stop()
            assertTrue(serverSawTheEnd.await(3, TimeUnit.SECONDS))
            assertNull(heard.ended.poll(500, TimeUnit.MILLISECONDS))
        }
    }

    @Test fun statsGoOutOnceASecondNotEveryOtherTickLate() {
        TestMacServer().use { mac ->
            mac.acceptOnce { s ->
                val r = s.reader()
                while (true) {
                    val m = r.next() ?: break
                    if (m.header.kind == Kind.PING) s.write(Kind.PONG, m.payload)
                }
            }
            val heard = Heard()
            val session = open(mac, heard)
            session.start()
            // Every 4th tick closes a window, so 1 s apart: 3 by 3.0 s, with 0.6 s of slack for a
            // slow start or a busy machine. The old rule (first tick past 1.0 s) gave 2 in that time.
            Thread.sleep(3_600)
            session.stop()
            assertTrue("seconds: ${heard.seconds.size}", heard.seconds.size >= 3)
        }
    }

    @Test fun inputMessagesAreCountedAsTheyAreQueued() {
        TestMacServer().use { mac ->
            val inputs = CountDownLatch(3)
            mac.acceptOnce { s ->
                val r = s.reader()
                while (true) {
                    val m = r.next() ?: break
                    if (m.header.kind == Kind.INPUT) inputs.countDown()
                }
            }
            val heard = Heard()
            val session = open(mac, heard)
            session.start()
            assertEquals(0, session.inputsSent)
            val move = InputEvent.Pointer(PointerAction.MOVE, 0.5, 0.5)
            repeat(3) { session.send(Kind.INPUT, InputEventSerializer, move) }
            session.send(Kind.VIEWPORT, Viewport.serializer(), Viewport(400.0, 300.0))
            assertEquals("counted as queued, before the writer ran; only kind 8", 3, session.inputsSent)
            assertTrue(inputs.await(3, TimeUnit.SECONDS))
            session.stop()
            session.send(Kind.INPUT, InputEventSerializer, move)
            assertEquals("nothing counts once the session has ended", 3, session.inputsSent)
        }
    }

    @Test fun aDialWhoseHandshakeDoesNotFinishInTimeThrows() {
        java.net.ServerSocket(0, 8, java.net.InetAddress.getLoopbackAddress()).use { silent ->
            val started = System.nanoTime()
            val error = runCatching {
                LiveSession.open(InetSocketAddress("127.0.0.1", silent.localPort), device, null, hello, "Test Fold (JVM)", Heard(), connectTimeoutMs = 300)
            }.exceptionOrNull()
            val ms = (System.nanoTime() - started) / 1_000_000
            assertTrue("$error", error is IOException)
            assertTrue("took $ms ms", ms in 250..2_000)
        }
    }
}
