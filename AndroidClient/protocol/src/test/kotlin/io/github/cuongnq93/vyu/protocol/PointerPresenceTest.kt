package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.PadAnchor
import io.github.cuongnq93.vyu.protocol.input.PadCursor
import io.github.cuongnq93.vyu.protocol.input.PointerFeedState
import io.github.cuongnq93.vyu.protocol.input.PointerFeedState.Report
import io.github.cuongnq93.vyu.protocol.input.PointerFeedState.Sent
import io.github.cuongnq93.vyu.protocol.input.PointerPresence
import io.github.cuongnq93.vyu.protocol.input.PointerPresence.Control
import io.github.cuongnq93.vyu.protocol.input.PointerSprite
import io.github.cuongnq93.vyu.protocol.model.MacPointer
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.video.FrameMapping.Fraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS's Tests/checks/pointer-presence, without the Pencil, the linger and a hand-over's carry-over (Android has none of them). */
class PointerPresenceTest {
    private fun f(x: Double, y: Double) = Fraction(x, y)
    private fun s(p: Fraction) = PointerSprite(p.x, p.y)
    private val macAt = f(0.40, 0.30)
    private val ownAt = f(0.62, 0.55)

    private fun sprite(
        control: Control,
        mac: Fraction? = null,
        inside: Boolean = false,
        own: Fraction? = null,
        portrait: Boolean,
        streaming: Boolean = true,
    ) = PointerPresence.sprite(control, mac, inside, own, portrait, streaming)

    /** The feed's fields, to tell a report that changed nothing. */
    private fun PointerFeedState.fields() = listOf(control, mac, macInside, anchor, reseeds)

    @Test fun theMacsPointerShowsWhileItIsOverTheStreamInEveryLayout() {
        for (portrait in listOf(false, true)) {
            for (own in listOf(ownAt, null)) {
                assertEquals("over the stream (portrait $portrait, own $own)", s(macAt), sprite(Control.ELSEWHERE, macAt, true, own, portrait))
                assertNull("off the stream (portrait $portrait, own $own)", sprite(Control.ELSEWHERE, macAt, false, own, portrait))
            }
            assertNull("no position yet", sprite(Control.ELSEWHERE, null, true, portrait = portrait))
        }
    }

    @Test fun thisDevicesOwnPointerShowsOnlyInALayoutWithTheTrackpad() {
        assertEquals(s(ownAt), sprite(Control.HERE, own = ownAt, portrait = true))
        assertNull("the landscape bar: hidden", sprite(Control.HERE, own = ownAt, portrait = false))
        assertEquals("its own, never the Mac's last position", s(ownAt), sprite(Control.HERE, macAt, true, ownAt, portrait = true))
        assertNull(sprite(Control.HERE, macAt, true, ownAt, portrait = false))
        for (portrait in listOf(false, true)) {
            assertNull("a finger on the picture or typing: none (portrait $portrait)", sprite(Control.HERE, macAt, true, null, portrait))
        }
        // A turn: the trackpad's arrow goes in the landscape bar and comes back; the Mac's stays.
        assertEquals(s(macAt), sprite(Control.ELSEWHERE, macAt, true, ownAt, portrait = false))
    }

    @Test fun nothingShowsWhileNothingStreams() {
        for (portrait in listOf(false, true)) {
            for (control in Control.entries) {
                assertNull("$control, portrait $portrait", sprite(control, macAt, true, ownAt, portrait, streaming = false))
            }
        }
    }

    @Test fun aReportCountsOnlyOnceTheMacHadReadEveryInput() {
        assertFalse("seen 41 against 42 sent", PointerPresence.isFresh(41, 42))
        assertTrue(PointerPresence.isFresh(42, 42))
        assertTrue(PointerPresence.isFresh(43, 42))
        assertTrue("null against 0", PointerPresence.isFresh(null, 0))
        assertFalse("null against 1", PointerPresence.isFresh(null, 1))
        assertFalse("a negative seen", PointerPresence.isFresh(-1, 0))
    }

