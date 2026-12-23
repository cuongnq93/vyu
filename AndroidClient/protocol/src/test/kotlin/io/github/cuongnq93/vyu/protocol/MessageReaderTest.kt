package io.github.cuongnq93.vyu.protocol

import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
import io.github.cuongnq93.vyu.protocol.wire.Caps
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import io.github.cuongnq93.vyu.protocol.wire.TooBigException
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageReaderTest {
    private fun stream(vararg parts: ByteArray) = ByteArrayInputStream(parts.fold(ByteArray(0)) { a, b -> a + b })
    private fun header(kind: Int, length: Long): ByteArray =
        ByteBuffer.allocate(14).put(kind.toByte()).putLong(0).put(0).putInt(length.toInt()).array()

    @Test fun readsMessagesInOrderThenEndsCleanly() {
        val r = MessageReader(stream(StreamMessage.serialize(Kind.WINDOW_LIST, "{}".toByteArray()), StreamMessage.serialize(Kind.TICK)))
        val first = r.next()!!
        assertEquals(Kind.WINDOW_LIST, first.header.kind)
        assertArrayEquals("{}".toByteArray(), first.payload)
        val second = r.next()!!
        assertEquals(Kind.TICK, second.header.kind)
        assertEquals(0, second.payload.size)
        assertNull(r.next())
    }

    @Test fun anUnknownKindIsDeliveredSoTheCallerCanSkipIt() {
        val r = MessageReader(stream(header(200, 3), byteArrayOf(1, 2, 3), StreamMessage.serialize(Kind.PONG, byteArrayOf(9))))
        assertEquals(Kind.UNKNOWN, r.next()!!.header.kind)
        assertEquals(Kind.PONG, r.next()!!.header.kind)
    }

    @Test fun aFrameOverItsCapIsRefusedBeforeItsPayloadIsRead() {
        val e = assertThrows(TooBigException::class.java) { MessageReader(stream(header(1, StreamMessage.MAX_FRAME_PAYLOAD + 1L))).next() }
        assertEquals(Kind.FRAME, e.header.kind)
    }

    @Test fun anyOtherKindIsCappedAt4MiB() {
        assertThrows(TooBigException::class.java) { MessageReader(stream(header(2, StreamMessage.MAX_OTHER_HOST_PAYLOAD + 1L))).next() }
        assertThrows(TooBigException::class.java) { MessageReader(stream(header(1, 0xFFFF_FFFFL))).next() }
    }

    @Test fun anEndInsideAHeaderOrAPayloadIsAnError() {
        assertThrows(EOFException::class.java) { MessageReader(stream(byteArrayOf(2, 0, 0))).next() }
        assertThrows(EOFException::class.java) { MessageReader(stream(header(2, 10), byteArrayOf(1, 2))).next() }
    }

    @Test fun aLargePayloadIsReportedInPiecesOfAtMost256KB() {
        val payload = ByteArray(600_000) { (it % 251).toByte() }
        val sizes = mutableListOf<Int>()
        val r = MessageReader(stream(StreamMessage.serialize(Kind.FRAME, payload, 1.0, true)), Caps.DEVICE, onBytes = { sizes += it })
        val m = r.next()!!
        assertArrayEquals(payload, m.payload)
        assertTrue(m.header.isKeyframe)
        assertEquals(14, sizes.first())
        assertTrue("pieces $sizes", sizes.drop(1).all { it in 1..MessageReader.PIECE })
        assertEquals(600_000, sizes.drop(1).sum())
    }

    @Test fun shortReadsAreJoined() {
        val bytes = StreamMessage.serialize(Kind.HOST_SETTINGS, ByteArray(1000) { 7 })
        val trickle = object : InputStream() {
            var i = 0
            override fun read(): Int = if (i < bytes.size) bytes[i++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (i >= bytes.size) return -1
                b[off] = bytes[i++]
                return 1
            }
        }
        assertEquals(1000, MessageReader(trickle).next()!!.payload.size)
    }

    @Test fun aReusedFrameBufferKeepsOneArrayForFrames() {
        val bytes = StreamMessage.serialize(Kind.FRAME, ByteArray(10) { 1 }) +
            StreamMessage.serialize(Kind.WINDOW_LIST, ByteArray(3)) +
            StreamMessage.serialize(Kind.FRAME, ByteArray(4) { 2 })
        val r = MessageReader(ByteArrayInputStream(bytes), reuseFrameBuffer = true)
        val a = r.next()!!
        assertEquals(10, a.length)
        val buffer = a.payload
        val list = r.next()!!
        assertEquals(3, list.payload.size)
        assertNotSame(buffer, list.payload)
        val b = r.next()!!
        assertEquals(4, b.length)
        assertSame(buffer, b.payload)
        assertEquals(2, b.payload[0].toInt())
        assertEquals(1, b.payload[4].toInt()) // past its length, the buffer still holds the older frame
        assertNull(r.next())
    }
}
