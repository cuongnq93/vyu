package io.github.cuongnq93.vyu.android.input

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import io.github.cuongnq93.vyu.protocol.input.ScrollMomentum
import io.github.cuongnq93.vyu.protocol.input.TouchGestures
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.PointerAction
import io.github.cuongnq93.vyu.protocol.model.ScrollPhase
import io.github.cuongnq93.vyu.protocol.video.FrameMapping

/**
 * Direct touch on the picture, to the Mac (spec §10): TouchGestures decides what the fingers do,
 * FrameMapping where on the frame, ScrollMomentum the coast after a flick. Main thread.
 */
class TouchSender(
    private val send: (List<InputEvent>) -> Unit,
    density: Float,
    private val haptic: () -> Unit,
) {
    val gestures = TouchGestures(slopPx = SLOP_DP * density)
    private val momentum = ScrollMomentum(minimumSpeed = 150f * density, stopBelow = 0.3f * density)

    /** Where the picture is in the touch surface; null before there is one. */
    var rect: FrameMapping.Rect? = null

    private var coastAt: FrameMapping.Fraction? = null

    val coasting: Boolean get() = momentum.running

    /** A finger came down: a coast still going ends first, so the Mac sees its end before anything new. */
    fun touched() = endCoast()

    fun act(actions: List<TouchGestures.Action>) {
        for (a in actions) act(a)
    }

    private fun act(a: TouchGestures.Action) {
        val r = rect ?: return
        when (a) {
            // A tap or a long press on the black bars clicks nothing.
            is TouchGestures.Action.Tap -> FrameMapping.toFrame(a.x, a.y, r, clamp = false)?.let { f ->
                send(listOf(pointer(PointerAction.MOVE, f), pointer(PointerAction.LEFT_DOWN, f), pointer(PointerAction.LEFT_UP, f)))
            }
            is TouchGestures.Action.LongPress -> FrameMapping.toFrame(a.x, a.y, r, clamp = false)?.let { f ->
                haptic()
                send(listOf(pointer(PointerAction.MOVE, f), pointer(PointerAction.RIGHT_DOWN, f), pointer(PointerAction.RIGHT_UP, f)))
            }
            // A drag keeps going past the picture's edge, held at it.
            is TouchGestures.Action.DragStart -> at(a.x, a.y, r).let { f -> send(listOf(pointer(PointerAction.MOVE, f), pointer(PointerAction.LEFT_DOWN, f))) }
            is TouchGestures.Action.DragMove -> send(listOf(pointer(PointerAction.MOVE, at(a.x, a.y, r))))
            is TouchGestures.Action.DragEnd -> at(a.x, a.y, r).let { f -> send(listOf(pointer(PointerAction.MOVE, f), pointer(PointerAction.LEFT_UP, f))) }
            is TouchGestures.Action.ScrollStart -> {
                endCoast()
                val f = at(a.x, a.y, r)
                send(listOf(InputEvent.ScrollGesture(ScrollPhase.BEGAN, f.x, f.y)))
            }
            // Natural scrolling: the content follows the fingers, a fraction of the frame.
            is TouchGestures.Action.ScrollBy -> {
                val f = at(a.x, a.y, r)
                send(listOf(InputEvent.Scroll(f.x, f.y, (a.dx / r.width).toDouble(), (a.dy / r.height).toDouble())))
            }
            is TouchGestures.Action.ScrollEnd -> {
                val f = at(a.x, a.y, r)
                send(listOf(InputEvent.ScrollGesture(ScrollPhase.ENDED, f.x, f.y)))
                startCoast(a.vx, a.vy, f)
            }
        }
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

    private fun startCoast(vx: Float, vy: Float, at: FrameMapping.Fraction) {
        val first = momentum.start(vx, vy) ?: return
        coastAt = at
        send(listOf(InputEvent.ScrollGesture(ScrollPhase.MOMENTUM_BEGAN, at.x, at.y)))
        coastStep(first)
    }

    private fun coastStep(s: ScrollMomentum.Step) {
        val r = rect ?: return
        val at = coastAt ?: return
        if (s.dx == 0f && s.dy == 0f) return
        send(listOf(InputEvent.Scroll(at.x, at.y, (s.dx / r.width).toDouble(), (s.dy / r.height).toDouble())))
    }

    private fun endCoast() {
        if (momentum.stop()) coastEnded()
    }

    private fun coastEnded() {
        val at = coastAt ?: return
        coastAt = null
        send(listOf(InputEvent.ScrollGesture(ScrollPhase.MOMENTUM_ENDED, at.x, at.y)))
    }

    private fun at(x: Float, y: Float, r: FrameMapping.Rect): FrameMapping.Fraction = FrameMapping.toFrame(x, y, r, clamp = true)!!

    private fun pointer(action: PointerAction, f: FrameMapping.Fraction) = InputEvent.Pointer(action, f.x, f.y)

    companion object {
        /** How far a finger moves before a press becomes a drag (spec §10). */
        const val SLOP_DP = 8f
    }
}

/** The picture's touch surface: every pointer event to [sender]'s gestures, and the long press's timer. [coast] runs a coast's frames. */
fun Modifier.macTouch(sender: TouchSender, coast: () -> Unit): Modifier = pointerInput(sender) {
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
                    // An up that arrives already consumed is Compose's synthetic ACTION_CANCEL (the system took the touch): never a tap or a coast.
                    val taken = c.isConsumed
                    when {
                        c.changedToDownIgnoreConsumed() -> {
                            sender.touched()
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
        sender.act(sender.gestures.cancel())
        sender.touched() // ends a coast still running, so the Mac's momentum phase closes
    }
}
