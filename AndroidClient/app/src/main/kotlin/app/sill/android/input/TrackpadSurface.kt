package app.sill.android.input

import android.os.SystemClock
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import app.sill.protocol.input.KeyChord
import app.sill.protocol.input.PadAnchor
import app.sill.protocol.input.PadCursor
import app.sill.protocol.input.ScrollMomentum
import app.sill.protocol.input.TrackpadGestures
import app.sill.protocol.model.InputEvent
import app.sill.protocol.model.PointerAction
import app.sill.protocol.model.ScrollPhase
import app.sill.protocol.video.FrameMapping

/**
 * The relative trackpad, to the Mac (iOSClient/TrackpadView.swift's TrackpadSurface): TrackpadGestures
 * decides what the fingers do, the cursor (PadCursor) is where the pointer is, since a relative pad
 * has to remember it, and ScrollMomentum makes the coast after a flick. The wire stays absolute: every
 * event goes at the cursor, a fraction of the frame. Main thread.
 *
 * The cursor carries on from [anchor] (the Mac's arrow, or where this device last put the pointer): a
 * stroke's first finger adopts it, and every move, click, scroll and drag first catches up with it, so
 * after the Mac took the pointer under a resting finger the next move goes on from the Mac's pointer.
 * [setPointer] draws this device's own arrow at the cursor before each event goes out, the feedback
 * the finger waits for.
 */
class TrackpadSender(
    private val send: (List<InputEvent>) -> Unit,
    private val setPointer: (Double, Double) -> Unit,
    private val anchor: () -> PadAnchor,
    density: Float,
    private val haptic: (Int) -> Unit,
) {
    val gestures = TrackpadGestures(trackSlopPx = TRACK_SLOP_DP * density, tapSlopPx = TAP_SLOP_DP * density)
    private val momentum = ScrollMomentum(minimumSpeed = 150f * density, stopBelow = 0.3f * density)
    private val pad = PadCursor()

    /** The pad's size in pixels; nothing goes out while either is 0. */
    var width = 0f
    var height = 0f

    /**
     * What the pad's vertical motion is measured against, in pixels; null is the pad's own height. A
     * phone's pad is far taller than the picture's shape, so its layout passes the pad's width ÷ 1.6: a
     * stroke then moves the pointer as far down as across on a 16:10 picture, and the extra height is
     * room, not a slower pointer. Pointer motion, scrolling and its coast all use it.
     */
    var verticalSpanPx: Float? = null

    /** Pointer speed (PointerSpeed.factor): multiplies the pointer's travel only; scrolling and its coast are unchanged. */
    var speed: Float = 1f

    /** The key row's latched modifiers, pressed around a click or a drag; the stream screen's. */
    var latched: () -> Long = { 0L }

    /** A click or a drag used the latch: the stream screen lets go of it. */
    var onLatchSpent: () -> Unit = {}

    private val span: Float get() = verticalSpanPx?.takeIf { it > 0f } ?: height

    /** The modifiers pressed down around the drag under way, so its end lets go of exactly those. */
    private var held = 0L
    private var coastAt: FrameMapping.Fraction? = null

    val coasting: Boolean get() = momentum.running

    /** A stroke's first finger: the cursor carries on from where the pointer is now. */
    fun strokeStarted() {
        val a = anchor()
        pad.adopt(a.anchor, a.reseeds)
    }

    fun act(actions: List<TrackpadGestures.Action>) {
        for (a in actions) act(a)
    }

    private fun act(a: TrackpadGestures.Action) {
        when (a) {
            // Motion needs the pad's size; an end never waits for it, so no button or scroll is left open.
            is TrackpadGestures.Action.Move -> if (width > 0f && span > 0f) {
                catchUp()
                pad.move(a.dx / width * TRAVEL * speed, a.dy / span * TRAVEL * speed)
                send(listOf(pointer(PointerAction.MOVE, here())))
            }
            TrackpadGestures.Action.Click -> click(PointerAction.LEFT_DOWN, PointerAction.LEFT_UP)
            TrackpadGestures.Action.RightClick -> click(PointerAction.RIGHT_DOWN, PointerAction.RIGHT_UP)
            TrackpadGestures.Action.DragStart -> {
                // design: haptic-drag, DRAG_START from API 34 and the long press's below it.
                haptic(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.DRAG_START else HapticFeedbackConstants.LONG_PRESS)
                catchUp()
                val f = here()
                held = latched()
                send(KeyChord.modifiersDown(held) + pointer(PointerAction.LEFT_DOWN, f))
            }
            TrackpadGestures.Action.DragEnd -> {
                haptic(HapticFeedbackConstants.VIRTUAL_KEY_RELEASE)
                catchUp()
                val f = here()
                send(listOf(pointer(PointerAction.LEFT_UP, f)) + KeyChord.modifiersUp(held))
                held = 0L
                spendLatch()
            }
            // A new scroll ends a coast still running first, so the Mac never has two scrolls open.
            TrackpadGestures.Action.ScrollStart -> {
                stopCoast()
                catchUp()
                val f = here()
                send(listOf(InputEvent.ScrollGesture(ScrollPhase.BEGAN, f.x, f.y)))
            }
            // Natural scrolling, as on the picture: fingers down, content down.
            is TrackpadGestures.Action.ScrollBy -> if (width > 0f && span > 0f) {
                catchUp()
                val f = pad.cursor
                send(listOf(InputEvent.Scroll(f.x, f.y, (a.dx / width).toDouble(), (a.dy / span).toDouble())))
            }
            is TrackpadGestures.Action.ScrollEnd -> {
                val f = pad.cursor
                send(listOf(InputEvent.ScrollGesture(ScrollPhase.ENDED, f.x, f.y)))
                startCoast(a.vx, a.vy, f)
            }
            TrackpadGestures.Action.StopCoast -> stopCoast()
        }
    }

    /**
     * A click carries no modifier (pointer events have nowhere to put one), so each latched modifier's
     * own key goes down before the button and up after it: a ⌘-click is exactly that on the Mac.
     */
    private fun click(down: PointerAction, up: PointerAction) {
        // haptic-click, and haptic-right-click for the two-finger tap.
        haptic(if (down == PointerAction.RIGHT_DOWN) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.VIRTUAL_KEY)
        catchUp()
        val f = here()
        val mods = latched()
        send(KeyChord.modifiersDown(mods) + pointer(down, f) + pointer(up, f) + KeyChord.modifiersUp(mods))
        spendLatch()
    }

    /** The latch is a one-shot: forgotten here at once, so a second click before the screen recomposes is a plain one. */
    private fun spendLatch() {
        onLatchSpent()
    }

    /** When the Mac or another device took the pointer, or moved it on, since the pad last looked: from the anchor. */
    private fun catchUp() {
        val a = anchor()
        pad.catchUp(a.anchor, a.reseeds)
    }

    /** The cursor, drawn as this device's pointer before the event at it goes out. */
    private fun here(): FrameMapping.Fraction {
        val f = pad.cursor
        setPointer(f.x, f.y)
        return f
    }

    /** One screen frame of the coast, [dtSeconds] after the last; false once it is over. */
    fun step(dtSeconds: Double): Boolean {
        if (!momentum.running) return false
        val s = momentum.step(dtSeconds)
        if (s == null) {
            coastEnded()
            return false
        }
        coastStep(s)
        return true
    }

    /** Ends a coast still running, with its end to the Mac: two fingers on the pad, a new scroll, the pad leaving the screen. */
    fun stopCoast() {
        if (momentum.stop()) coastEnded()
    }

    /** The coast stays where the scroll ended, whatever the pointer does: the Mac sends a gesture, momentum included, to the view it began in. */
    private fun startCoast(vx: Float, vy: Float, at: FrameMapping.Fraction) {
        val first = momentum.start(vx, vy) ?: return
        coastAt = at
        send(listOf(InputEvent.ScrollGesture(ScrollPhase.MOMENTUM_BEGAN, at.x, at.y)))
        coastStep(first)
    }

    private fun coastStep(s: ScrollMomentum.Step) {
        val at = coastAt ?: return
        if (width <= 0f || span <= 0f || (s.dx == 0f && s.dy == 0f)) return
        send(listOf(InputEvent.Scroll(at.x, at.y, (s.dx / width).toDouble(), (s.dy / span).toDouble())))
    }

    private fun coastEnded() {
        val at = coastAt ?: return
        coastAt = null
        send(listOf(InputEvent.ScrollGesture(ScrollPhase.MOMENTUM_ENDED, at.x, at.y)))
    }

    private fun pointer(action: PointerAction, f: FrameMapping.Fraction) = InputEvent.Pointer(action, f.x, f.y)

    companion object {
        /** How far a finger travels from where it landed before the pointer follows: enough that a clean tap clicks without nudging it. */
        const val TRACK_SLOP_DP = 2f

        /** How far a finger may travel and still click or press and hold (UIKit's tap and long press allow about 10 pt). */
        const val TAP_SLOP_DP = 10f

        /**
         * How far the pointer travels for a full swipe across the pad, in frames: the device does not know
         * the Mac's size, so a real trackpad's acceleration is not there to copy; 1.25 reaches any corner
         * in one comfortable stroke (iOS's).
         */
        const val TRAVEL = 1.25
    }
}

