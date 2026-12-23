package io.github.cuongnq93.vyu.protocol.input

import kotlin.math.hypot

/**
 * The relative trackpad's fingers as Mac pointer gestures (iOSClient/TrackpadView.swift: its tracker,
 * taps, long press and pan, in one state machine). The opposite of TouchGestures, where the pointer
 * goes where the finger is: here the pad says only how far fingers move, and the caller's cursor
 * (PadCursor) is where the pointer is.
 *
 * One finger moves nothing until it is past [trackSlopPx] from where it landed, then its whole travel
 * from touch-down at once, so none is lost to the slop, then each move's own. A finger that never went
 * past [tapSlopPx] clicks when it lifts before [longPressMs], and held that long it presses the button:
 * its moves drag until it lifts. A second finger stops a coast and the pointer; two fingers lifted
 * within [tapMaxMs] of the first touch, their centroid never past the tap slop, right-click; past it
 * they scroll, with the centroid's travel, and the first to lift ends the scroll with the speed for the
 * coast, after which the stroke does nothing until every finger is up. iOS lets one finger left after
 * a scroll move the pointer; here it waits, so a scroll's lift never nudges the pointer.
 *
 * Positions in pixels of the pad, times in milliseconds; the surface feeds events in and acts on what
 * comes back. iOS's press-and-hold is 0.45 s; [longPressMs] is the picture's (TouchGestures), so the
 * two surfaces of one screen hold alike.
 */
