package app.sill.protocol

import app.sill.protocol.model.MacAddress
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.policy.AddMacPlan
import app.sill.protocol.policy.AddMacPlans
import app.sill.protocol.policy.CodeOnlyReason
import app.sill.protocol.policy.ConnectRows
import app.sill.protocol.policy.FoundRow
import app.sill.protocol.policy.GuestMac
import app.sill.protocol.policy.LanSightings
import app.sill.protocol.policy.PairingTab
import app.sill.protocol.policy.PasswordPin
import app.sill.protocol.policy.ReconnectPolicy
import app.sill.protocol.policy.RowLabel
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteRowsTest {
    private val keyA = Random.nextBytes(32)
    private val macA = SavedMac("A", Base64Url.encode(Random.nextBytes(32)), "Studio", Base64Url.encode(keyA), pairedAt = 1.0, lastConnectedAt = 50.0,
        addresses = listOf(MacAddress("100.64.0.1", null, "vpn", "Tailscale")))
    private val macB = SavedMac("B", Base64Url.encode(Random.nextBytes(32)), "Office", Base64Url.encode(Random.nextBytes(32)), pairedAt = 2.0, lastConnectedAt = 90.0,
        worked = listOf("10.0.0.9:7455"))
    private val bare = SavedMac("C", Base64Url.encode(Random.nextBytes(32)), "Old", Base64Url.encode(Random.nextBytes(32)), pairedAt = 3.0)
    private val saved = SavedMacs(listOf(macA, macB, bare, macA.copy(macID = "R", revoked = true)))
    private val rowA = FoundRow("Studio", mapOf("p" to "1", "r" to RecognitionTag.make(keyA, Random.nextBytes(6))))

    @Test fun noRemoteRowBeforeTheNetworksThreeSeconds() =
        assertTrue(ConnectRows.rows(emptyList(), saved, 2_999).none { it is ConnectRows.Row.Remote })

    @Test fun remoteRowsAfterThreeSecondsTheNewestFirst() =
        assertEquals(listOf("B", "A"), ConnectRows.rows(emptyList(), saved, 3_000).filterIsInstance<ConnectRows.Row.Remote>().map { it.mac.macID })

    @Test fun aListedMacHasNoRemoteRow() {
        val rows = ConnectRows.rows(listOf(rowA), saved, 10_000)
        assertEquals(listOf("B"), rows.filterIsInstance<ConnectRows.Row.Remote>().map { it.mac.macID })
        assertTrue(rows.first() is ConnectRows.Row.Lan)
    }

    @Test fun aGuestIsNeverARemoteRowAndItsRowIsItsOwn() {
        val g = GuestMac("G", Random.nextBytes(32), "Lab", "Lab", "192.168.1.3:5000")
        val rows = ConnectRows.rows(listOf(FoundRow("Lab", mapOf("p" to "1"))), SavedMacs(), 10_000, g)
        assertEquals(1, rows.size)
        assertTrue((rows.single() as ConnectRows.Row.Lan).label is RowLabel.Guest)
        // Gone from the network, the guest has no row at all.
        assertTrue(ConnectRows.rows(emptyList(), SavedMacs(), 10_000, g).isEmpty())
    }

    @Test fun laptopGlyphOnlyForALaptop() {
        assertTrue(ConnectRows.isLaptop("laptop"))
        for (f in listOf("mini", "imac", "studio", "pro", "desktop", "toaster", null)) assertFalse(ConnectRows.isLaptop(f))
    }

    @Test fun sightings() {
        val s = LanSightings()
        s.update(setOf("A"), 1_000)
        assertTrue(s.isListed("A"))
        assertNull(s.goneAt("A"))
        s.update(emptySet(), 5_000)
        assertEquals(5_000L, s.goneAt("A"))
        s.update(emptySet(), 9_000)
        assertEquals(5_000L, s.goneAt("A")) // still gone: the moment it went is kept
        s.update(setOf("A"), 12_000)
        assertNull(s.goneAt("A"))
    }

    @Test fun theRemoteDialWaitsTenSecondsAfterTheRowWent() {
        val s = LanSightings()
        s.update(setOf("A"), 0)
        assertNull(ReconnectPolicy.remoteDialAt(s, "A", 1_000)) // listed: at home
        s.update(emptySet(), 2_000)
        assertEquals(12_000L, ReconnectPolicy.remoteDialAt(s, "A", 3_000))
        assertEquals(15_000L, ReconnectPolicy.remoteDialAt(s, "A", 15_000))
        assertEquals(4_000L, ReconnectPolicy.remoteDialAt(s, "B", 4_000)) // never listed: at once
    }

    private val savedAt = SavedMacs(listOf(macA.copy(worked = listOf("100.64.0.1:7455"))))
    private fun decide(address: String, tab: PairingTab, pw: Boolean, code: String, saved: SavedMacs = savedAt,
                       suspected: Set<String> = emptySet(), guest: GuestMac? = null) =
        AddMacPlans.decide(address, tab, pw, code, saved, suspected, guest)

    @Test fun addAMacPlans() {
        assertEquals(AddMacPlan.Connect("100.64.0.1", 7455), decide("100.64.0.1", PairingTab.PASSWORD, false, ""))
        assertEquals(AddMacPlan.Connect("mac.tail1.ts.net", 7460), decide(" mac.tail1.ts.net:7460 ", PairingTab.CODE, false, ""))
        val pinned = decide("100.64.0.1", PairingTab.PASSWORD, true, "") as AddMacPlan.Password
        assertTrue(pinned.pin is PasswordPin.Key)
        assertEquals(PasswordPin.AnyKey, (decide("203.0.113.9", PairingTab.PASSWORD, true, "") as AddMacPlan.Password).pin)
        assertEquals(AddMacPlan.Invalid(AddMacPlan.Why.ADDRESS), decide("1.2.3", PairingTab.PASSWORD, true, ""))
        assertEquals(AddMacPlan.Invalid(AddMacPlan.Why.LINK), decide("sill://pair?v=9", PairingTab.PASSWORD, true, ""))
        assertEquals(AddMacPlan.Invalid(AddMacPlan.Why.CODE_LENGTH), decide("203.0.113.9", PairingTab.CODE, false, "123"))
        // The code on the Code tab is used; a password typed on the other tab is not.
        assertEquals(AddMacPlan.Invalid(AddMacPlan.Why.CODE_LENGTH), decide("203.0.113.9", PairingTab.CODE, true, "123"))
    }

    @Test fun aSuspectedMacOrAGuestHostGetsTheCodeOnly() {
        val sus = decide("100.64.0.1", PairingTab.PASSWORD, true, "", suspected = setOf("A")) as AddMacPlan.Password
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY), sus.pin)
        val g = GuestMac("G", Random.nextBytes(32), "Lab", "Lab", "100.64.0.1:5000")
        val both = decide("100.64.0.1", PairingTab.PASSWORD, true, "", guest = g) as AddMacPlan.Password
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC), both.pin)
        val gk = decide("192.168.1.3", PairingTab.PASSWORD, true, "", saved = SavedMacs(), guest = GuestMac("G", g.fingerprint, "Lab", "Lab", "192.168.1.3:5000")) as AddMacPlan.Password
        assertTrue(gk.pin is PasswordPin.Key)
    }

    @Test fun aCodeIsCheckedBeforeAnyDial() {
        val digits = List(11) { it }.map { it % 10 }
        val code = (digits + PairingCode.checkDigit(digits)).joinToString("")
        val typo = code.dropLast(1) + ((code.last() - '0' + 1) % 10)
        assertEquals(AddMacPlan.Code("203.0.113.9", 7455, code, PasswordPin.AnyKey), decide("203.0.113.9", PairingTab.CODE, false, code))
        assertEquals(AddMacPlan.Invalid(AddMacPlan.Why.CODE_TYPO), decide("203.0.113.9", PairingTab.CODE, false, typo))
    }

    @Test fun aPastedLinkIsALink() {
        val fp = ByteArray(32) { 7 }
        val text = "sill://pair?v=1&m=${app.sill.protocol.pairing.MacId.make(fp)}&k=${Base64Url.encode(fp)}&s=${Base64Url.encode(ByteArray(16))}&n=Studio&p=7455&a=100.64.0.1"
        assertTrue(decide(text, PairingTab.PASSWORD, true, "") is AddMacPlan.Link)
    }
}