/**
 * The pad's touch surface: every pointer event to [sender]'s gestures, and the press-and-hold's timer
 * (the picture's macTouch loop). A down with no finger on the pad starts a stroke. [coast] runs a
 * coast's frames.
 */
fun Modifier.trackpadTouch(sender: TrackpadSender, coast: () -> Unit): Modifier = pointerInput(sender) {
    try {
        awaitPointerEventScope {
            while (true) {
                val deadline = sender.gestures.deadline()
                val event = if (deadline == null) {
                    awaitPointerEvent()
                } else {
                    val wait = deadline - SystemClock.uptimeMillis()
                    if (wait <= 0) null else withTimeoutOrNull(wait) { awaitPointerEvent() }
                }
                if (event == null) {
                    sender.act(sender.gestures.tick(deadline ?: SystemClock.uptimeMillis()))
                    continue
                }
                for (c in event.changes) {
                    val id = c.id.value
                    // An up that arrives already consumed is Compose's synthetic ACTION_CANCEL (the system took the touch).
                    val taken = c.isConsumed
                    when {
                        c.changedToDownIgnoreConsumed() -> {
                            if (sender.gestures.fingers == 0) sender.strokeStarted()
                            sender.act(sender.gestures.down(id, c.position.x, c.position.y, c.uptimeMillis))
                        }
                        c.changedToUpIgnoreConsumed() && taken -> sender.act(sender.gestures.cancel())
                        c.changedToUpIgnoreConsumed() -> sender.act(sender.gestures.up(id, c.position.x, c.position.y, c.uptimeMillis))
                        c.pressed && c.positionChanged() -> sender.act(sender.gestures.move(id, c.position.x, c.position.y, c.uptimeMillis))
                    }
                    c.consume()
                }
                if (sender.coasting) coast()
            }
        }
    } finally {
        // The pad left the screen (a rotation, another layout): a drag lets go of the button, a coast ends.
        sender.act(sender.gestures.cancel())
        sender.stopCoast()
    }
}
