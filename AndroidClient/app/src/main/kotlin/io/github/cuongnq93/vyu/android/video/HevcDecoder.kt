package io.github.cuongnq93.vyu.android.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.session.VideoSink
import io.github.cuongnq93.vyu.protocol.video.AnnexB
import io.github.cuongnq93.vyu.protocol.video.SpsReader
import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import io.github.cuongnq93.vyu.protocol.wire.StreamHeader
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The session's HEVC on a Surface (spec §9): MediaCodec in async mode, a hardware decoder where
 * there is one, low latency where it is offered, every output rendered at once. Frames come in on
 * the session's reader thread, which waits for an input buffer rather than drop a frame (when the
 * link backs up the Mac drops and sends a keyframe). The Surface comes and goes on the main thread.
 */
class HevcDecoder : VideoSink {
    private val thread = HandlerThread("vyu-codec").apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()

    // Guarded by lock.
    private var codec: MediaCodec? = null
    @Volatile private var surface: Surface? = null
    private var sets: ParameterSets? = null
    private var nalLength = 4
    private var generation = 0
    private val hold = ArrayList<Held>()
    private var heldBytes = 0L

    /** Free input buffers, each tagged with its codec's generation: (generation shl 32) or index. */
    private val inputs = LinkedBlockingQueue<Long>()
    @Volatile private var waitingForKeyframe = true

    private val _size = MutableStateFlow<SpsReader.Size?>(null)

    /** The picture's size from its SPS; null without a stream. */
    val size: StateFlow<SpsReader.Size?> = _size.asStateFlow()

    /** Frames rendered since the app started. */
    val rendered = AtomicLong()

    private val _failure = MutableStateFlow<SpsReader.Size?>(null)

    /**
     * A picture size no decoder on this device starts (the Nokia 5.4's stops at 1920×1088, and a
     * Retina Desktop is larger): DecoderNotice says so over the picture. Null once a decoder starts,
     * and without a stream.
     */
    val failure: StateFlow<SpsReader.Size?> = _failure.asStateFlow()

    /**
     * TEST ONLY (Vyu check's `vyuDecoderMaxWidth`, set once in MainActivity before any session): no
     * decoder starts a picture wider than this, so the notice can be seen with the test pattern.
     */
    @Volatile var testMaxWidth: Int? = null

    /** The Surface to draw on, or null when it went. Main thread. */
    fun setSurface(s: Surface?) {
        if (s === surface) return // no wait behind a configure() on the reader thread
        synchronized(lock) {
            if (s === surface) return
            surface = s
            val c = codec
            when {
                s == null -> release()
                c != null -> try {
                    c.setOutputSurface(s)
                } catch (e: IllegalStateException) {
                    configure()
                } catch (e: IllegalArgumentException) {
                    configure()
                }
                else -> configure()
            }
        }
    }

    /**
     * A SurfaceView's surface was destroyed (the stream screen went: the session ended, the app went to
     * the background): the codec goes with it, but only while it is still the one drawn on, so a Surface
     * that goes late never takes the codec off one handed over since. A turn or a fold destroys nothing:
     * the session's one SurfaceView only moves (VideoSurface).
     */
    fun surfaceGone(s: Surface) {
        if (s !== surface) return
        setSurface(null)
    }

    override fun parameterSets(sets: ParameterSets) {
        synchronized(lock) {
            if (sets == this.sets) return
            this.sets = sets
            clearHold() // a keyframe of the old sets must not meet a codec of the new
            _size.value = SpsReader.size(sets)
            configure()
        }
    }

    override fun frame(header: StreamHeader, payload: ByteArray, length: Int) {
        while (true) {
            var gen = 0
            synchronized(lock) {
                if (codec == null || hold.isNotEmpty()) {
                    // No codec yet (or older frames still waiting for one): keep it, in order, from the last keyframe.
                    holdFrame(header, payload, length)
                    if (codec != null) drain()
                    return
                }
                if (waitingForKeyframe && !header.isKeyframe) return
                gen = generation
            }
            // The wait for a free input buffer is outside the lock: the main thread must never queue behind it.
            val tagged = inputs.poll(INPUT_WAIT_MS, TimeUnit.MILLISECONDS) ?: continue
            val taggedGen = (tagged ushr 32).toInt()
            val index = (tagged and 0xFFFF_FFFFL).toInt()
            val outcome = synchronized(lock) {
                val c = codec
                when {
                    c == null || generation != gen -> { // replaced while waiting
                        if (c != null && taggedGen == generation) inputs.offer(tagged) // the new codec's buffer goes back
                        if (header.isKeyframe) Outcome.RETRY else Outcome.DROP
                    }
                    taggedGen != gen -> Outcome.RETRY // a buffer of a codec since replaced
                    else -> {
                        writeInput(c, index, header, payload, length)
                        Outcome.DONE
                    }
                }
            }
            if (outcome != Outcome.RETRY) return
        }
    }