class TrackpadGestures(
    private val trackSlopPx: Float,
    private val tapSlopPx: Float,
    private val longPressMs: Long = TouchGestures.LONG_PRESS_MS,
    private val tapMaxMs: Long = TAP_MAX_MS,
) {
    sealed interface Action {
        /** The pointer moves by ([dx], [dy]) pixels of the pad; with the button down between [DragStart] and [DragEnd]. */
        data class Move(val dx: Float, val dy: Float) : Action

        data object Click : Action

        data object RightClick : Action

        /** The left button goes down and stays down. */
        data object DragStart : Action

        data object DragEnd : Action

        data object ScrollStart : Action

        /** The fingers' centroid moved ([dx], [dy]) pixels of the pad. */
        data class ScrollBy(val dx: Float, val dy: Float) : Action

        /** [vx], [vy]: pixels per second at the lift; zero when the fingers had stopped, or for a cancel. */
        data class ScrollEnd(val vx: Float, val vy: Float) : Action

        /** Two fingers rest on the pad: a coast still going ends, as on a Mac's trackpad. One finger never ends it: that is the pointer. */
        data object StopCoast : Action
    }

    private enum class Mode { IDLE, ONE, DRAG, TWO, SCROLL, SPENT }

    private class Sample(val t: Long, var x: Float, var y: Float)

    private var mode = Mode.IDLE
    private val points = LinkedHashMap<Long, FloatArray>()
    private var startAt = 0L
    private var fingerId = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f

    /** The finger is past the track slop: its moves move the pointer. */
    private var live = false

    /** The finger went past the tap slop: no click and no press-and-hold from this stroke. */
    private var wandered = false
    private var maxFingers = 0
    private var twoStartX = 0f
    private var twoStartY = 0f
    private var centroidX = 0f
    private var centroidY = 0f
    private val samples = ArrayDeque<Sample>()

    /** Fingers on the pad; 0 before a stroke's first, so the caller knows when a stroke starts. */
    val fingers: Int get() = points.size

    fun down(id: Long, x: Float, y: Float, t: Long): List<Action> {
        points[id] = floatArrayOf(x, y)
        maxFingers = maxOf(maxFingers, points.size)
        return when (mode) {
            Mode.IDLE -> {
                mode = Mode.ONE
                fingerId = id
                downX = x
                downY = y
                lastX = x
                lastY = y
                live = false
                wandered = false
                startAt = t
                emptyList()
            }
            Mode.ONE -> {
                mode = Mode.TWO
                centroid()
                twoStartX = centroidX
                twoStartY = centroidY
                samples.clear()
                samples.addLast(Sample(t, centroidX, centroidY))
                listOf(Action.StopCoast)
            }
            Mode.TWO, Mode.SCROLL -> {
                rebase()
                emptyList()
            }
            Mode.DRAG, Mode.SPENT -> emptyList()
        }
    }

    fun move(id: Long, x: Float, y: Float, t: Long): List<Action> {
        val p = points[id] ?: return emptyList()
        val out = ArrayList(tick(t))
        p[0] = x
        p[1] = y
        when (mode) {
            Mode.ONE, Mode.DRAG -> if (id == fingerId) out.addAll(track(x, y))
            Mode.TWO -> {
                centroid()
                sample(t)
                if (hypot(centroidX - twoStartX, centroidY - twoStartY) > tapSlopPx) {
                    if (points.size >= 2) {
                        mode = Mode.SCROLL
                        out.add(Action.ScrollStart)
                        out.add(Action.ScrollBy(centroidX - twoStartX, centroidY - twoStartY))
                    } else {
                        // One finger left of two: no scroll, and no right click either.
                        mode = Mode.SPENT
                    }
                }
            }
            Mode.SCROLL -> {
                val oldX = centroidX
                val oldY = centroidY
                centroid()
                sample(t)
                val dx = centroidX - oldX
                val dy = centroidY - oldY
                if (dx != 0f || dy != 0f) out.add(Action.ScrollBy(dx, dy))
            }
            Mode.IDLE, Mode.SPENT -> Unit
        }
        return out
    }

    fun up(id: Long, x: Float, y: Float, t: Long): List<Action> {
        if (id !in points) return emptyList()
        val out = ArrayList(tick(t))
        points.remove(id)
        when (mode) {
            Mode.ONE -> {
                if (hypot(x - downX, y - downY) > tapSlopPx) wandered = true
                mode = Mode.SPENT
                if (!wandered) out.add(Action.Click)
            }
            Mode.DRAG -> if (id == fingerId) {
                mode = Mode.SPENT
                out.add(Action.DragEnd)
            }
            Mode.TWO -> when {
                t - startAt > tapMaxMs -> mode = Mode.SPENT
                points.isEmpty() -> {
                    mode = Mode.SPENT
                    if (maxFingers == 2) out.add(Action.RightClick)
                }
                else -> rebase()
            }
            Mode.SCROLL -> if (points.size < 2) {
                val (vx, vy) = velocity(t)
                mode = Mode.SPENT
                out.add(Action.ScrollEnd(vx, vy))
            } else {
                rebase()
            }
            Mode.IDLE, Mode.SPENT -> Unit
        }
        if (points.isEmpty()) {
            mode = Mode.IDLE
            samples.clear()
            maxFingers = 0
        }
        return out
    }

    /** The touch was taken away (a system gesture, the pad gone): ends a drag or a scroll, with no coast. */
    fun cancel(): List<Action> {
        val out = when (mode) {
            Mode.DRAG -> listOf(Action.DragEnd)
            Mode.SCROLL -> listOf(Action.ScrollEnd(0f, 0f))
            else -> emptyList()
        }
        points.clear()
        samples.clear()
        maxFingers = 0
        mode = Mode.IDLE
        return out
    }

    /** When [tick] is due if no event comes first: the press-and-hold's moment, while one finger stays within the tap slop. */
    fun deadline(): Long? = if (mode == Mode.ONE && !wandered) startAt + longPressMs else null

    /** The press-and-hold, once its moment has come; move and up call it first, so an event that arrives late still finds the button down. */
    fun tick(t: Long): List<Action> {
        if (mode != Mode.ONE || wandered || t < startAt + longPressMs) return emptyList()
        mode = Mode.DRAG
        return listOf(Action.DragStart)
    }

    /** The one finger's motion: nothing within the track slop, then the travel since the last move it turned into motion. */
    private fun track(x: Float, y: Float): List<Action> {
        val travel = hypot(x - downX, y - downY)
        if (travel > tapSlopPx) wandered = true
        if (!live) {
            if (travel <= trackSlopPx) return emptyList()
            live = true
        }
        val dx = x - lastX
        val dy = y - lastY
        lastX = x
        lastY = y
        return if (dx == 0f && dy == 0f) emptyList() else listOf(Action.Move(dx, dy))
    }

    private fun centroid() {
        var sx = 0f
        var sy = 0f
        for (p in points.values) {
            sx += p[0]
            sy += p[1]
        }
        centroidX = sx / points.size
        centroidY = sy / points.size
    }

    /** The fingers changed: the centroid jumps, and where the two landed and the recent samples move with it, so no travel and no speed come of it. */
    private fun rebase() {
        val oldX = centroidX
        val oldY = centroidY
        centroid()
        val ox = centroidX - oldX
        val oy = centroidY - oldY
        twoStartX += ox
        twoStartY += oy
        for (s in samples) {
            s.x += ox
            s.y += oy
        }
    }

    private fun sample(t: Long) {
        samples.addLast(Sample(t, centroidX, centroidY))
        while (samples.size > 1 && samples.first().t < t - TouchGestures.VELOCITY_WINDOW_MS) samples.removeFirst()
    }

    /** The centroid's speed over the last [TouchGestures.VELOCITY_WINDOW_MS]; zero once it has been still for [TouchGestures.STILL_MS]. */
    private fun velocity(t: Long): Pair<Float, Float> {
        val last = samples.lastOrNull() ?: return 0f to 0f
        if (t - last.t > TouchGestures.STILL_MS) return 0f to 0f
        val first = samples.firstOrNull { it.t >= t - TouchGestures.VELOCITY_WINDOW_MS } ?: return 0f to 0f
        val dt = (last.t - first.t) / 1000f
        if (dt <= 0f) return 0f to 0f
        return (last.x - first.x) / dt to (last.y - first.y) / dt
    }

    companion object {
        /** How long two fingers may rest for a right click: a tap, not a pause. */
        const val TAP_MAX_MS = 300L
    }
}