    @Test fun aReportsPositionNeedsInsideAndBothNumbers() {
        assertEquals(f(0.4213, 0.1873), PointerPresence.position(MacPointer(0.4213, 0.1873, true, 12)))
        assertNull(PointerPresence.position(MacPointer(inside = false, seen = 12)))
        assertNull("no inside counts as false", PointerPresence.position(MacPointer(0.4, 0.2, null, 0)))
        assertNull(PointerPresence.position(MacPointer(null, 0.2, true)))
        assertNull(PointerPresence.position(MacPointer(Double.NaN, 0.2, true)))
        assertNull(PointerPresence.position(MacPointer(0.4, Double.POSITIVE_INFINITY, true)))
        // The two payloads Pointer.swift names, and an empty one.
        val over = WireJson.decode<MacPointer>("""{"inside":true,"seen":12,"x":0.4213,"y":0.1873}""".toByteArray())!!
        assertEquals(f(0.4213, 0.1873), PointerPresence.position(over))
        val off = WireJson.decode<MacPointer>("""{"inside":false,"seen":12}""".toByteArray())!!
        assertEquals(12, off.seen)
        assertNull(PointerPresence.position(off))
        assertNull(PointerPresence.position(WireJson.decode<MacPointer>("{}".toByteArray())!!))
    }

    @Test fun theFeedFollowsThisDevicesInputAndTheMacsNews() {
        val feed = PointerFeedState()
        assertEquals("a new feed: the Mac's, nothing known", listOf(Control.ELSEWHERE, null, false, null, 0), feed.fields())
        assertTrue("the first input brings the pointer here", feed.sent(Sent.Pointer(f(0.1, 0.2))))
        assertEquals(Control.HERE, feed.control)
        assertEquals(f(0.1, 0.2), feed.anchor)
        assertFalse("the next input: no change of hands", feed.sent(Sent.Pointer(f(0.11, 0.2))))
        assertFalse(feed.sent(Sent.Key))
        assertFalse(feed.sent(Sent.Text))
        assertFalse(feed.sent(Sent.Scroll(f(0.3, 0.3))))
        assertEquals("a key, text or a scroll leave the anchor", f(0.11, 0.2), feed.anchor)
        // The Mac's news takes it.
        assertEquals(Report.News(tookOver = true, changed = true), feed.report(f(0.5, 0.5), 5, 5))
        assertEquals(listOf(Control.ELSEWHERE, f(0.5, 0.5), true, f(0.5, 0.5), 1), feed.fields())
        assertEquals("the Mac's pointer moving: a re-seed, no takeover", Report.News(tookOver = false, changed = true), feed.report(f(0.6, 0.5), 5, 5))
        assertEquals(2, feed.reseeds)
        assertEquals("the same place again", Report.News(tookOver = false, changed = false), feed.report(f(0.6, 0.5), 5, 5))
        assertEquals(2, feed.reseeds)
        assertEquals("off the stream", Report.News(tookOver = false, changed = true), feed.report(null, 5, 5))
        assertEquals("the last position and the anchor stay", listOf(Control.ELSEWHERE, f(0.6, 0.5), false, f(0.6, 0.5), 2), feed.fields())
        // A report the Mac built before reading this device's input changes nothing.
        feed.sent(Sent.Pointer(f(0.2, 0.2)))
        val before = feed.fields()
        assertEquals(Report.Stale, feed.report(f(0.9, 0.9), 5, 6))
        assertEquals(before, feed.fields())
        assertEquals("once the Mac has read it all", Report.News(tookOver = true, changed = true), feed.report(f(0.9, 0.9), 6, 6))
        assertEquals(3, feed.reseeds)
    }

