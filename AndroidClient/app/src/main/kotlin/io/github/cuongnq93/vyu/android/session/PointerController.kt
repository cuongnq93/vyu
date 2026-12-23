package io.github.cuongnq93.vyu.android.session

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.input.PadAnchor
import io.github.cuongnq93.vyu.protocol.input.PointerFeedState
import io.github.cuongnq93.vyu.protocol.input.PointerPresence
import io.github.cuongnq93.vyu.protocol.input.PointerSprite
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.MacPointer
import io.github.cuongnq93.vyu.protocol.policy.ImageLimits
import io.github.cuongnq93.vyu.protocol.video.FrameMapping
import io.github.cuongnq93.vyu.protocol.wire.CursorShapeBlob
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Mac's cursor (kind 14): its image, and its hotspot and size in the Mac's points, which the
 * sprite draws 1:1 in dp (iOS draws them 1:1 in points).
 */
data class CursorShapeUi(val image: ImageBitmap, val hotspotX: Float, val hotspotY: Float, val width: Float, val height: Float) {
    companion object {
        /** Kind 14's payload as an image; null for one that does not decode or is too large (ImageLimits). It decodes a PNG: the reader thread calls it, never main. */
        fun decode(payload: ByteArray): CursorShapeUi? {
            val shape = CursorShapeBlob.decode(payload) ?: return null
            val finite = shape.hotspotX.isFinite() && shape.hotspotY.isFinite() && shape.width.isFinite() && shape.height.isFinite()
            if (!finite || !(shape.width > 0f && shape.height > 0f)) return null
            val image = MacImages.decode(shape.png, ImageLimits.Kind.CURSOR)?.asImageBitmap() ?: return null
            return CursorShapeUi(image, shape.hotspotX, shape.hotspotY, shape.width, shape.height)
        }
    }
}

/**
 * The pointer sprite's state (spec §10; iOSClient/PointerPresence.swift and iOS StreamClient's
 * pointer section): who moved the Mac's pointer last as this device knows it ([PointerFeedState]),
 * this device's own pointer (the trackpad's), the layout and whether anything streams, and from them
 * [pointer], what the sprite shows. Main thread: StreamClient calls it from sendInput, where every
 * input is sent and counted, and with the kinds 14 and 26 it posts there, so a report is judged
 * against the count as it stands when it is judged.
 */
class PointerController {
    private val feed = PointerFeedState()
    private var own: FrameMapping.Fraction? = null
    private var portrait = false
    private var streaming = false

    // The log's pointer lines: the session's first report and each takeover, one stale line a second at most, the first shape.
    private var heard = false
    private var staleLoggedAt: Long? = null
    private var shapeLogged = false

    private val _pointer = MutableStateFlow<PointerSprite?>(null)

    /** Where the sprite's tip goes, a fraction of the frame, or null to hide it. */
    val pointer: StateFlow<PointerSprite?> = _pointer.asStateFlow()

    private val _cursorShape = MutableStateFlow<CursorShapeUi?>(null)

    /** The Mac's cursor, or null for the built-in arrow. */
    val cursorShape: StateFlow<CursorShapeUi?> = _cursorShape.asStateFlow()

    /** Every input this device sent: the pointer is this device's, and its own pointer follows PointerPresence.ownAfter. */
    fun onSent(events: List<InputEvent>) {
        for (e in events) {
            val input = when (e) {
                is InputEvent.Pointer -> PointerFeedState.Sent.Pointer(FrameMapping.Fraction(e.x, e.y))
                is InputEvent.Scroll -> PointerFeedState.Sent.Scroll(FrameMapping.Fraction(e.x, e.y))
                is InputEvent.ScrollGesture -> PointerFeedState.Sent.Scroll(FrameMapping.Fraction(e.x, e.y))
                is InputEvent.Key -> PointerFeedState.Sent.Key
                is InputEvent.Text -> PointerFeedState.Sent.Text
            }
            val came = feed.sent(input)
            own = PointerPresence.ownAfter(input, own, came, feed.mac, feed.macInside)
            if (came) Log.i(TAG, "pointer: this device has it")
        }
        render()
    }

    /**
     * Kind 26. [sentOnSession]: the input messages this session has sent (LiveSession.inputsSent),
     * read when the report is judged, not when it arrived: input sent between the two would
     * otherwise make a report the Mac built before reading it look fresh.
     */
    fun onMacPointer(report: MacPointer, sentOnSession: Int) {
        val position = PointerPresence.position(report)
        when (val r = feed.report(position, report.seen, sentOnSession)) {
            PointerFeedState.Report.Stale -> {
                val now = SystemClock.elapsedRealtime()
                val last = staleLoggedAt
                if (last == null || now - last >= 1_000) {
                    staleLoggedAt = now
                    Log.i(TAG, "pointer: ignored a position the Mac sent before reading this device's input (seen ${report.seen ?: 0}, sent $sentOnSession)")
                }
            }
            is PointerFeedState.Report.News -> {
                // Once per takeover, and the session's first report: not per position.
                if (r.tookOver || !heard) {
                    Log.i(
                        TAG,
                        position?.let { String.format(Locale.ROOT, "pointer: the Mac has it at %.4f,%.4f", it.x, it.y) }
                            ?: "pointer: the Mac has it, off the stream",
                    )
                }
                heard = true
                if (r.changed) render()
            }
        }
    }

    /** Kind 14, decoded on the reader thread ([CursorShapeUi.decode]). */
    fun onCursorShape(shape: CursorShapeUi) {
        _cursorShape.value = shape
        if (!shapeLogged) {
            shapeLogged = true
            Log.i(
                TAG,
                "pointer: the Mac's cursor is ${shape.width.roundToInt()}×${shape.height.roundToInt()} pt, " +
                    "hotspot ${shape.hotspotX.roundToInt()},${shape.hotspotY.roundToInt()}",
            )
        }
    }

    /** The layout has the on-screen trackpad: only there does this device's own pointer show. A turn keeps it, hidden in the landscape bar. */
    fun setPortrait(portrait: Boolean) {
        if (this.portrait == portrait) return
        this.portrait = portrait
        render()
    }

    /** Something streams (the window list's `active`): nothing shows while nothing does. */
    fun setStreaming(streaming: Boolean) {
        if (this.streaming == streaming) return
        this.streaming = streaming
        render()
    }

    /** The trackpad's cursor: this device's own pointer, until a finger on the picture or typing ([onSent]). */
    fun setOwn(x: Double, y: Double) {
        own = FrameMapping.Fraction(x, y)
        render()
    }

    fun anchor(): PadAnchor = PadAnchor(feed.anchor, feed.reseeds)

    /** The session ended: the Mac has the pointer, nowhere yet, until this device's first input in the next (iOS's Q6). The layout stays. */
    fun reset() {
        feed.reset()
        own = null
        streaming = false
        heard = false
        staleLoggedAt = null
        shapeLogged = false
        _cursorShape.value = null
        render()
    }

    private fun render() {
        _pointer.value = PointerPresence.sprite(feed.control, feed.mac, feed.macInside, own, portrait, streaming)
    }
}
