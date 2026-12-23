package io.github.cuongnq93.vyu.android.session

import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import io.github.cuongnq93.vyu.protocol.wire.StreamHeader

/** Where a session's video goes, on its reader thread (spec §9). Task 8's HevcDecoder is the real one. */
interface VideoSink {
    fun parameterSets(sets: ParameterSets)

    /** [payload]'s first [length] bytes; the buffer is the reader's and the next frame reuses it. */
    fun frame(header: StreamHeader, payload: ByteArray, length: Int)

    /** The session ended: forget its stream. */
    fun reset()

    object None : VideoSink {
        override fun parameterSets(sets: ParameterSets) = Unit
        override fun frame(header: StreamHeader, payload: ByteArray, length: Int) = Unit
        override fun reset() = Unit
    }
}
