package io.github.cuongnq93.vyu.protocol.client

import io.github.cuongnq93.vyu.protocol.model.ClientStats
import kotlin.math.roundToInt

/** One second of what this device saw (iOSClient's LinkStats): frames, their age, round trips. Thread-safe. */
class LinkWindow {
    private val ages = ArrayList<Double>()
    private val rtts = ArrayList<Double>()
    private var frames = 0

    @Synchronized
    fun frame(ageMs: Double) {
        frames++ // every frame counts toward fps, as iOS's frameCounter does
        // A non-finite age is no sample; clocks that disagree make ages negative, which read as 0
        // so -1 stays free for "no frame this second" (iOS StreamClient's handle(.frame)).
        if (ageMs.isFinite()) ages.add(ageMs.coerceIn(0.0, SAMPLE_CEILING_MS))
    }

    @Synchronized
    fun roundTrip(ms: Int) {
        rtts.add(ms.toDouble())
    }

    /** Ends the window, [elapsedSeconds] after the last one ended, and starts the next. */
    @Synchronized
    fun close(elapsedSeconds: Double): LinkSecond {
        val fps = if (elapsedSeconds > 0) (frames / elapsedSeconds).roundToInt() else frames
        val second = LinkSecond(fps, median(ages), max(ages), median(rtts), max(rtts))
        ages.clear()
        rtts.clear()
        frames = 0
        return second
    }

    /** iOS's MedianMax: an even count averages the two middle samples; whole ms, half up. */
    private fun median(values: List<Double>): Int {
        if (values.isEmpty()) return -1
        val sorted = values.sorted()
        val mid = sorted.size / 2
        val m = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
        return Math.round(m).toInt()
    }

    private fun max(values: List<Double>): Int = if (values.isEmpty()) -1 else Math.round(values.max()).toInt()

    private companion object {
        const val SAMPLE_CEILING_MS = 86_400_000.0
    }
}

/** A second's figures; -1 where that second had no sample. */
data class LinkSecond(val fps: Int, val frameAgeMs: Int, val frameAgeMaxMs: Int, val rttMs: Int, val rttMaxMs: Int) {
    fun stats(device: String) = ClientStats(fps, frameAgeMs, rttMs, device, frameAgeMaxMs, rttMaxMs)
}
