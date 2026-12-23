package io.github.cuongnq93.vyu.protocol.wire

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Kinds 3 and 4: a key, then the image (Switcher.swift's ImageBlob). */
object ImageBlob {
    class Thumbnail(val windowID: Long, val jpeg: ByteArray)
    class Icon(val bundleID: String, val png: ByteArray)

    /** windowID(4, BE) + JPEG. */
    fun decodeThumbnail(d: ByteArray): Thumbnail? {
        if (d.size <= 4) return null
        val id = ByteBuffer.wrap(d, 0, 4).int.toLong() and 0xFFFF_FFFFL
        return Thumbnail(id, d.copyOfRange(4, d.size))
    }

    /** bundleIDLength(2, BE) + bundleID UTF-8 + PNG. */
    fun decodeIcon(d: ByteArray): Icon? {
        if (d.size <= 2) return null
        val length = ((d[0].toInt() and 0xFF) shl 8) or (d[1].toInt() and 0xFF)
        if (d.size <= 2 + length) return null
        val id = strictUtf8(d, 2, length) ?: return null
        return Icon(id, d.copyOfRange(2 + length, d.size))
    }
}

/** Kind 14: hotspot x, y, width, height (four Float32, BE, in points) + PNG (Viewport.swift's CursorShapeBlob). */
object CursorShapeBlob {
    class Shape(val hotspotX: Float, val hotspotY: Float, val width: Float, val height: Float, val png: ByteArray)

    fun decode(d: ByteArray): Shape? {
        if (d.size <= 16) return null
        val b = ByteBuffer.wrap(d, 0, 16)
        return Shape(b.float, b.float, b.float, b.float, d.copyOfRange(16, d.size))
    }
}

/** UTF-8 that refuses malformed bytes, as Swift's `String(data:encoding:)` does. */
internal fun strictUtf8(d: ByteArray, offset: Int, length: Int): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(d, offset, length))
        .toString()
} catch (e: CharacterCodingException) {
    null
}
