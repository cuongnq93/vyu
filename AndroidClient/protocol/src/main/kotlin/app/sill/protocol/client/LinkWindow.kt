package app.sill.protocol.client

import app.sill.protocol.model.ClientStats
import kotlin.math.roundToInt

/** One second of what this device saw (iOSClient's LinkStats): frames, their age, round trips. Thread-safe. */
class LinkWindow {
    private val ages = ArrayList<Int>()
    private val rtts = ArrayList<Int>()
    private var frames = 0

    @Synchronized
    fun frame(ageMs: Int) {
        frames++
        ages.add(ageMs)
    }

    @Synchronized
    fun roundTrip(ms: Int) {
        rtts.add(ms)
    }

    /** Ends the window, [elapsedSeconds] after the last one ended, and starts the next. */
    @Synchronized
    fun close(elapsedSeconds: Double): LinkSecond {
        val fps = if (elapsedSeconds > 0) (frames / elapsedSeconds).roundToInt() else frames
        val second = LinkSecond(fps, median(ages), ages.maxOrNull() ?: -1, median(rtts), rtts.maxOrNull() ?: -1)
        ages.clear()
        rtts.clear()
        frames = 0
        return second
    }

    private fun median(values: List<Int>): Int = if (values.isEmpty()) -1 else values.sorted()[values.size / 2]
}

/** A second's figures; -1 where that second had no sample. */
data class LinkSecond(val fps: Int, val frameAgeMs: Int, val frameAgeMaxMs: Int, val rttMs: Int, val rttMaxMs: Int) {
    fun stats(device: String) = ClientStats(fps, frameAgeMs, rttMs, device, frameAgeMaxMs, rttMaxMs)
}
