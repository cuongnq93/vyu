package io.github.cuongnq93.vyu.protocol.wire

import java.nio.ByteBuffer

/** The 14-byte header: kind(1) timestamp(8, Double) isKeyframe(1) payloadLength(4), big endian. */
data class StreamHeader(
    val kind: Kind,
    /** The kind byte as sent, also for a kind this build does not know. */
    val rawKind: Int,
    /** The host's wall clock, seconds since 1970. */
    val timestamp: Double,
    val isKeyframe: Boolean,
    /** Unsigned, up to 4 GiB as the field allows; MessageReader caps it. */
    val payloadLength: Long,
)

/** Framing shared with Sources/StreamProtocol/StreamMessage.swift. */
object StreamMessage {
    const val HEADER_LENGTH = 14

    /** Any device → Mac message, on both doors. */
    const val MAX_CLIENT_PAYLOAD = 1 shl 20

    /** The one message of a pairing connection (kind 19). */
    const val MAX_PAIRING_PAYLOAD = 4096

    /** A video frame, as a device accepts it (a Retina keyframe is 1–2 MB). */
    const val MAX_FRAME_PAYLOAD = 32 shl 20

    /** Any other Mac → device message. */
    const val MAX_OTHER_HOST_PAYLOAD = 4 shl 20

    fun serialize(kind: Kind, payload: ByteArray = ByteArray(0), timestamp: Double = now(), isKeyframe: Boolean = false): ByteArray {
        val b = ByteBuffer.allocate(HEADER_LENGTH + payload.size)
        b.put(kind.raw.toByte())
        b.putLong(timestamp.toRawBits())
        b.put(if (isKeyframe) 1.toByte() else 0.toByte())
        b.putInt(payload.size)
        b.put(payload)
        return b.array()
    }

    /** The header at [offset]; [bytes] holds at least 14 bytes from there. */
    fun parseHeader(bytes: ByteArray, offset: Int = 0): StreamHeader {
        require(bytes.size - offset >= HEADER_LENGTH) { "a header is $HEADER_LENGTH bytes" }
        val b = ByteBuffer.wrap(bytes, offset, HEADER_LENGTH)
        val raw = b.get().toInt() and 0xFF
        val timestamp = Double.fromBits(b.getLong())
        val key = b.get().toInt() == 1
        val length = b.getInt().toLong() and 0xFFFF_FFFFL
        return StreamHeader(Kind.of(raw), raw, timestamp, key, length)
    }

    /** Seconds since 1970, the header's clock. */
    fun now(): Double = System.currentTimeMillis() / 1000.0
}
