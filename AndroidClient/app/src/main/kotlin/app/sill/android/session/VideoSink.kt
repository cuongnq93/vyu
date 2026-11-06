package app.sill.android.session

import app.sill.protocol.wire.ParameterSets
import app.sill.protocol.wire.StreamHeader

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