    private enum class Outcome { DONE, RETRY, DROP }

    override fun reset() {
        synchronized(lock) {
            sets = null
            _size.value = null
            _failure.value = null
            clearHold()
            release()
        }
    }

    /** Under lock: fills input [index] of [c] with one access unit and queues it; the buffer is always spent. */
    private fun writeInput(c: MediaCodec, index: Int, header: StreamHeader, payload: ByteArray, length: Int) {
        if (waitingForKeyframe && !header.isKeyframe) return queueEmpty(c, index)
        val unit = AnnexB.convert(payload, length, nalLength) ?: return dropped(c, index)
        try {
            val buffer = c.getInputBuffer(index) ?: return dropped(c, index)
            if (unit.length > buffer.capacity()) {
                Log.w(TAG, "video: a frame of ${unit.length} bytes is larger than the decoder's buffer")
                return dropped(c, index)
            }
            buffer.clear()
            buffer.put(unit.bytes, 0, unit.length)
            val flags = if (header.isKeyframe) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            c.queueInputBuffer(index, 0, unit.length, (header.timestamp * 1_000_000).toLong(), flags)
            waitingForKeyframe = false
        } catch (e: IllegalStateException) {
            // Cannot happen with the codec released only under this lock; a codec error lands in onError.
        }
    }

    /** Under lock: a unit the decoder will not see; what follows it has no reference until the next keyframe. */
    private fun dropped(c: MediaCodec, index: Int) {
        waitingForKeyframe = true
        queueEmpty(c, index)
    }

    private class Held(val header: StreamHeader, val bytes: ByteArray)

    /** Under lock: the access units since the last keyframe, kept while no codec runs. */
    private fun holdFrame(header: StreamHeader, payload: ByteArray, length: Int) {
        if (header.isKeyframe) clearHold() else if (hold.isEmpty()) return
        if (hold.size >= HOLD_FRAMES || heldBytes + length > HOLD_BYTES) {
            clearHold()
            waitingForKeyframe = true // a keyframe may already be in the codec, with its deltas now gone
            if (!header.isKeyframe) return
        }
        hold.add(Held(header, payload.copyOf(length)))
        heldBytes += length
    }

    private fun clearHold() {
        hold.clear()
        heldBytes = 0
    }

    /** Under lock: held units into the free input buffers there are, in order; the rest wait for the next buffer. */
    private fun drain() {
        while (hold.isNotEmpty()) {
            val c = codec ?: return
            val tagged = inputs.poll() ?: return
            if ((tagged ushr 32).toInt() != generation) continue
            val h = hold.removeAt(0)
            heldBytes -= h.bytes.size
            writeInput(c, (tagged and 0xFFFF_FFFFL).toInt(), h.header, h.bytes, h.bytes.size)
        }
    }

    private fun queueEmpty(c: MediaCodec, index: Int) {
        try {
            c.queueInputBuffer(index, 0, 0, 0, 0)
        } catch (e: IllegalStateException) {
        }
    }

