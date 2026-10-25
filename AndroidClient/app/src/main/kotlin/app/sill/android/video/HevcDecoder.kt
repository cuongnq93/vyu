package app.sill.android.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import app.sill.android.TAG
import app.sill.android.session.VideoSink
import app.sill.protocol.video.AnnexB
import app.sill.protocol.video.SpsReader
import app.sill.protocol.wire.ParameterSets
import app.sill.protocol.wire.StreamHeader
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
    private val thread = HandlerThread("sill-codec").apply { start() }
    private val handler = Handler(thread.looper)
    private val lock = Any()

    // Guarded by lock.
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var sets: ParameterSets? = null
    private var nalLength = 4
    private var generation = 0

    /** Free input buffers, each tagged with its codec's generation: (generation shl 32) or index. */
    private val inputs = LinkedBlockingQueue<Long>()
    @Volatile private var waitingForKeyframe = true

    private val _size = MutableStateFlow<SpsReader.Size?>(null)

    /** The picture's size from its SPS; null without a stream. */
    val size: StateFlow<SpsReader.Size?> = _size.asStateFlow()

    /** Frames rendered since the app started. */
    val rendered = AtomicLong()

    /** The Surface to draw on, or null when it went. Main thread. */
    fun setSurface(s: Surface?) {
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

    override fun parameterSets(sets: ParameterSets) {
        synchronized(lock) {
            if (sets == this.sets) return
            this.sets = sets
            _size.value = SpsReader.size(sets)
            configure()
        }
    }

    override fun frame(header: StreamHeader, payload: ByteArray, length: Int) {
        if (waitingForKeyframe && !header.isKeyframe) return
        while (true) {
            val (c, gen, nal) = synchronized(lock) { codec?.let { Triple(it, generation, nalLength) } } ?: return
            val tagged = inputs.poll(INPUT_WAIT_MS, TimeUnit.MILLISECONDS) ?: continue
            if ((tagged ushr 32).toInt() != gen) continue // a buffer of a codec since replaced
            val index = (tagged and 0xFFFF_FFFFL).toInt()
            val unit = AnnexB.convert(payload, length, nal) ?: return queueEmpty(c, index)
            try {
                val buffer = c.getInputBuffer(index) ?: return
                if (unit.length > buffer.capacity()) {
                    Log.w(TAG, "video: a frame of ${unit.length} bytes is larger than the decoder's buffer")
                    return queueEmpty(c, index)
                }
                buffer.clear()
                buffer.put(unit.bytes, 0, unit.length)
                val flags = if (header.isKeyframe) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                c.queueInputBuffer(index, 0, unit.length, (header.timestamp * 1_000_000).toLong(), flags)
                waitingForKeyframe = false
            } catch (e: IllegalStateException) {
                // Released or reset meanwhile: the next frame finds the new codec, or none.
            }
            return
        }
    }

    override fun reset() {
        synchronized(lock) {
            sets = null
            _size.value = null
            release()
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
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_HEVC, size.width, size.height).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(AnnexB.csd(p)))
            setInteger(MediaFormat.KEY_MAX_WIDTH, size.width)
            setInteger(MediaFormat.KEY_MAX_HEIGHT, size.height)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
        }
        val choice = decoderFor(format) ?: run {
            Log.w(TAG, "video: this device has no HEVC decoder")
            return
        }
        if (choice.lowLatency && Build.VERSION.SDK_INT >= 30) format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        var c: MediaCodec? = null
        try {
            c = MediaCodec.createByCodecName(choice.name)
            generation++
            inputs.clear()
            c.setCallback(callback(generation), handler)
            c.configure(format, s, null, 0)
            c.start()
            codec = c
            nalLength = p.nalUnitHeaderLength.coerceIn(1, 4)
            waitingForKeyframe = true
            Log.i(TAG, "video: configured ${size.width}x${size.height} on ${choice.name}${if (choice.lowLatency) ", low latency" else ""}")
        } catch (e: Exception) {
            // IOException, IllegalArgumentException, IllegalStateException, MediaCodec.CodecException.
            Log.w(TAG, "video: the decoder did not start: ${e.message}")
            c?.release()
            codec = null
        }
    }

    /** Under lock. */
    private fun release() {
        val c = codec ?: return
        codec = null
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
        }

        override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                c.releaseOutputBuffer(index, true)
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

    /** A hardware HEVC decoder that takes [format], else any that does, else any at all. */
    private fun decoderFor(format: MediaFormat): Choice? {
        val type = MediaFormat.MIMETYPE_VIDEO_HEVC
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(type, ignoreCase = true) }
        }
        val usable = all.filter { info -> runCatching { info.getCapabilitiesForType(type).isFormatSupported(format) }.getOrDefault(false) }
        val pick = usable.firstOrNull { it.isHardwareAccelerated } ?: usable.firstOrNull() ?: all.firstOrNull() ?: return null
        val lowLatency = Build.VERSION.SDK_INT >= 30 &&
            pick.getCapabilitiesForType(type).isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
        return Choice(pick.name, lowLatency)
    }

    companion object {
        private const val INPUT_WAIT_MS = 100L
    }
}
