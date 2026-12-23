package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.wire.CursorShapeBlob
import io.github.cuongnq93.vyu.protocol.wire.ImageBlob
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import io.github.cuongnq93.vyu.protocol.wire.StreamMessage
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireTest {
    private val wire = Golden.load("wire.json").jsonObject
    private fun hex(key: String, from: kotlinx.serialization.json.JsonObject) = Hex.decode(from.getValue(key).jsonPrimitive.content)

    @Test fun everySwiftKindHasTheSameNumber() {
        val kinds = Golden.load("constants.json").jsonObject.getValue("kinds").jsonObject
        for ((swiftName, raw) in kinds) {
            assertEquals("kind $swiftName", upperSnake(swiftName), Kind.of(raw.jsonPrimitive.int).name)
        }
        assertEquals("every Kotlin kind but UNKNOWN is a Swift kind", kinds.size, Kind.entries.size - 1)
        assertEquals(Kind.UNKNOWN, Kind.of(29))
    }

    @Test fun capsMatchSwift() {
        val caps = Golden.load("constants.json").jsonObject.getValue("caps").jsonObject
        assertEquals(caps.getValue("client").jsonPrimitive.int, StreamMessage.MAX_CLIENT_PAYLOAD)
        assertEquals(caps.getValue("pairing").jsonPrimitive.int, StreamMessage.MAX_PAIRING_PAYLOAD)
        assertEquals(caps.getValue("frame").jsonPrimitive.int, StreamMessage.MAX_FRAME_PAYLOAD)
        assertEquals(caps.getValue("otherHost").jsonPrimitive.int, StreamMessage.MAX_OTHER_HOST_PAYLOAD)
    }

    @Test fun headersAreSwiftsByteForByte() {
        for (element in wire.getValue("headers").jsonArray) {
            val h = element.jsonObject
            val name = h.getValue("name").jsonPrimitive.content
            val bytes = hex("bytesHex", h)
            val payload = hex("payloadHex", h)
            val timestamp = Double.fromBits(java.lang.Long.parseUnsignedLong(h.getValue("timestampBits").jsonPrimitive.content, 16))
            val key = h.getValue("isKeyframe").jsonPrimitive.boolean
            val kind = Kind.of(h.getValue("kind").jsonPrimitive.int)
            assertArrayEquals(name, bytes, StreamMessage.serialize(kind, payload, timestamp, key))
            val parsed = StreamMessage.parseHeader(bytes)
            assertEquals(name, kind, parsed.kind)
            assertEquals(name, timestamp.toRawBits(), parsed.timestamp.toRawBits())
            assertEquals(name, key, parsed.isKeyframe)
            assertEquals(name, payload.size.toLong(), parsed.payloadLength)
        }
    }

    @Test fun anUnknownKindIsReadNotRefused() {
        val u = wire.getValue("unknownHeader").jsonObject
        assertTrue(u.getValue("kindIsUnknown").jsonPrimitive.boolean)
        val parsed = StreamMessage.parseHeader(hex("bytesHex", u))
        assertEquals(Kind.UNKNOWN, parsed.kind)
        assertEquals(200, parsed.rawKind)
        assertEquals(u.getValue("payloadLength").jsonPrimitive.long, parsed.payloadLength)
    }

    @Test fun aLengthAbove2GiBStaysUnsigned() {
        val bytes = StreamMessage.serialize(Kind.FRAME, ByteArray(0), 1.0, false)
        bytes[10] = 0xFF.toByte(); bytes[11] = 0xFF.toByte(); bytes[12] = 0xFF.toByte(); bytes[13] = 0xFF.toByte()
        assertEquals(0xFFFF_FFFFL, StreamMessage.parseHeader(bytes).payloadLength)
    }

    @Test fun parameterSetsAsSwift() {
        val p = wire.getValue("parameterSets").jsonObject
        val sets = p.getValue("setsHex").jsonArray.map { Hex.decode(it.jsonPrimitive.content) }
        val encoded = hex("encodedHex", p)
        assertArrayEquals(encoded, ParameterSets(p.getValue("nalLength").jsonPrimitive.int, sets).encoded())
        val decoded = ParameterSets.decode(encoded)!!
        assertEquals(4, decoded.nalUnitHeaderLength)
        assertEquals(sets.size, decoded.sets.size)
        sets.indices.forEach { assertArrayEquals(sets[it], decoded.sets[it]) }
        assertNull(ParameterSets.decode(encoded.copyOf(encoded.size - 1)))
        assertNull(ParameterSets.decode(byteArrayOf(4)))
    }

    @Test fun blobsAsSwift() {
        val t = wire.getValue("thumbnail").jsonObject
        val thumb = ImageBlob.decodeThumbnail(hex("encodedHex", t))!!
        assertEquals(t.getValue("windowID").jsonPrimitive.long, thumb.windowID)
        assertArrayEquals(hex("jpegHex", t), thumb.jpeg)
        assertNull(ImageBlob.decodeThumbnail(byteArrayOf(0, 0, 0, 1)))

        val i = wire.getValue("icon").jsonObject
        val icon = ImageBlob.decodeIcon(hex("encodedHex", i))!!
        assertEquals(i.getValue("bundleID").jsonPrimitive.content, icon.bundleID)
        assertArrayEquals(hex("pngHex", i), icon.png)
        assertNull(ImageBlob.decodeIcon(byteArrayOf(0, 3, 0x61, 0x62, 0x63)))

        val c = wire.getValue("cursor").jsonObject
        val shape = CursorShapeBlob.decode(hex("encodedHex", c))!!
        assertEquals(c.getValue("hotspotX").jsonPrimitive.double, shape.hotspotX.toDouble(), 0.0)
        assertEquals(c.getValue("hotspotY").jsonPrimitive.double, shape.hotspotY.toDouble(), 0.0)
        assertEquals(c.getValue("width").jsonPrimitive.double, shape.width.toDouble(), 0.0)
        assertEquals(c.getValue("height").jsonPrimitive.double, shape.height.toDouble(), 0.0)
        assertArrayEquals(hex("pngHex", c), shape.png)
        assertNull(CursorShapeBlob.decode(ByteArray(16)))
    }

    @Test fun hexRoundTrips() {
        assertEquals("00ff10", Hex.encode(byteArrayOf(0, -1, 16)))
        assertArrayEquals(byteArrayOf(0, -1, 16), Hex.decode("00ff10"))
    }
}
