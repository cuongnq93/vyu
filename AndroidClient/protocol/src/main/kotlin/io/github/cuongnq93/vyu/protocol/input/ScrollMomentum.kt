package io.github.cuongnq93.vyu.protocol.input

import kotlin.math.hypot
import kotlin.math.pow

/**
 * The coast after a flicked scroll (iOSClient's ScrollMomentum): macOS adds momentum below the point
 * where injected events enter, so the device makes its own. One step per screen frame, starting at
 * the lift-off velocity and decaying by 0.96 per 1/60 s, until a step would move less than
 * [stopBelow]. Units are the caller's (pixels): [minimumSpeed] per second and [stopBelow] per tick.
 */
class ScrollMomentum(private val minimumSpeed: Float, private val stopBelow: Float) {
    data class Step(val dx: Float, val dy: Float)

    var running = false
        private set
    private var vx = 0f
    private var vy = 0f

    /** Starts a coast if ([vx], [vy]) per second is a flick: its first step, at once. Null for a placement. */
    fun start(vx: Float, vy: Float): Step? {
        stop()
        if (hypot(vx, vy) <= minimumSpeed) return null
        this.vx = vx
        this.vy = vy
        running = true
        return Step((vx / TICK_RATE).toFloat(), (vy / TICK_RATE).toFloat())
    }

    /** The next step, [dtSeconds] after the last (a stall counts as [MAX_STEP]); null once the coast is over. */
    fun step(dtSeconds: Double): Step? {
        if (!running) return null
        val dt = dtSeconds.coerceIn(0.0, MAX_STEP)
        if (dt <= 0.0) return Step(0f, 0f)
        val decay = DECAY_PER_TICK.pow(dt * TICK_RATE).toFloat()
        vx *= decay
        vy *= decay
        if (hypot(vx, vy) / TICK_RATE < stopBelow) {
            running = false
            return null
        }
        return Step((vx * dt).toFloat(), (vy * dt).toFloat())
    }

    /** Ends a coast; whether one was going (its end is then the caller's to send). */
    fun stop(): Boolean {
        val was = running
        running = false
        return was
    }

    companion object {
        const val TICK_RATE = 60.0
        const val DECAY_PER_TICK = 0.96
        const val MAX_STEP = 0.1
    }
}
