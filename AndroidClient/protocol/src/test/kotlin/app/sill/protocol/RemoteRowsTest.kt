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
import app.sill.protocol.policy.RowKey
import app.sill.protocol.policy.RowKeys
import app.sill.protocol.policy.ReconnectPolicy
import app.sill.protocol.policy.RemoteDialPolicy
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

    /** Swift's remoteDialDue: max(lost + 3 s, left + 10 s), the path's change excepted, within 120 s of the loss. */
    @Test fun theRemoteDialWaitsForTheLossAndTenSecondsAfterTheRowWent() {
        val s = LanSightings()
        s.update(setOf("A"), 0)
        assertNull(ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 1_000, pathChanged = false, nowMs = 1_000)) // listed: at home
        s.update(emptySet(), 2_000)
        assertEquals(12_000L, ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 2_000, pathChanged = false, nowMs = 3_000))
        assertEquals(15_000L, ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 2_000, pathChanged = false, nowMs = 15_000))
        // This device's path changed since the loss (it left home): the row's 10 s no longer hold it back.
        assertEquals(5_000L, ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 2_000, pathChanged = true, nowMs = 3_000))
        // Never listed: 3 s after the loss.
        assertEquals(5_000L, ReconnectPolicy.remoteDialAt(s, "B", lostAtMs = 2_000, pathChanged = false, nowMs = 4_000))
        // A row that went long before the loss (the browser stopped while streaming): the loss's 3 s alone.
        assertEquals(63_000L, ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 60_000, pathChanged = false, nowMs = 60_000))
    }

    @Test fun noRemoteDialOnceTheRedialWindowIsOver() {
        val s = LanSightings()
        assertEquals(121_999L, ReconnectPolicy.remoteDialAt(s, "B", lostAtMs = 2_000, pathChanged = false, nowMs = 121_999))
        assertNull(ReconnectPolicy.remoteDialAt(s, "B", lostAtMs = 2_000, pathChanged = false, nowMs = 122_000))
        // A due time past the window is no dial either.
        s.update(setOf("A"), 0)
        s.update(emptySet(), 115_000)
        assertNull(ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 2_000, pathChanged = false, nowMs = 116_000))
    }

    @Test fun aFailedRemoteDialIsTriedAgainAfterTwoFourEightThenTenSeconds() {
        assertEquals(listOf(2_000L, 2_000L, 4_000L, 8_000L, 10_000L, 10_000L),
            listOf(0, 1, 2, 3, 4, 9).map(ReconnectPolicy::remoteRetryMs))
    }

    private val savedAt = SavedMacs(listOf(macA.copy(worked = listOf("100.64.0.1:7455"))))
    private fun decide(address: String, tab: PairingTab, pw: Boolean, code: String, saved: SavedMacs = savedAt,
                       suspected: Set<String> = emptySet(), guest: GuestMac? = null) =
        AddMacPlans.decide(address, tab, pw, code, saved, suspected, guest)

    @Test fun anUpperCaseLinkIsALinkAndSillColonIsNotOne() {
        val fp = ByteArray(32) { 7 }
        val text = "SILL://pair?v=1&m=${app.sill.protocol.pairing.MacId.make(fp)}&k=${Base64Url.encode(fp)}&s=${Base64Url.encode(ByteArray(16))}&n=Studio&p=7455&a=100.64.0.1"
        assertTrue(decide(text, PairingTab.PASSWORD, true, "") is AddMacPlan.Link)
        // "sill:7455" is no link (it is read as an address, which the parser refuses): never Why.LINK.
        assertEquals(AddMacPlan.Invalid(AddMacPlan.Why.ADDRESS), decide("sill:7455", PairingTab.PASSWORD, true, ""))
        assertEquals(AddMacPlan.Connect("sill.local", 7455), decide("sill.local:7455", PairingTab.PASSWORD, false, ""))
    }

    @Test fun aCodeOnThePasswordTabWithNoPasswordIsAConnect() =
        assertEquals(AddMacPlan.Connect("203.0.113.9", 7455), decide("203.0.113.9", PairingTab.PASSWORD, false, "123456789012"))

    @Test fun goesComesBackGoesAgain() {
        val s = LanSightings()
        s.update(setOf("A"), 0)
        s.update(emptySet(), 1_000)
        s.update(setOf("A"), 2_000)
        assertNull(s.goneAt("A"))
        s.update(emptySet(), 3_000)
        assertEquals(3_000L, s.goneAt("A"))
        assertEquals(13_000L, ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 3_000, pathChanged = false, nowMs = 4_000))
    }

    @Test fun aStoppedBrowserMakesEveryListedMacGoneThen() {
        val s = LanSightings()
        s.update(setOf("A", "B"), 0)
        s.browserStopped(5_000)
        assertFalse(s.isListed("A"))
        assertEquals(5_000L, s.goneAt("A"))
        assertEquals(5_000L, s.goneAt("B"))
        assertEquals(15_000L, ReconnectPolicy.remoteDialAt(s, "A", lostAtMs = 5_000, pathChanged = false, nowMs = 6_000))
        // A restarted browser lists it again.
        s.update(setOf("A"), 7_000)
        assertTrue(s.isListed("A"))
        assertNull(s.goneAt("A"))
        assertEquals(5_000L, s.goneAt("B"))
    }

    private fun dials(m: SavedMac) = RemoteDialPolicy.candidatesFor(m, emptyList()).map { it.host to it.port }

    @Test fun aRemoteRowWithOnlyKind18AddressesHasADial() {
        val onlyAddresses = macA.copy(worked = emptyList(), lastWorked = null)
        assertTrue(ConnectRows.rows(emptyList(), SavedMacs(listOf(onlyAddresses)), 3_000).single() is ConnectRows.Row.Remote)
        assertEquals(listOf("100.64.0.1" to 7455), dials(onlyAddresses))
        assertEquals(listOf("100.64.0.1" to 7460), dials(onlyAddresses.copy(remotePort = 7460)))
        // Ordered by RemoteDialPolicy alone: the VPN address before a LAN address this device shares no network with.
        assertEquals(listOf("100.64.0.1" to 7455, "10.0.0.9" to 7455), dials(macA.copy(worked = listOf("10.0.0.9:7455"), lastWorked = null)))
        assertEquals(listOf("100.64.0.1" to 7455), dials(macA.copy(worked = listOf("100.64.0.1:7455"))))
        // Every row has a dial.
        for (r in ConnectRows.rows(emptyList(), saved, 3_000).filterIsInstance<ConnectRows.Row.Remote>()) assertTrue(dials(r.mac).isNotEmpty())
    }

    @Test fun rowKeysTellAServiceNamedLikeARemoteRowFromTheRow() {
        assertEquals(RowKey.Remote("A"), RowKeys.parse(RowKeys.remote("A")))
        assertEquals(RowKey.Lan("remote:A"), RowKeys.parse(RowKeys.lan("remote:A")))
        assertEquals(RowKey.Lan("Studio"), RowKeys.parse(RowKeys.lan("Studio")))
        assertNull(RowKeys.parse("Studio"))
        assertEquals("lan:Studio", RowKeys.lan("Studio"))
        assertEquals("remote:A", RowKeys.remote("A"))
    }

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
