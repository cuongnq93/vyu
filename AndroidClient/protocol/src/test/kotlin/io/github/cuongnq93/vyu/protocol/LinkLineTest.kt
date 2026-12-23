package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.AwayQuality
import io.github.cuongnq93.vyu.protocol.model.LinkReport
import io.github.cuongnq93.vyu.protocol.policy.LinkCopy
import io.github.cuongnq93.vyu.protocol.policy.LinkLine
import io.github.cuongnq93.vyu.protocol.policy.StreamLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOSClient/AwayCopy.swift's streamLine and LinkLine, ported. */
class LinkLineTest {
    private val behind = LinkReport(state = LinkReport.BEHIND, withheldPerSecond = 30, bitrate = 40_000_000, suggestedBitrate = 15_000_000)

    @Test fun keepingUpIsNoLine() {
        assertNull(LinkCopy.streamLine(null, null))
        assertNull(LinkCopy.streamLine(behind.copy(state = "fine"), null))
        assertNull(LinkCopy.streamLine(behind.copy(state = LinkReport.STALLED), null))
    }

    @Test fun behindWithASuggestionNamesTheQuality() = assertEquals(StreamLine.CantKeepUp("Pro"), LinkCopy.streamLine(behind, null))

    @Test fun nothingLowerToOffer() = assertEquals(StreamLine.TooSlow, LinkCopy.streamLine(behind.copy(suggestedBitrate = null), null))

    @Test fun aMacKeepingTheHomeQualityIsTooSlowEvenWithASuggestion() {
        val away = AwayQuality(
            homeBitrate = 40_000_000, homeCaptureScale = 2.0, awayBitrate = 4_000_000, awayCaptureScale = 1.0,
            thisConnectionAway = true, awayRunning = false,
        )
        assertEquals(StreamLine.TooSlow, LinkCopy.streamLine(behind, away))
        assertEquals(StreamLine.CantKeepUp("Pro"), LinkCopy.streamLine(behind, away.copy(awayRunning = true)))
    }

    @Test fun qualityNames() {
        assertEquals("Balanced", LinkCopy.qualityName(15_000_000))
        assertEquals("8.5 Mbps", LinkCopy.qualityName(8_500_000))
        assertEquals("12 Mbps", LinkCopy.qualityName(12_000_000))
    }

    @Test fun theLineShowsAtOnceAndIsAnnouncedOnce() {
        val line = LinkLine<String>()
        assertEquals("x", line.update("x", allowed = true, now = 0.0))
        assertTrue(line.visible)
        assertNull(line.update("x", allowed = true, now = 1.0))
    }

    @Test fun itLingersTwoSecondsAfterTheReportClears() {
        val line = LinkLine<String>()
        line.update("x", true, 0.0)
        line.update(null, true, 10.0)
        assertTrue(line.visible)
        assertEquals(12.0, line.recheckAt!!, 1e-9)
        line.update(null, true, 11.9)
        assertTrue(line.visible)
        line.update(null, true, 12.0)
        assertFalse(line.visible)
        assertNull(line.text)
    }

    @Test fun aReportThatClearsUnderAPanelEndsItsSpellAtOnce() {
        val line = LinkLine<String>()
        line.update("x", true, 0.0)
        line.update(null, false, 1.0)
        assertNull(line.text)
        // The panel closes: nothing comes back, nothing is spoken.
        assertNull(line.update(null, true, 1.5))
        assertFalse(line.visible)
    }

    @Test fun aNewSpellIsAnnouncedAgain() {
        val line = LinkLine<String>()
        line.update("x", true, 0.0)
        line.update(null, true, 1.0)
        line.update(null, true, 3.0)
        assertEquals("x", line.update("x", true, 4.0))
    }

    @Test fun hiddenWhileSomethingIsOpenOverTheStream() {
        val line = LinkLine<String>()
        assertNull(line.update("x", allowed = false, now = 0.0))
        assertFalse(line.visible)
        assertEquals("x", line.update("x", allowed = true, now = 1.0))
    }
}
