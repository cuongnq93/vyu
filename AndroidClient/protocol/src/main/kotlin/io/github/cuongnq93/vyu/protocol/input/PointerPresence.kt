package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.MacPointer
import io.github.cuongnq93.vyu.protocol.video.FrameMapping
import kotlin.math.abs

/** Where the pointer sprite's tip goes: a fraction of the frame (FrameMapping's space). */
data class PointerSprite(val x: Double, val y: Double)

/**
 * Where a trackpad stroke carries on from, and how many times the pointer was taken from this
 * device or moved on by the Mac, or another device, so far ([PointerFeedState.reseeds]):
 * [PadCursor] compares the count with the one it last saw.
 */
data class PadAnchor(val anchor: FrameMapping.Fraction?, val reseeds: Int)

/**
 * The pointer on the device (iOSClient/PointerPresence.swift; docs/pointer-visibility-plan.md §7).
 * One sprite shows the Mac's pointer while the Mac (its own mouse, an app warping it) or another
 * device moved it last, where kind 26 says it is; and this device's own only in a layout with the
 * on-screen trackpad, after the trackpad drew it:
 *
 *     Who moved the pointer last              Layout          The sprite
 *     the Mac, or another device              any             the Mac's pointer while it is over the stream
 *     this device, the on-screen trackpad     with the pad    this device's own
 *     this device, the on-screen trackpad     landscape bar   hidden
 *     this device, a finger on the picture,   any             hidden
 *       typing
 *
 * Nothing shows while nothing streams. Left out of iOS's: the Pencil's row and the trackpad's
 * linger (both off by default there), and a hand-over's carry-over (a session moving to another
 * connection, which Android never does).
 */
object PointerPresence {
    /** Who moved the pointer last: this device, or the Mac or another device. */
    enum class Control { HERE, ELSEWHERE }

    /** How close two positions are to be one: the trackpad sends its cursor's own numbers, so this only absorbs rounding. */
    const val SAME = 1e-6

    /**
     * Where the sprite's tip goes, or null to hide it. [portrait]: the layout has the on-screen
     * trackpad (StreamClient.setPortraitPointer). [own]: this device's own pointer, which only the
     * trackpad writes.
     */
    fun sprite(
        control: Control,
        mac: FrameMapping.Fraction?,
        macInside: Boolean,
        own: FrameMapping.Fraction?,
        portrait: Boolean,
        streaming: Boolean,
    ): PointerSprite? {
        if (!streaming) return null
        val p = when (control) {
            Control.ELSEWHERE -> if (macInside) mac else null
            Control.HERE -> if (portrait) own else null
        }
        return p?.let { PointerSprite(it.x, it.y) }
    }

    /**
     * §3.3: a report (kind 26) counts only if the Mac had read every input this device sent on the
     * session (`seen` at least [sentOnSession]; null counts as 0). Otherwise the Mac built it before
     * it read this device's latest input. Android sends each input as it comes, holding no move back
     * to coalesce, so iOS's `movePending` is always false here.
     */
    fun isFresh(seen: Int?, sentOnSession: Int): Boolean = (seen ?: 0) >= sentOnSession

    /**
     * Where a report puts the Mac's pointer (MacPointer.position in Pointer.swift): x and y when
     * `inside` is true and both are there and finite; null off the stream, or for a payload that
     * says less than it should.
     */
    fun position(report: MacPointer): FrameMapping.Fraction? {
        if (report.inside != true) return null
        val x = report.x ?: return null
        val y = report.y ?: return null
        if (!x.isFinite() || !y.isFinite()) return null
        return FrameMapping.Fraction(x, y)
    }

    /**
     * This device's own pointer after it sent [input]. On iOS each surface says what drew its input;
     * here every input goes through StreamClient.sendInput and only the trackpad writes an own
     * pointer (setOwnPointer), so the input itself tells:
     * - a pointer event or a scroll at [own] is the trackpad's: it stays;
     * - one that brings the pointer here ([came]) at the Mac's shown position is the trackpad going
     *   on from the Mac's arrow (a click, a scroll or a drag after PadCursor.catchUp, which writes
     *   no own pointer first): the arrow stays there, as this device's;
     * - any other position is a finger on the picture: none;
     * - a key keeps what shows (iOS's ownForKeyRow): while this device had the pointer its own stays,
     *   and one that brings the pointer here makes the Mac's arrow this device's own where it is
     *   (none while it is off the stream), so the pad's cursor from before the Mac took over does
     *   not come back where the pointer no longer is;
     * - typed text hides it, as typing does on iOS.
     * [mac] and [macInside] are the feed's, which an input never changes.
     */
    fun ownAfter(
        input: PointerFeedState.Sent,
        own: FrameMapping.Fraction?,
        came: Boolean,
        mac: FrameMapping.Fraction?,
        macInside: Boolean,
    ): FrameMapping.Fraction? {
        val shownMac = if (macInside) mac else null
        return when (input) {
            is PointerFeedState.Sent.Pointer -> positional(input.at, own, came, shownMac)
            is PointerFeedState.Sent.Scroll -> positional(input.at, own, came, shownMac)
            PointerFeedState.Sent.Key -> if (came) shownMac else own
            PointerFeedState.Sent.Text -> null
        }
    }

    private fun positional(at: FrameMapping.Fraction, own: FrameMapping.Fraction?, came: Boolean, shownMac: FrameMapping.Fraction?): FrameMapping.Fraction? = when {
        own != null && same(at, own) -> own
        came && shownMac != null && same(at, shownMac) -> at
        else -> null
    }

    private fun same(a: FrameMapping.Fraction, b: FrameMapping.Fraction) = abs(a.x - b.x) <= SAME && abs(a.y - b.y) <= SAME
}

