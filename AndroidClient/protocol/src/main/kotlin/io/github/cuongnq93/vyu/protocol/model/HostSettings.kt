package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.Serializable

/** The five streaming settings as the Mac's menu shows them (HostSettings.swift). */
@Serializable
data class StreamSettings(
    val maxFPS: Int,
    /** Per 60 fps: a 120 fps stream gets twice as much. */
    val bitrate: Int,
    val captureScale: Double,
    val prioritizeSpeed: Boolean,
    val virtualDisplay: Boolean,
    val directWireless: Boolean? = null,
)

@Serializable
data class RunningStream(val width: Int, val height: Int, val fps: Int, val mbps: Int, val onVirtualDisplay: Boolean)

@Serializable
data class AwayQuality(
    val homeBitrate: Int,
    val homeCaptureScale: Double,
    val awayBitrate: Int,
    val awayCaptureScale: Double,
    val thisConnectionAway: Boolean,
    val awayRunning: Boolean,
)

/** Only while a link does not keep up. `state` is a string: one this build does not know reads as keeping up. */
@Serializable
data class LinkReport(
    val state: String,
    val withheldPerSecond: Int,
    val bitrate: Int,
    val carriedKbps: Int? = null,
    val suggestedBitrate: Int? = null,
    val suggestedCaptureScale: Double? = null,
) {
    val isBehind: Boolean get() = state == BEHIND

    companion object {
        const val BEHIND = "behind"
        const val STALLED = "stalled"
    }
}

/** Kind 16. */
@Serializable
data class HostSettingsState(
    val settings: StreamSettings,
    val persistent: Boolean,
    val virtualDisplayAvailable: Boolean,
    val virtualDisplayNote: String? = null,
    val softwareEncoder: Boolean,
    val stream: RunningStream? = null,
    val answering: Int? = null,
    val away: AwayQuality? = null,
    val link: LinkReport? = null,
)

/** Kind 17: only the fields one control changed, and a token increasing per process. */
@Serializable
data class HostSettingsChange(
    val token: Int? = null,
    val maxFPS: Int? = null,
    val bitrate: Int? = null,
    val captureScale: Double? = null,
    val prioritizeSpeed: Boolean? = null,
    val virtualDisplay: Boolean? = null,
    val directWireless: Boolean? = null,
)

/** Bitrate presets per 60 fps, ascending, as the Mac names them. */
enum class QualityPreset(val bitrate: Int, val title: String) {
    LOW(4_000_000, "Low"),
    EFFICIENT(8_000_000, "Efficient"),
    BALANCED(15_000_000, "Balanced"),
    HIGH(25_000_000, "High"),
    PRO(40_000_000, "Pro"),
    ULTRA(80_000_000, "Ultra"),
    EXTREME(150_000_000, "Extreme"),
}

/** What a device may pick: exactly the Mac menu's choices. */
object SettingsChoices {
    val MAX_FPS: List<Int> = listOf(60, 120)
    val CAPTURE_SCALE: List<Double> = listOf(2.0, 1.0)
    val BITRATE: List<Int> get() = QualityPreset.entries.map { it.bitrate }
}