    @Test fun theAnchorIsTheNewerOfThisDevicesLastPointerEventAndTheMacsPosition() {
        val feed = PointerFeedState()
        feed.sent(Sent.Pointer(f(0.1, 0.1)))
        feed.report(f(0.2, 0.2), 1, 1)
        assertEquals("the Mac's after this device's", f(0.2, 0.2), feed.anchor)
        feed.sent(Sent.Pointer(f(0.3, 0.3)))
        assertEquals("this device's after the Mac's", f(0.3, 0.3), feed.anchor)
        feed.sent(Sent.Scroll(f(0.4, 0.4)))
        feed.sent(Sent.Key)
        assertEquals("a scroll or a key leave it", f(0.3, 0.3), feed.anchor)
        feed.report(null, 4, 4)
        assertEquals("a report off the stream leaves it", f(0.3, 0.3), feed.anchor)
        feed.report(f(0.5, 0.5), 3, 4)
        assertEquals("a stale report leaves it", f(0.3, 0.3), feed.anchor)
    }

    @Test fun reseedsCountWhatTookThePointerOrMovedItOn() {
        val feed = PointerFeedState()
        feed.report(f(0.2, 0.2), 0, 0)
        assertEquals("the session's first report moves the anchor", 1, feed.reseeds)
        feed.report(f(0.3, 0.2), 0, 0)
        assertEquals("the Mac moving it on while it has it", 2, feed.reseeds)
        feed.report(f(0.3, 0.2), 0, 0)
        feed.report(null, 0, 0)
        assertEquals("the same place again, or off the stream while the Mac has it", 2, feed.reseeds)
        feed.sent(Sent.Pointer(f(0.4, 0.4)))
        feed.sent(Sent.Scroll(f(0.6, 0.6)))
        feed.sent(Sent.Key)
        assertEquals("this device's own input", 2, feed.reseeds)
        feed.report(null, 3, 3)
        assertEquals("a report off the stream that takes the pointer", 3, feed.reseeds)
        assertEquals(f(0.4, 0.4), feed.anchor)
        feed.sent(Sent.Text)
        assertEquals(Report.Stale, feed.report(f(0.5, 0.5), 3, 4))
        assertEquals("a stale report: none, and it takes nothing", 3, feed.reseeds)
        assertEquals(Control.HERE, feed.control)
    }

    @Test fun theSessionsEndForgetsAllButTheReseeds() {
        val feed = PointerFeedState()
        feed.sent(Sent.Pointer(f(0.1, 0.1)))
        feed.report(f(0.2, 0.2), 1, 1)
        feed.reset()
        assertEquals("the Mac's, nothing known, re-seeds only grow", listOf(Control.ELSEWHERE, null, false, null, 1), feed.fields())
    }

    @Test fun theTrackpadsOwnPointerStaysAFingersGoes() {
        // The trackpad's events carry its cursor: what setOwnPointer wrote stays.
        assertEquals(ownAt, PointerPresence.ownAfter(Sent.Pointer(ownAt), ownAt, false, macAt, true))
        assertEquals(ownAt, PointerPresence.ownAfter(Sent.Scroll(ownAt), ownAt, false, macAt, true))
        assertEquals("within SAME", ownAt, PointerPresence.ownAfter(Sent.Pointer(f(0.62 + 5e-7, 0.55)), ownAt, false, macAt, true))
        // A finger on the picture: none.
        assertNull(PointerPresence.ownAfter(Sent.Pointer(f(0.62 + 1e-5, 0.55)), ownAt, false, macAt, true))
        assertNull(PointerPresence.ownAfter(Sent.Scroll(f(0.1, 0.1)), ownAt, false, macAt, true))
        assertNull(PointerPresence.ownAfter(Sent.Pointer(f(0.1, 0.1)), null, true, macAt, true))
        // The trackpad carrying on from the Mac's arrow (a click after PadCursor.catchUp): the arrow stays where it clicks.
        assertEquals(macAt, PointerPresence.ownAfter(Sent.Pointer(macAt), ownAt, true, macAt, true))
        assertNull("not while this device had the pointer", PointerPresence.ownAfter(Sent.Pointer(macAt), ownAt, false, macAt, true))
        assertNull("not where the Mac's arrow does not show", PointerPresence.ownAfter(Sent.Pointer(macAt), ownAt, true, macAt, false))
    }

