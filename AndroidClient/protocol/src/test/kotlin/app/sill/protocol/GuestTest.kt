package app.sill.protocol

import app.sill.protocol.client.PairingClient
import app.sill.protocol.model.Goodbye
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.policy.FoundRow
import app.sill.protocol.policy.GoodbyePolicy
import app.sill.protocol.policy.GuestMac
import app.sill.protocol.policy.GuestPolicy
import app.sill.protocol.policy.OpenDoorKeys
import app.sill.protocol.policy.RowLabel
import app.sill.protocol.policy.RowPolicy
import app.sill.protocol.policy.RowStatus
import app.sill.protocol.policy.RowStatuses
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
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
        val update = GoodbyePolicy.outcome(Goodbye(Goodbye.UPDATE, message = "Update Sill."), saved = false, guest = true)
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
