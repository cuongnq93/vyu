package io.github.cuongnq93.vyu.protocol.wire

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** What a reader accepts: the payload caps by kind. */
data class Caps(val frame: Int, val other: Int) {
    companion object {
        /** A device reading a Mac: frames up to 32 MiB, anything else up to 4 MiB. */
        val DEVICE = Caps(StreamMessage.MAX_FRAME_PAYLOAD, StreamMessage.MAX_OTHER_HOST_PAYLOAD)
    }
}

/** A header announcing more than the cap: the connection is closed, never read on (a 1.7 GB "frame" may be an SSH banner). */
class TooBigException(val header: StreamHeader) :
    IOException("a ${header.kind} message of ${header.payloadLength} bytes is over the cap")

/**
 * Reads one message at a time from a blocking stream, as iOSClient/MessageReader.swift does: the
 * header, then the payload in pieces of at most [PIECE] bytes, each reported to [onBytes], so a
 * session's liveness sees a large keyframe arriving on a slow link.
 */
class MessageReader(
    private val input: InputStream,
    private val caps: Caps = Caps.DEVICE,
    private val onBytes: (Int) -> Unit = {},
    /**
     * Frames (kind 1) go into one buffer kept from frame to frame instead of a new array each: for a
     * reader that hands each frame on before it reads the next (the app's decoder).
     */
    private val reuseFrameBuffer: Boolean = false,
) {
    /** The message is [payload]'s first [length] bytes; a reused frame buffer can be longer. */
    class Message(val header: StreamHeader, val payload: ByteArray, val length: Int = payload.size)

    private var frameBuffer = ByteArray(0)

    /** The next message; null at a clean end between messages. An end inside one is an [EOFException]. */
    fun next(): Message? {
        val head = ByteArray(StreamMessage.HEADER_LENGTH)
        var got = 0
        while (got < head.size) {
            val n = input.read(head, got, head.size - got)
            if (n < 0) {
                if (got == 0) return null
                throw EOFException("the connection ended inside a header")
            }
            got += n
        }
        onBytes(head.size)
        val header = StreamMessage.parseHeader(head)
        val cap = if (header.kind == Kind.FRAME) caps.frame else caps.other
        if (header.payloadLength > cap) throw TooBigException(header)
        val length = header.payloadLength.toInt()
        val payload = if (reuseFrameBuffer && header.kind == Kind.FRAME) frameBufferFor(length) else ByteArray(length)
        var offset = 0
        while (offset < length) {
            val n = input.read(payload, offset, minOf(PIECE, length - offset))
            if (n < 0) throw EOFException("the connection ended inside a ${header.kind} message")
            if (n > 0) onBytes(n)
            offset += n
        }
        return Message(header, payload, length)
    }

    private fun frameBufferFor(length: Int): ByteArray {
        if (frameBuffer.size < length) frameBuffer = ByteArray(maxOf(length, minOf(frameBuffer.size * 2, caps.frame)))
        return frameBuffer
    }

    companion object {
        const val PIECE = 256 * 1024
    }
}