    @Test fun aKeyKeepsWhatShowsAndTypingHidesIt() {
        assertEquals("the Mac's arrow becomes this device's own", macAt, PointerPresence.ownAfter(Sent.Key, ownAt, true, macAt, true))
        assertNull("off the stream: none, not the pad's old cursor", PointerPresence.ownAfter(Sent.Key, ownAt, true, macAt, false))
        assertNull("inside but no position", PointerPresence.ownAfter(Sent.Key, ownAt, true, null, true))
        assertEquals("this device had it: its own stays", ownAt, PointerPresence.ownAfter(Sent.Key, ownAt, false, macAt, true))
        assertNull(PointerPresence.ownAfter(Sent.Key, null, false, macAt, true))
        assertNull(PointerPresence.ownAfter(Sent.Text, ownAt, false, macAt, true))
        assertNull(PointerPresence.ownAfter(Sent.Text, ownAt, true, macAt, true))
    }

    @Test fun thePadsCursorCarriesOnFromTheAnchor() {
        val pad = PadCursor()
        assertEquals("it starts in the middle", f(0.5, 0.5), pad.cursor)
        assertEquals(0, pad.reseedsSeen)
        pad.adopt(null, 3)
        assertEquals("no anchor: the cursor stays", f(0.5, 0.5), pad.cursor)
        assertEquals("…and the count is seen", 3, pad.reseedsSeen)
        pad.adopt(PadAnchor(f(0.2, 0.9), 3))
        assertEquals(f(0.2, 0.9), pad.cursor)
        pad.adopt(f(1.4, -0.2), 3)
        assertEquals("an anchor out of range is clamped", f(1.0, 0.0), pad.cursor)
        pad.move(-0.25, 0.5)
        assertEquals(f(0.75, 0.5), pad.cursor)
        pad.move(2.0, -2.0)
        assertEquals("pushed past the edges: parked there", f(1.0, 0.0), pad.cursor)
        pad.catchUp(f(0.1, 0.1), 3)
        assertEquals("no re-seed since the pad last looked", f(1.0, 0.0), pad.cursor)
        pad.catchUp(PadAnchor(f(0.1, 0.1), 4))
        assertEquals("the Mac took over, or moved it on: from the anchor", f(0.1, 0.1), pad.cursor)
        assertEquals(4, pad.reseedsSeen)
        pad.move(0.05, 0.0)
        pad.catchUp(f(0.1, 0.1), 4)
        assertEquals("once: the next move goes on from there", 0.15, pad.cursor.x, 1e-12)
        pad.catchUp(null, 5)
        assertEquals("a re-seed with no anchor leaves the cursor", 0.15, pad.cursor.x, 1e-12)
        assertEquals(5, pad.reseedsSeen)
    }

