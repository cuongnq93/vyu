package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.StreamSettings
import io.github.cuongnq93.vyu.protocol.policy.HostSettingsLedger
import io.github.cuongnq93.vyu.protocol.policy.SettingsField
import io.github.cuongnq93.vyu.protocol.policy.adding
import io.github.cuongnq93.vyu.protocol.policy.appliedTo
import io.github.cuongnq93.vyu.protocol.policy.fields
import io.github.cuongnq93.vyu.protocol.policy.isEmpty
import io.github.cuongnq93.vyu.protocol.policy.only
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** HostSettingsLedger rule by rule (its doc comment; iOSClient/HostSettingsLedger.swift). */
class HostSettingsLedgerTest {
    private val mac = StreamSettings(
        maxFPS = 120, bitrate = 15_000_000, captureScale = 2.0, prioritizeSpeed = false, virtualDisplay = false, directWireless = false,
    )

    private fun state(settings: StreamSettings = mac, answering: Int? = null) = HostSettingsState(
        settings = settings, persistent = true, virtualDisplayAvailable = false, softwareEncoder = false, answering = answering,
    )

    /** A ledger that has the Mac's [settings] on this connection. */
    private fun ledger(settings: StreamSettings = mac) = HostSettingsLedger().apply { receive(state(settings)) }

    // The change's helpers: HostSettings.swift's isEmpty and applied(to:), the ledger file's fields, only and adding.

    @Test fun aChangeNamesItsFieldsInOrder() {
        assertEquals(emptyList<SettingsField>(), HostSettingsChange(token = 3).fields)
        assertEquals(
            listOf(SettingsField.MAX_FPS, SettingsField.CAPTURE_SCALE, SettingsField.DIRECT_WIRELESS),
            HostSettingsChange(directWireless = true, captureScale = 1.0, maxFPS = 60).fields,
        )
    }

    @Test fun theTokenDoesNotMakeAChangeNonEmpty() {
        assertTrue(HostSettingsChange(token = 7).isEmpty)
        assertFalse(HostSettingsChange(prioritizeSpeed = false).isEmpty)
    }

    @Test fun onlyKeepsOneFieldWithoutTheToken() =
        assertEquals(HostSettingsChange(bitrate = 25_000_000), HostSettingsChange(token = 4, maxFPS = 60, bitrate = 25_000_000).only(SettingsField.BITRATE))

    @Test fun addingKeepsThisTokenAndTakesTheOthersFields() =
        assertEquals(
            HostSettingsChange(token = 1, maxFPS = 60, bitrate = 40_000_000),
            HostSettingsChange(token = 1, bitrate = 25_000_000).adding(HostSettingsChange(token = 9, maxFPS = 60, bitrate = 40_000_000)),
        )

    @Test fun appliedToLaysTheNamedFieldsOver() {
        assertEquals(mac.copy(captureScale = 1.0, virtualDisplay = true), HostSettingsChange(captureScale = 1.0, virtualDisplay = true).appliedTo(mac))
        assertEquals(mac, HostSettingsChange(token = 2).appliedTo(mac))
    }

    // Rule 1: no state on this connection, nothing is sent.

