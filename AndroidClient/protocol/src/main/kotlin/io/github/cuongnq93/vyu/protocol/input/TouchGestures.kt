package io.github.cuongnq93.vyu.protocol.input

import kotlin.math.hypot

/**
 * Direct touch on the picture as Mac pointer gestures (spec §10): a tap clicks; one finger moving
 * past the slop drags; a finger held still for [longPressMs] right-clicks; two fingers scroll, and
 * their lift carries a velocity for the coast. Positions in pixels of the touch surface, times in
 * milliseconds; the surface feeds events in and acts on what comes back.
 */
class TouchGestures(private val slopPx: Float, private val longPressMs: Long = LONG_PRESS_MS) {
    sealed interface Action {
        data class Tap(val x: Float, val y: Float) : Action
        data class LongPress(val x: Float, val y: Float) : Action
        data class DragStart(val x: Float, val y: Float) : Action
        data class DragMove(val x: Float, val y: Float) : Action
        data class DragEnd(val x: Float, val y: Float) : Action
        data class ScrollStart(val x: Float, val y: Float) : Action
        data class ScrollBy(val x: Float, val y: Float, val dx: Float, val dy: Float) : Action

        /** [vx], [vy]: pixels per second at the lift; zero when the fingers had stopped, or for a cancel. */
        data class ScrollEnd(val x: Float, val y: Float, val vx: Float, val vy: Float) : Action
    }

    private enum class Mode { IDLE, PENDING, DRAG, SCROLL, SPENT }

    private class Sample(val t: Long, var x: Float, var y: Float)

    private var mode = Mode.IDLE
    private val points = LinkedHashMap<Long, FloatArray>()
    private var startX = 0f
    private var startY = 0f
    private var startAt = 0L
    private var dragId = 0L
    private var centroidX = 0f
    private var centroidY = 0f
    private val samples = ArrayDeque<Sample>()

    fun down(id: Long, x: Float, y: Float, t: Long): List<Action> {
        points[id] = floatArrayOf(x, y)
        return when (mode) {
            Mode.IDLE -> {
                mode = Mode.PENDING
                startX = x
                startY = y
                startAt = t
                dragId = id
                emptyList()
            }
            Mode.PENDING -> {
                mode = Mode.SCROLL
                centroid()
                samples.clear()
                samples.addLast(Sample(t, centroidX, centroidY))
                listOf(Action.ScrollStart(centroidX, centroidY))
            }
            Mode.SCROLL -> {
                rebase()
                emptyList()
            }
            Mode.DRAG, Mode.SPENT -> emptyList()
        }
    }

    fun move(id: Long, x: Float, y: Float, t: Long): List<Action> {
        val p = points[id] ?: return emptyList()
        p[0] = x
        p[1] = y
        return when (mode) {
            Mode.PENDING -> if (hypot(x - startX, y - startY) > slopPx) {
                mode = Mode.DRAG
                listOf(Action.DragStart(startX, startY), Action.DragMove(x, y))
            } else {
                emptyList()
            }
            Mode.DRAG -> if (id == dragId) listOf(Action.DragMove(x, y)) else emptyList()
            Mode.SCROLL -> scrolled(t)
            Mode.IDLE, Mode.SPENT -> emptyList()
        }
    }

    fun up(id: Long, x: Float, y: Float, t: Long): List<Action> {
        if (points.remove(id) == null) return emptyList()
        val out: List<Action> = when (mode) {
            Mode.PENDING -> {
                mode = Mode.SPENT
                listOf(Action.Tap(startX, startY))
            }
            Mode.DRAG -> if (id == dragId) {
                mode = Mode.SPENT
                listOf(Action.DragEnd(x, y))
            } else {
                emptyList()
            }
            Mode.SCROLL -> if (points.isEmpty()) {
                val (vx, vy) = velocity(t)
                mode = Mode.SPENT
                listOf(Action.ScrollEnd(centroidX, centroidY, vx, vy))
            } else {
                rebase()
                emptyList()
            }
            Mode.IDLE, Mode.SPENT -> emptyList()
        }
        if (points.isEmpty()) {
            mode = Mode.IDLE
            samples.clear()
        }
        return out
    }

    /** The touch was taken away (a system gesture, the surface gone): ends a drag or a scroll, with no coast. */
    fun cancel(): List<Action> {
        val out = when (mode) {
            Mode.DRAG -> {
                val p = points[dragId]
                listOf(Action.DragEnd(p?.get(0) ?: startX, p?.get(1) ?: startY))
            }
            Mode.SCROLL -> listOf(Action.ScrollEnd(centroidX, centroidY, 0f, 0f))
            else -> emptyList()
        }
        points.clear()
        samples.clear()
        mode = Mode.IDLE
        return out
    }

    /** When [tick] is due if no event comes first: the long press's moment, while one finger waits. */
    fun deadline(): Long? = if (mode == Mode.PENDING) startAt + longPressMs else null

    fun tick(t: Long): List<Action> {
        if (mode != Mode.PENDING || t < startAt + longPressMs) return emptyList()
        mode = Mode.SPENT
        return listOf(Action.LongPress(startX, startY))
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

    /** The fingers changed: the centroid jumps, and the recent samples move with it, so no scroll and no speed come of it. */
    private fun rebase() {
        val oldX = centroidX
        val oldY = centroidY
        centroid()
        val ox = centroidX - oldX
        val oy = centroidY - oldY
        for (s in samples) {
            s.x += ox
            s.y += oy
        }
    }

    private fun scrolled(t: Long): List<Action> {
        val oldX = centroidX
        val oldY = centroidY
        centroid()
        samples.addLast(Sample(t, centroidX, centroidY))
        while (samples.size > 1 && samples.first().t < t - VELOCITY_WINDOW_MS) samples.removeFirst()
        val dx = centroidX - oldX
        val dy = centroidY - oldY
        return if (dx == 0f && dy == 0f) emptyList() else listOf(Action.ScrollBy(centroidX, centroidY, dx, dy))
    }

    private fun velocity(t: Long): Pair<Float, Float> {
        val last = samples.lastOrNull() ?: return 0f to 0f
        if (t - last.t > STILL_MS) return 0f to 0f
        val first = samples.firstOrNull { it.t >= t - VELOCITY_WINDOW_MS } ?: return 0f to 0f
        val dt = (last.t - first.t) / 1000f
        if (dt <= 0f) return 0f to 0f
        return (last.x - first.x) / dt to (last.y - first.y) / dt
    }

    companion object {
        const val LONG_PRESS_MS = 500L
        const val VELOCITY_WINDOW_MS = 100L
        const val STILL_MS = 50L
    }
}
