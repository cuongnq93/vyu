package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.client.PairingClient
import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.policy.FoundRow
import io.github.cuongnq93.vyu.protocol.policy.GoodbyePolicy
import io.github.cuongnq93.vyu.protocol.policy.GuestMac
import io.github.cuongnq93.vyu.protocol.policy.GuestPolicy
import io.github.cuongnq93.vyu.protocol.policy.OpenDoorKeys
import io.github.cuongnq93.vyu.protocol.policy.RowLabel
import io.github.cuongnq93.vyu.protocol.policy.RowPolicy
import io.github.cuongnq93.vyu.protocol.policy.RowStatus
import io.github.cuongnq93.vyu.protocol.policy.RowStatuses
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestTest {
    private val guest = GuestMac("GA5CA6G8FS50QJQV", Random.nextBytes(32), "Studio", "Studio", "192.168.1.9:51234")
    private val tlsDoor = mapOf("p" to "1", "w" to "1", "r" to "AAAAAAAAAAAAAAAA")

    @Test fun aGuestsRowIsFoundByItsBonjourName() {
        assertEquals(RowLabel.Guest(guest), RowPolicy.label(FoundRow("Studio", tlsDoor), SavedMacs(), guest))
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(FoundRow("Studio (2)", tlsDoor), SavedMacs(), guest))
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(FoundRow("Studio", tlsDoor), SavedMacs(), null))
    }

    @Test fun aGuestWithNoBonjourNameHasNoRow() {
        val byAddress = GuestMac(guest.macID, guest.fingerprint, "Studio", null, "100.64.0.9:7455")
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(FoundRow("Studio", tlsDoor), SavedMacs(), byAddress))
    }

    @Test fun aSavedMacsTagStillWinsOverAGuestsName() {
        val key = Random.nextBytes(32)
        val mac = SavedMac("M1", Base64Url.encode(Random.nextBytes(32)), "Studio", Base64Url.encode(key), pairedAt = 1.0)
        val row = FoundRow("Studio", mapOf("p" to "1", "r" to RecognitionTag.make(key, Random.nextBytes(6))))
        assertEquals(RowLabel.Paired(mac), RowPolicy.label(row, SavedMacs(listOf(mac)), guest))
    }

    // R6 (iOSClient DiscoveryPolicy.guestRow): a saved Mac that has the Bonjour name keeps it from the guest.
    @Test fun aNameASavedMacHasIsNotTheGuests() {
        val mac = SavedMac("M1", Base64Url.encode(Random.nextBytes(32)), "Studio", Base64Url.encode(Random.nextBytes(32)), bonjourName = "Studio", pairedAt = 1.0)
        val label = RowPolicy.label(FoundRow("Studio", tlsDoor), SavedMacs(listOf(mac)), guest)
        assertEquals(RowLabel.NotPaired(null), label)
    }

    @Test fun aPlainDoorIsNeverAGuest() = assertEquals(RowLabel.NeedsUpdate, RowPolicy.label(FoundRow("Studio", emptyMap()), SavedMacs(), guest))

    @Test fun aGuestsRowLooksPaired() = assertEquals(RowStatus.PAIRED, RowStatuses.of(RowLabel.Guest(guest)))

    @Test fun aGuestsDoorKeepsItsPin() {
        val keys = OpenDoorKeys()
        assertEquals(OpenDoorKeys.Door.GUEST, OpenDoorKeys.door(saved = false, byKey = false, guest = true))
        assertNull(keys.sessionUp(OpenDoorKeys.Door.GUEST, guest.fingerprint, "Studio", Random.nextBytes(32)))
        assertArrayEquals(guest.fingerprint, keys.redial(OpenDoorKeys.Door.GUEST, guest.fingerprint, "Studio"))
        assertNull(keys.last("Studio")) // a guest's key is never an open door's
        assertEquals(OpenDoorKeys.PinRefused.GUEST_ENDED, OpenDoorKeys.pinRefused(OpenDoorKeys.Door.GUEST))
    }

    @Test fun guestEndedIsANoticeWithNoReconnect() {
        val o = GoodbyePolicy.outcome(Goodbye(Goodbye.GUEST_ENDED, message = "Studio ended your guest session.", reconnect = false), saved = false, guest = true)
        assertEquals(GoodbyePolicy.Words.GUEST_ENDED, o.words)
        assertEquals("Studio ended your guest session.", o.message)
        assertFalse(o.reconnect)
        assertFalse(o.remoteAllowed)
        assertFalse(o.revoke)
    }

    @Test fun guestEndedEvenFromAMacThatAsksToReconnect() =
        assertFalse(GoodbyePolicy.outcome(Goodbye(Goodbye.GUEST_ENDED, reconnect = true), saved = false, guest = true).reconnect)

    @Test fun removedWhileAGuestEndsTheGuestSessionAndRevokesNothing() {
        val o = GoodbyePolicy.outcome(Goodbye(Goodbye.REMOVED), saved = false, guest = true)
        assertEquals(GoodbyePolicy.Words.GUEST_ENDED, o.words)
        assertFalse(o.reconnect)
        assertFalse(o.revoke)
    }

    @Test fun aGuestNeverDialsFromAfar() {
        assertFalse(GoodbyePolicy.outcome(null, saved = false, guest = true).remoteAllowed)
        assertTrue(GoodbyePolicy.outcome(null, saved = false, guest = true).reconnect)
    }

    @Test fun theGraceIsSixtySeconds() {
        assertTrue(GuestPolicy.reconnectAllowed(1_000, 60_999))
        assertFalse(GuestPolicy.reconnectAllowed(1_000, 61_000))
    }

    @Test fun theGuestIsForgottenWhatIsLeftOfTheGraceAfterItWasLost() {
        assertEquals(60_000L, GuestPolicy.forgetInMs(5_000, 5_000))
        assertEquals(15_000L, GuestPolicy.forgetInMs(5_000, 50_000))
        assertEquals(1L, GuestPolicy.forgetInMs(5_000, 64_999))
        // Past the grace (a long spell in the background): at once, never a negative wait.
        assertEquals(0L, GuestPolicy.forgetInMs(5_000, 65_000))
        assertEquals(0L, GuestPolicy.forgetInMs(5_000, 500_000))
        // A forget due now is exactly a reconnect no longer allowed.
        for (now in listOf(5_000L, 64_999L, 65_000L, 70_000L)) {
            assertEquals(GuestPolicy.reconnectAllowed(5_000, now), GuestPolicy.forgetInMs(5_000, now) > 0)
        }
    }

    // The guest's fate (GuestPolicy.fate): when its timer fires, when the app comes back to the front, before a reconnect's dial.
    private fun fate(
        held: GuestPolicy.Held = GuestPolicy.Held.SAME, sessionUp: Boolean = false, underWay: Boolean = false,
        foreground: Boolean = true, lostAtMs: Long = 1_000, nowMs: Long = 61_000,
    ) = GuestPolicy.fate(held, sessionUp, underWay, foreground, lostAtMs, nowMs)

    @Test fun aTimerFiringWhileASessionIsUpKeepsTheGuest() {
        assertEquals(GuestPolicy.Fate.KEEP, fate(sessionUp = true))
        assertEquals(GuestPolicy.Fate.KEEP, fate(sessionUp = true, underWay = true, foreground = false, nowMs = 900_000))
    }

    @Test fun aGuestPairedAgainBeforeTheOldTimerFiresIsLeftToItsOwn() {
        for (underWay in listOf(false, true)) for (fg in listOf(false, true)) {
            assertEquals(GuestPolicy.Fate.KEEP, fate(held = GuestPolicy.Held.OTHER, underWay = underWay, foreground = fg))
        }
    }

    @Test fun backFromTheBackgroundAfterSixtySecondsEndsTheGuest() {
        assertEquals(GuestPolicy.Fate.END, fate(underWay = true, lostAtMs = 1_000, nowMs = 61_000))
        assertEquals(GuestPolicy.Fate.END, fate(underWay = true, lostAtMs = 1_000, nowMs = 3_600_000))
        // Forgotten while in the background: whatever waited for it ends too.
        assertEquals(GuestPolicy.Fate.END, fate(held = GuestPolicy.Held.NONE, underWay = true, nowMs = 2_000))
    }

    @Test fun backFromTheBackgroundWithinSixtySecondsKeepsIt() =
        assertEquals(GuestPolicy.Fate.KEEP, fate(underWay = true, lostAtMs = 1_000, nowMs = 60_999))

    @Test fun aReconnectUnderWayInFrontPastTheGraceEnds() =
        assertEquals(GuestPolicy.Fate.END, fate(underWay = true, foreground = true))

    @Test fun nothingWaitingForTheGuestPastTheGraceForgetsIt() {
        assertEquals(GuestPolicy.Fate.FORGET, fate(underWay = false, foreground = true))
        assertEquals(GuestPolicy.Fate.FORGET, fate(underWay = false, foreground = false))
    }

    @Test fun inTheBackgroundTheGuestIsForgottenAndTheReturnEndsIt() {
        // The stream screen waits for the front: no screen changes from the background.
        assertEquals(GuestPolicy.Fate.FORGET, fate(underWay = true, foreground = false))
        assertEquals(GuestPolicy.Fate.END, fate(held = GuestPolicy.Held.NONE, underWay = true, foreground = true))
    }

    @Test fun aGuestNothingWaitsForThatIsGoneStaysGone() {
        assertEquals(GuestPolicy.Fate.KEEP, fate(held = GuestPolicy.Held.NONE, underWay = false))
    }

    @Test fun withinTheGraceNothingChanges() {
        for (underWay in listOf(false, true)) for (fg in listOf(false, true)) {
            assertEquals(GuestPolicy.Fate.KEEP, fate(underWay = underWay, foreground = fg, lostAtMs = 1_000, nowMs = 30_000))
        }
    }

    @Test fun aGoodbyeThatSaysNoReconnectEndsTheGuestAtOnce() {
        for (reason in listOf(Goodbye.REMOVED, Goodbye.PAIRING_REQUIRED, Goodbye.GUEST_ENDED, "update", "someNotice")) {
            assertTrue(reason, GuestPolicy.endedBy(GoodbyePolicy.outcome(Goodbye(reason), saved = false, guest = true)))
        }
        assertFalse(GuestPolicy.endedBy(GoodbyePolicy.outcome(null, saved = false, guest = true)))
        assertFalse(GuestPolicy.endedBy(GoodbyePolicy.outcome(Goodbye(Goodbye.QUIT), saved = false, guest = true)))
    }

    @Test fun aGuestFromAnAnswerCopiesItsKey() {
        val fp = Random.nextBytes(32)
        val g = GuestPolicy.of(PairingClient.Answer.Guest(fp, "GA5CA6G8FS50QJQV", "Studio", Random.nextBytes(32)), "Studio", "192.168.1.9:51234")
        fp.fill(0)
        assertFalse(g.fingerprint.all { it == 0.toByte() })
        assertEquals("Studio", g.bonjourName)
    }

    @Test fun aSavedMacsTagWinsEvenWhenItHasTheGuestsName() {
        val key = Random.nextBytes(32)
        val mac = SavedMac("M1", Base64Url.encode(Random.nextBytes(32)), "Studio", Base64Url.encode(key), bonjourName = "Studio", pairedAt = 1.0)
        val row = FoundRow("Studio", mapOf("p" to "1", "r" to RecognitionTag.make(key, Random.nextBytes(6))))
        assertEquals(RowLabel.Paired(mac), RowPolicy.label(row, SavedMacs(listOf(mac)), guest))
    }

    @Test fun aRevokedSavedMacsNameIsNotTheGuests() {
        val mac = SavedMac("M1", Base64Url.encode(Random.nextBytes(32)), "Studio", Base64Url.encode(Random.nextBytes(32)), bonjourName = "Studio", pairedAt = 1.0, revoked = true)
        assertEquals(RowLabel.NotPaired(null), RowPolicy.label(FoundRow("Studio", tlsDoor), SavedMacs(listOf(mac)), guest))
    }

    @Test fun aGuestsUpdateAndQuitRevokeNothingAndNeverDialFromAfar() {
        val update = GoodbyePolicy.outcome(Goodbye(Goodbye.UPDATE, message = "Update Vyu."), saved = false, guest = true)
        assertFalse(update.revoke); assertFalse(update.reconnect); assertFalse(update.remoteAllowed)
        val quit = GoodbyePolicy.outcome(Goodbye(Goodbye.QUIT), saved = false, guest = true)
        assertFalse(quit.revoke); assertTrue(quit.reconnect); assertFalse(quit.remoteAllowed)
    }

    @Test fun guestsAreEqualByContent() {
        val copy = GuestMac(guest.macID, guest.fingerprint.copyOf(), guest.name, guest.bonjourName, guest.hostPort)
        assertEquals(guest, copy)
        assertEquals(guest.hashCode(), copy.hashCode())
        assertFalse(guest == GuestMac(guest.macID, Random.nextBytes(32), guest.name, guest.bonjourName, guest.hostPort))
    }
}