    @Test fun noStateOnThisConnectionSendsNothing() {
        val l = HostSettingsLedger()
        assertNull(l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 0))
        assertNull(l.displayed)
        assertTrue(l.pending.isEmpty())
    }

    // Rule 2: only the fields that change what is shown.

    @Test fun aPickSendsOnlyTheFieldsThatChangeWhatIsShown() {
        val l = ledger()
        assertEquals(HostSettingsChange(token = 1, bitrate = 25_000_000), l.pick(HostSettingsChange(maxFPS = 120, bitrate = 25_000_000), token = 1, nowMs = 0))
        assertEquals(setOf(SettingsField.BITRATE), l.pending.keys)
    }

    @Test fun pickingWhatIsShownSendsNothing() {
        val l = ledger()
        assertNull(l.pick(HostSettingsChange(captureScale = 2.0), token = 1, nowMs = 0))
        assertTrue(l.pending.isEmpty())
    }

    @Test fun tappingBackToTheMacsValueWhileAPickWaitsSends() {
        val l = ledger()
        l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 0)
        assertEquals(HostSettingsChange(token = 2, maxFPS = 120), l.pick(HostSettingsChange(maxFPS = 120), token = 2, nowMs = 10))
        assertEquals(2, l.pending.getValue(SettingsField.MAX_FPS).token)
    }

    // Rule 3: a newer pick replaces the older one for its field.

    @Test fun aNewerPickReplacesTheOlderOneForItsField() {
        val l = ledger()
        l.pick(HostSettingsChange(bitrate = 25_000_000), token = 1, nowMs = 0)
        l.pick(HostSettingsChange(bitrate = 40_000_000), token = 2, nowMs = 10)
        assertEquals(HostSettingsLedger.Entry(HostSettingsChange(bitrate = 40_000_000), token = 2, sentAtMs = 10), l.pending[SettingsField.BITRATE])
        assertEquals(40_000_000, l.displayed?.bitrate)
        assertEquals(10L, l.pendingSince(SettingsField.BITRATE))
        assertNull(l.pendingSince(SettingsField.MAX_FPS))
    }

    // Rule 4: broadcasts never clear a pick; an answer clears exactly the picks with its token.

    @Test fun aBroadcastNeverClearsAPick() {
        val l = ledger()
        l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 0)
        assertEquals(emptySet<SettingsField>(), l.receive(state(mac.copy(bitrate = 8_000_000))))
        assertEquals(mac.copy(maxFPS = 60, bitrate = 8_000_000), l.displayed)
        assertEquals(setOf(SettingsField.MAX_FPS), l.pending.keys)
    }

    @Test fun anAnswerClearsOnlyThePicksWithItsToken() {
        val l = ledger()
        l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 0)
        l.pick(HostSettingsChange(bitrate = 25_000_000), token = 2, nowMs = 5)
        assertEquals(emptySet<SettingsField>(), l.receive(state(mac.copy(maxFPS = 60), answering = 1)))
        assertEquals(setOf(SettingsField.BITRATE), l.pending.keys)
        assertEquals(mac.copy(maxFPS = 60, bitrate = 25_000_000), l.displayed)
    }

    @Test fun aDoubleTap60To120To60NeverShows120OnceTheSecondTapIsIn() {
        val l = ledger(mac.copy(maxFPS = 60))
        l.pick(HostSettingsChange(maxFPS = 120), token = 1, nowMs = 0)
        assertEquals(120, l.displayed?.maxFPS)
        assertEquals(HostSettingsChange(token = 2, maxFPS = 60), l.pick(HostSettingsChange(maxFPS = 60), token = 2, nowMs = 100))
        assertEquals(60, l.displayed?.maxFPS)
        // The answer to the first finds the field held by the second.
        assertEquals(emptySet<SettingsField>(), l.receive(state(mac.copy(maxFPS = 120), answering = 1)))
        assertEquals(60, l.displayed?.maxFPS)
        assertEquals(emptySet<SettingsField>(), l.receive(state(mac.copy(maxFPS = 60), answering = 2)))
        assertEquals(60, l.displayed?.maxFPS)
        assertTrue(l.pending.isEmpty())
    }

    @Test fun theStateIsKeptWithoutItsAnswer() {
        val l = HostSettingsLedger()
        l.receive(state(answering = 7))
        assertNull(l.host?.answering)
        assertEquals(mac, l.host?.settings)
    }

    // Rule 5: a cleared pick whose value differs from the answer was refused.

    @Test fun anAnswerThatKeptTheMacsValueRefusesThePick() {
        val l = ledger()
        l.pick(HostSettingsChange(bitrate = 25_000_000), token = 1, nowMs = 0)
        assertEquals(setOf(SettingsField.BITRATE), l.receive(state(answering = 1)))
        assertTrue(l.pending.isEmpty())
        assertEquals(15_000_000, l.displayed?.bitrate)
    }

    @Test fun anAnswerCanRefuseOneFieldOfAPick() {
        val l = ledger()
        assertEquals(
            HostSettingsChange(token = 1, maxFPS = 60, bitrate = 25_000_000),
            l.pick(HostSettingsChange(maxFPS = 60, bitrate = 25_000_000), token = 1, nowMs = 0),
        )
        assertEquals(setOf(SettingsField.BITRATE), l.receive(state(mac.copy(maxFPS = 60), answering = 1)))
        assertEquals(mac.copy(maxFPS = 60), l.displayed)
    }

    // Rule 6: a pick unanswered for the timeout goes back; a late answer still applies.

    @Test fun aPickUnansweredForTheTimeoutGoesBack() {
        val l = ledger()
        l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 1_000)
        assertFalse(l.expire(nowMs = 5_000, timeoutMs = 4_000)) // exactly the timeout: still waiting
        assertEquals(60, l.displayed?.maxFPS)
        assertTrue(l.expire(nowMs = 5_001, timeoutMs = 4_000))
        assertEquals(120, l.displayed?.maxFPS)
        assertTrue(l.pending.isEmpty())
    }

    @Test fun aLateAnswerStillApplies() {
        val l = ledger()
        l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 0)
        l.expire(nowMs = 10_000, timeoutMs = 4_000)
        assertEquals(emptySet<SettingsField>(), l.receive(state(mac.copy(maxFPS = 60), answering = 1)))
        assertEquals(60, l.displayed?.maxFPS)
    }

    @Test fun expiryDropsOnlyTheOlderPicks() {
        val l = ledger()
        l.pick(HostSettingsChange(bitrate = 25_000_000), token = 1, nowMs = 0)
        l.pick(HostSettingsChange(maxFPS = 60), token = 2, nowMs = 3_000)
        assertTrue(l.expire(nowMs = 4_500, timeoutMs = 4_000))
        assertEquals(setOf(SettingsField.MAX_FPS), l.pending.keys)
        assertFalse(l.expire(nowMs = 4_600, timeoutMs = 4_000))
    }

    // Rule 7: reset on every tear-down.

    @Test fun resetForgetsTheConnection() {
        val l = ledger()
        l.pick(HostSettingsChange(maxFPS = 60), token = 1, nowMs = 0)
        l.reset()
        assertNull(l.host)
        assertNull(l.displayed)
        assertTrue(l.pending.isEmpty())
        assertNull(l.pick(HostSettingsChange(maxFPS = 60), token = 2, nowMs = 10))
    }

    // Rule 8: only a pick holds anything; a state never does.

    @Test fun onlyAPickHoldsAnything() {
        val l = ledger()
        l.receive(state(mac.copy(maxFPS = 60)))
        l.receive(state(mac.copy(bitrate = 4_000_000), answering = 5))
        assertTrue(l.pending.isEmpty())
        assertEquals(mac.copy(bitrate = 4_000_000), l.displayed)
    }

    // Rule 9: a field the Mac did not report is never sent.

    @Test fun aFieldTheMacDidNotReportIsNeverSent() {
        val l = ledger(mac.copy(directWireless = null))
        assertNull(l.pick(HostSettingsChange(directWireless = true), token = 1, nowMs = 0))
        assertEquals(HostSettingsChange(token = 2, maxFPS = 60), l.pick(HostSettingsChange(maxFPS = 60, directWireless = true), token = 2, nowMs = 0))
        assertEquals(setOf(SettingsField.MAX_FPS), l.pending.keys)
        assertNull(l.displayed?.directWireless)
    }

    @Test fun aFieldTheMacReportedIsSent() =
        assertEquals(HostSettingsChange(token = 1, directWireless = true), ledger().pick(HostSettingsChange(directWireless = true), token = 1, nowMs = 0))
}