/**
 * Who moved the pointer last as this device knows it, and where the Mac's is (iOS's
 * PointerFeedState without the hand-over's carry-over). This device's own input (every kind 8 it
 * sends) makes it [PointerPresence.Control.HERE]; a fresh report from the Mac (kind 26) makes it
 * ELSEWHERE, with where the Mac's pointer is. The anchor, where a trackpad stroke carries on from,
 * is the newer of this device's last pointer event and the Mac's last position over the stream.
 * [reseeds] counts the reports after which the pad carries on from the anchor ([PadCursor]): each
 * that took the pointer from this device, and each that moved the anchor while the Mac, or another
 * device, had it. It only grows. Not thread-safe: the app keeps it on the main thread, where its
 * input is sent and counted.
 */
class PointerFeedState {
    /** What this device sent, as the feed needs it: a pointer event's position (the anchor), a scroll's, a key, typed text. */
    sealed interface Sent {
        data class Pointer(val at: FrameMapping.Fraction) : Sent
        data class Scroll(val at: FrameMapping.Fraction) : Sent
        data object Key : Sent
        data object Text : Sent
    }

    /** What became of a report. */
    sealed interface Report {
        /** Built before the Mac read this device's latest input: dropped. */
        data object Stale : Report

        /**
         * The Mac's, or another device's, news: the pointer is elsewhere. [tookOver] when it was this
         * device's; [changed] when anything the sprite follows changed.
         */
        data class News(val tookOver: Boolean, val changed: Boolean) : Report
    }

    var control = PointerPresence.Control.ELSEWHERE
        private set
    var mac: FrameMapping.Fraction? = null
        private set
    var macInside = false
        private set
    var anchor: FrameMapping.Fraction? = null
        private set
    var reseeds = 0
        private set

    /** Every input this device sends. True when the pointer came here with it. */
    fun sent(input: Sent): Boolean {
        val came = control != PointerPresence.Control.HERE
        control = PointerPresence.Control.HERE
        if (input is Sent.Pointer) anchor = input.at
        return came
    }

    /**
     * A report (kind 26): [position] is where the Mac's pointer is over the stream
     * (PointerPresence.position), null when it is off it; [seen] is the report's, [sentOnSession]
     * the input messages this session has sent. Judged by freshness; news takes the pointer. News
     * that takes it from this device, or moves the anchor, is a re-seed for the pad: a finger that
     * landed while the Mac had the pointer, and rests while the Mac's mouse moves it on, carries on
     * from where it went (iOS's review, 2026-09-27). The Mac never reports to the device moving the
     * pointer, and a report built before it read this device's input is stale, so news always means
     * someone else moved it.
     */
    fun report(position: FrameMapping.Fraction?, seen: Int?, sentOnSession: Int): Report {
        if (!PointerPresence.isFresh(seen, sentOnSession)) return Report.Stale
        val tookOver = control == PointerPresence.Control.HERE
        val before = Triple(control, mac, macInside)
        val anchorBefore = anchor
        control = PointerPresence.Control.ELSEWHERE
        macInside = position != null
        if (position != null) {
            mac = position
            anchor = position
        }
        if (tookOver || anchor != anchorBefore) reseeds++
        return Report.News(tookOver, before != Triple(control, mac, macInside))
    }

    /**
     * The session ended: the Mac has the pointer, nowhere yet, with no anchor. [reseeds] stays: a pad
     * that saw an older count never takes the next session's for its own.
     */
    fun reset() {
        control = PointerPresence.Control.ELSEWHERE
        mac = null
        macInside = false
        anchor = null
    }
}

/**
 * The trackpad's virtual cursor (iOS's PadCursor), a fraction of the frame clamped to 0…1, and the
 * feed's re-seeds it last saw. A stroke's first finger carries on from the anchor ([adopt]). A
 * move, a click, a scroll or a drag first catches up ([catchUp]): when the Mac or another device
 * took the pointer, or moved it on, since the pad last looked, it carries on from the anchor too, so
 * a finger resting on the pad while the Mac's mouse moved the pointer goes on from the Mac's pointer
 * instead of pulling it back to where the finger stopped or landed. The pad's moves are absolute,
 * so its first after either lands at the anchor plus the finger's travel: a still Mac pointer does
 * not jump.
 */
class PadCursor {
    var cursor = FrameMapping.Fraction(0.5, 0.5)
        private set
    var reseedsSeen = 0
        private set

    /** A stroke's first finger: from the anchor when there is one. */
    fun adopt(anchor: FrameMapping.Fraction?, reseeds: Int) {
        if (anchor != null) cursor = clamped(anchor)
        reseedsSeen = reseeds
    }

    fun adopt(a: PadAnchor) = adopt(a.anchor, a.reseeds)

    /** Before a move, a click, a scroll or a drag reads the cursor: from the anchor when the pointer was taken, or moved on, since the pad last looked. */
    fun catchUp(anchor: FrameMapping.Fraction?, reseeds: Int) {
        if (reseeds == reseedsSeen) return
        adopt(anchor, reseeds)
    }

    fun catchUp(a: PadAnchor) = catchUp(a.anchor, a.reseeds)

    /** A finger's travel, as fractions of the frame; the cursor stops at the edges. */
    fun move(dx: Double, dy: Double) {
        cursor = clamped(FrameMapping.Fraction(cursor.x + dx, cursor.y + dy))
    }

    companion object {
        fun clamped(p: FrameMapping.Fraction) = FrameMapping.Fraction(p.x.coerceIn(0.0, 1.0), p.y.coerceIn(0.0, 1.0))
    }
}