    /** Under lock: a codec for the parameter sets and the Surface, when there are both. */
    private fun configure() {
        release()
        val p = sets ?: return
        val s = surface ?: return
        val size = SpsReader.size(p) ?: run {
            Log.w(TAG, "video: the parameter sets give no size")
            return
        }
        fun format(lowLatency: Boolean) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, size.width, size.height).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(AnnexB.csd(p)))
            // No KEY_MAX_WIDTH or KEY_MAX_HEIGHT: the size is the cropped one, below the coded size
            // (1512x948 coded as 1512x952), which some decoders mishandle; new parameter sets
            // configure a new codec anyway.
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            // A Retina keyframe is 1-2 MB; the decoder's default input buffer would drop it.
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxOf(2 * 1024 * 1024, size.width * size.height))
            if (lowLatency && Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        val limit = testMaxWidth
        if (limit != null && size.width > limit) {
            Log.w(TAG, "video: TEST: decoders are limited to $limit px wide (vyuDecoderMaxWidth)")
            return noDecoderStarts(size)
        }
        val choices = decodersFor(format(lowLatency = false))
        if (choices.isEmpty()) {
            Log.w(TAG, "video: this device has no HEVC decoder")
            return
        }
        for (choice in choices) {
            var c: MediaCodec? = null
            try {
                c = MediaCodec.createByCodecName(choice.name)
                generation++
                inputs.clear()
                c.setCallback(callback(generation), handler)
                c.configure(format(choice.lowLatency), s, null, 0)
                c.start()
                codec = c
                nalLength = p.nalUnitHeaderLength.coerceIn(1, 4)
                waitingForKeyframe = true
                Log.i(TAG, "video: configured ${size.width}x${size.height} on ${choice.name}${if (choice.lowLatency) ", low latency" else ""}")
                _failure.value = null
                return
            } catch (e: Exception) {
                // IOException, IllegalArgumentException, IllegalStateException, MediaCodec.CodecException.
                Log.w(TAG, "video: ${choice.name} did not start ${size.width}x${size.height}: ${e.message}")
                c?.release()
            }
        }
        noDecoderStarts(size)
    }

    /** Under lock: no decoder takes [size]; the notice says so until a decoder starts or the session ends. */
    private fun noDecoderStarts(size: SpsReader.Size) {
        Log.w(TAG, "video: no decoder on this device starts ${size.width}x${size.height}")
        _failure.value = size
    }

    /** Under lock. */
    private fun release() {
        val c = codec ?: return
        codec = null
        waitingForKeyframe = true // a new codec always starts waiting
        if (hold.isNotEmpty() && !hold[0].header.isKeyframe) clearHold() // its keyframe went to the codec just released
        generation++
        inputs.clear()
        try {
            c.stop()
        } catch (e: IllegalStateException) {
        }
        c.release()
    }

    private fun callback(gen: Int) = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, index: Int) {
            inputs.offer((gen.toLong() shl 32) or index.toLong())
            synchronized(lock) { if (generation == gen && hold.isNotEmpty()) drain() }
        }

        override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                c.releaseOutputBuffer(index, System.nanoTime())
            } catch (e: IllegalStateException) {
                return
            }
            val n = rendered.incrementAndGet()
            if (n == 1L || n % 300 == 0L) Log.i(TAG, "video: $n frames rendered")
        }

        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) {
            Log.w(TAG, "video: decoder error ${e.diagnosticInfo}")
            // A fresh decoder, which waits for the next keyframe; never from inside the callback.
            handler.post { synchronized(lock) { if (generation == gen) configure() } }
        }

        override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) {
            Log.i(TAG, "video: output ${format.getInteger(MediaFormat.KEY_WIDTH, 0)}x${format.getInteger(MediaFormat.KEY_HEIGHT, 0)}")
        }
    }

    private class Choice(val name: String, val lowLatency: Boolean)

    /** Every HEVC decoder, in the order to try them for [format] (DecoderOrder). */
    private fun decodersFor(format: MediaFormat): List<Choice> {
        val type = MediaFormat.MIMETYPE_VIDEO_HEVC
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(type, ignoreCase = true) }
        }
        val byName = all.associateBy { it.name }
        val decoders = all.map { info ->
            val takes = runCatching { info.getCapabilitiesForType(type).isFormatSupported(format) }.getOrDefault(false)
            DecoderOrder.Decoder(info.name, info.isHardwareAccelerated, takes)
        }
        return DecoderOrder.rank(decoders).map { d ->
            val lowLatency = Build.VERSION.SDK_INT >= 30 && runCatching {
                byName.getValue(d.name).getCapabilitiesForType(type).isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
            }.getOrDefault(false)
            Choice(d.name, lowLatency)
        }
    }

    companion object {
        private const val INPUT_WAIT_MS = 100L
        private const val HOLD_FRAMES = 120
        private const val HOLD_BYTES = 16L * 1024 * 1024
    }
}
