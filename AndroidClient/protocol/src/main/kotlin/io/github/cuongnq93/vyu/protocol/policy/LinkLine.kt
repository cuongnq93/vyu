package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.AwayQuality
import io.github.cuongnq93.vyu.protocol.model.LinkReport
import io.github.cuongnq93.vyu.protocol.model.QualityPreset
import java.util.Locale

/** The stream screen's line while the link is behind (iOSClient/AwayCopy.swift, streamLine): the app words it. */
sealed interface StreamLine {
    /** "The link can’t keep up with Pro. Lower it in Settings.": the panel offers something lower. */
    data class CantKeepUp(val quality: String) : StreamLine

    /** "The link to ‹Mac› can’t keep up.": nothing lower to pick, or the Mac keeps the home quality. */
    data object TooSlow : StreamLine
}

object LinkCopy {
    /** The line for the Mac's last report on this connection (kind 16's `link` and `away`); null while it keeps up. "stalled" is the Mac's own: a device never shows it. */
    fun streamLine(link: LinkReport?, away: AwayQuality?): StreamLine? {
        if (link == null || !link.isBehind) return null
        if (away != null && away.thisConnectionAway && !away.awayRunning) return StreamLine.TooSlow
        return if (link.suggestedBitrate != null) StreamLine.CantKeepUp(qualityName(link.bitrate)) else StreamLine.TooSlow
    }

    /** A preset's name for its bitrate, else "8.5 Mbps" (QualityPreset.name(forBitrate:) in HostSettings.swift). */
    fun qualityName(bitrate: Int): String =
        QualityPreset.entries.firstOrNull { it.bitrate == bitrate }?.title
            ?: (if (bitrate % 1_000_000 == 0) "${bitrate / 1_000_000}" else String.format(Locale.US, "%.1f", bitrate / 1_000_000.0)) + " Mbps"
}

/**
 * The line over time (iOSClient/AwayCopy.swift's LinkLine): it shows as soon as a report of behind
 * arrives while nothing is open over the stream ([update]'s allowed); it goes [LINGER] s after the
 * report clears, so a quick flip back does not flicker; TalkBack hears it once a spell, as it first
 * shows. A report that clears while something is open over the stream, or a lingering line something
 * covers, ends its spell at once, so closing the panel never brings up, or speaks, a report that has gone.
 */
class LinkLine<T> {
    var text: T? = null
        private set
    var visible = false
        private set
    private var clearedAt: Double? = null
    private var announced = false

    /** A report's line now (null: none), whether nothing is open over the stream, and the time in s. Returns the line to announce, once a spell. */
    fun update(report: T?, allowed: Boolean, now: Double): T? {
        if (report != null) {
            text = report
            clearedAt = null
        } else if (text != null) {
            val since = clearedAt ?: now
            clearedAt = since
            if (now >= since + LINGER || !allowed) {
                text = null
                clearedAt = null
                announced = false
            }
        }
        visible = text != null && allowed
        val t = text
        if (!visible || announced || t == null) return null
        announced = true
        return t
    }

    /** When to look again: the linger's end, while the line lingers. */
    val recheckAt: Double? get() = clearedAt?.let { it + LINGER }

    companion object {
        const val LINGER = 2.0
    }
}