    /** The plan's rows as a session: the feed, the sprite and the pad together, as StreamClient and the trackpad drive them. */
    @Test fun aSession() {
        val feed = PointerFeedState()
        val pad = PadCursor()
        var own: Fraction? = null
        var portrait = true
        var streaming = true
        var sent = 0
        fun shown() = PointerPresence.sprite(feed.control, feed.mac, feed.macInside, own, portrait, streaming)
        fun send(input: Sent) {
            sent++
            val came = feed.sent(input)
            own = PointerPresence.ownAfter(input, own, came, feed.mac, feed.macInside)
        }
        fun anchor() = PadAnchor(feed.anchor, feed.reseeds)
        // Connect: the Mac reports its pointer, and its arrow shows.
        feed.report(f(0.40, 0.30), 0, sent)
        assertEquals(PointerSprite(0.40, 0.30), shown())
        // A stroke starts where the Mac's arrow is; its first move lands there plus the travel.
        pad.adopt(anchor())
        pad.catchUp(anchor())
        pad.move(0.01, 0.0)
        own = pad.cursor // setOwnPointer, then the move goes out
        send(Sent.Pointer(pad.cursor))
        assertEquals(0.41, shown()!!.x, 1e-12)
        assertEquals(0.30, shown()!!.y, 0.0)
        // A report the Mac built before reading that move: stale, the pad's arrow stays.
        assertEquals(Report.Stale, feed.report(f(0.40, 0.30), 0, sent))
        assertEquals(s(pad.cursor), shown())
        // The finger rests; the Mac's mouse moves: the arrow jumps to it.
        feed.report(f(0.70, 0.60), sent, sent)
        assertEquals(PointerSprite(0.70, 0.60), shown())
        // The resting finger moves again: the pad goes on from the Mac's pointer, no jump back.
        pad.catchUp(anchor())
        pad.move(0.01, 0.01)
        assertEquals(0.71, pad.cursor.x, 1e-12)
        assertEquals(0.61, pad.cursor.y, 1e-12)
        own = pad.cursor
        send(Sent.Pointer(pad.cursor))
        assertEquals(s(pad.cursor), shown())
        // The Mac moves it on, then a click on the pad with no move first: the arrow stays where it clicks.
        feed.report(f(0.20, 0.80), sent, sent)
        pad.catchUp(anchor())
        send(Sent.Pointer(pad.cursor))
        send(Sent.Pointer(pad.cursor))
        assertEquals(PointerSprite(0.20, 0.80), shown())
        // The landscape bar: the pad's arrow goes; the Mac's mouse: its arrow shows there too.
        portrait = false
        assertNull(shown())
        feed.report(f(0.2, 0.2), sent, sent)
        assertEquals(PointerSprite(0.2, 0.2), shown())
        // A tap on the picture: this device's again, and hidden, upright too.
        repeat(3) { send(Sent.Pointer(f(0.5, 0.5))) }
        assertNull(shown())
        portrait = true
        assertNull(shown())
        // A key while the Mac's arrow shows keeps it there, as this device's own.
        feed.report(f(0.3, 0.3), sent, sent)
        send(Sent.Key)
        send(Sent.Key)
        assertEquals(Control.HERE, feed.control)
        assertEquals(PointerSprite(0.3, 0.3), shown())
        // Typing hides it.
        send(Sent.Text)
        assertNull(shown())
        // Nothing streams any more: nothing shows.
        feed.report(f(0.4, 0.4), sent, sent)
        streaming = false
        assertNull(shown())
    }

    /** iOS's review case (2026-09-27): a finger lands while the Mac has the pointer and rests while the Mac's mouse moves it on. */
    @Test fun aRestingFingerCarriesOnFromWhereTheMacMovedThePointer() {
        val feed = PointerFeedState()
        val pad = PadCursor()
        feed.report(f(0.20, 0.20), 0, 0)
        pad.adopt(PadAnchor(feed.anchor, feed.reseeds))
        assertEquals("the finger lands where the Mac's arrow is", f(0.20, 0.20), pad.cursor)
        feed.report(f(0.70, 0.70), 0, 0)
        pad.catchUp(PadAnchor(feed.anchor, feed.reseeds))
        pad.move(0.0184, 0.0)
        assertEquals("its first move goes on from where the Mac moved it", 0.7184, pad.cursor.x, 1e-12)
        assertEquals(0.70, pad.cursor.y, 0.0)
        // Another device drives on while this one's finger rests: its reports re-seed the same way.
        val other = PointerFeedState()
        val pad2 = PadCursor()
        other.sent(Sent.Pointer(f(0.5, 0.5)))
        other.report(f(0.40, 0.40), 1, 1)
        pad2.adopt(PadAnchor(other.anchor, other.reseeds))
        for (i in 1..10) other.report(f(0.40 + 0.01 * i, 0.40), 1, 1)
        pad2.catchUp(PadAnchor(other.anchor, other.reseeds))
        assertEquals(0.50, pad2.cursor.x, 1e-12)
        assertEquals(0.40, pad2.cursor.y, 0.0)
    }
}
