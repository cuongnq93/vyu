package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.PasswordBuffer
import io.github.cuongnq93.vyu.protocol.policy.FoundRow
import io.github.cuongnq93.vyu.protocol.policy.GuestMac
import io.github.cuongnq93.vyu.protocol.policy.PairingOpening
import io.github.cuongnq93.vyu.protocol.policy.PairingTab
import io.github.cuongnq93.vyu.protocol.policy.PairingTabs
import io.github.cuongnq93.vyu.protocol.policy.PasswordCopy
import io.github.cuongnq93.vyu.protocol.policy.CodeOnlyReason
import io.github.cuongnq93.vyu.protocol.policy.PasswordPin
import io.github.cuongnq93.vyu.protocol.policy.PasswordRefusal
import io.github.cuongnq93.vyu.protocol.policy.RowLabel
import io.github.cuongnq93.vyu.protocol.policy.Wait
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordCopyTest {
    private val fp = Random.nextBytes(32)
    private val mac = SavedMac("M1", Base64Url.encode(fp), "Studio", Base64Url.encode(Random.nextBytes(32)), bonjourName = "Studio", pairedAt = 1.0, worked = listOf("100.64.0.9:7455"))
    private val saved = SavedMacs(listOf(mac))

    @Test fun waitsAsSwiftWordsThem() {
        assertEquals(Wait(1, Wait.Unit.SECONDS), PasswordCopy.wait(1))
        assertEquals(Wait(40, Wait.Unit.SECONDS), PasswordCopy.wait(40))
        assertEquals(Wait(1, Wait.Unit.MINUTES), PasswordCopy.wait(60))
        assertEquals(Wait(2, Wait.Unit.MINUTES), PasswordCopy.wait(61))
        assertEquals(Wait(15, Wait.Unit.MINUTES), PasswordCopy.wait(900))
        assertEquals(Wait(1, Wait.Unit.HOURS), PasswordCopy.wait(3600))
        assertEquals(Wait(24, Wait.Unit.HOURS), PasswordCopy.wait(86_400))
    }

    @Test fun retryAfterIsHeldToOneSecondToADay() {
        assertEquals(1, PasswordCopy.clampedSeconds(0.2, 60.0))
        assertEquals(1, PasswordCopy.clampedSeconds(0.0, 60.0))
        assertEquals(1, PasswordCopy.clampedSeconds(-1e300, 60.0))
        assertEquals(86_400, PasswordCopy.clampedSeconds(1e300, 60.0))
        assertEquals(86_400, PasswordCopy.clampedSeconds(Double.POSITIVE_INFINITY, 60.0))
        assertEquals(1, PasswordCopy.clampedSeconds(Double.NEGATIVE_INFINITY, 60.0))
        assertEquals(1, PasswordCopy.clampedSeconds(Double.NaN, 60.0))
        assertEquals(60, PasswordCopy.clampedSeconds(null, 60.0))
        assertEquals(300, PasswordCopy.clampedSeconds(299.2, 60.0))
    }

    @Test fun refusalsAsSwift() {
        assertEquals(PasswordRefusal.Wrong(3), PasswordCopy.refusal("password", 3, null, oneTime = false))
        assertEquals(PasswordRefusal.Wrong(null), PasswordCopy.refusal("password", null, null, oneTime = false))
        assertEquals(PasswordRefusal.Wrong(null), PasswordCopy.refusal("password", 0, null, oneTime = false))
        assertEquals(PasswordRefusal.WrongOneTimeLast, PasswordCopy.refusal("password", 0, null, oneTime = true))
        assertEquals(PasswordRefusal.Wrong(2), PasswordCopy.refusal("password", 2, null, oneTime = true))
        assertEquals(PasswordRefusal.Paused(Wait(5, Wait.Unit.MINUTES), 300), PasswordCopy.refusal("paused", null, 300.0, oneTime = false))
        assertEquals(PasswordRefusal.Paused(Wait(1, Wait.Unit.MINUTES), 60), PasswordCopy.refusal("paused", null, null, oneTime = false))
        assertEquals(PasswordRefusal.Off(oneTime = true), PasswordCopy.refusal("off", null, null, oneTime = true))
        assertEquals(PasswordRefusal.Off(oneTime = false), PasswordCopy.refusal("off", null, null, oneTime = false))
        assertEquals(PasswordRefusal.OlderMac, PasswordCopy.refusal("closed", null, null, oneTime = false))
        assertEquals(PasswordRefusal.Busy(Wait(2, Wait.Unit.SECONDS), 2), PasswordCopy.refusal("busy", null, 1.5, oneTime = false))
        assertEquals(PasswordRefusal.Busy(Wait(1, Wait.Unit.SECONDS), 1), PasswordCopy.refusal("busy", null, null, oneTime = false))
        assertNull(PasswordCopy.refusal("code", 2, null, oneTime = false))
        assertNull(PasswordCopy.refusal("later", null, null, oneTime = false))
        assertNull(PasswordCopy.refusal(null, null, null, oneTime = false))
    }

    @Test fun theButtonWaitsOutAPauseOrABusy() {
        assertEquals(301_000L, PasswordCopy.retryAtMs(PasswordRefusal.Paused(Wait(5, Wait.Unit.MINUTES), 300), 1_000))
        assertEquals(3_000L, PasswordCopy.retryAtMs(PasswordRefusal.Busy(Wait(2, Wait.Unit.SECONDS), 2), 1_000))
        assertNull(PasswordCopy.retryAtMs(PasswordRefusal.Wrong(3), 1_000))
    }

    @Test fun aSavedMacsRowPinsItsKeyRevokedOrSuspected() {
        val row = FoundRow("Studio", mapOf("p" to "1"))
        assertArrayEquals(fp, (PasswordCopy.pinForRow(RowLabel.Paired(mac), row, saved, emptySet()) as PasswordPin.Key).fingerprint)
        val revoked = mac.copy(revoked = true)
        assertArrayEquals(fp, (PasswordCopy.pinForRow(RowLabel.NotPaired(revoked), row, SavedMacs(listOf(revoked)), emptySet()) as PasswordPin.Key).fingerprint)
    }

    @Test fun aSavedMacWithoutAKeyToPinIsCodeOnly() {
        val keyless = mac.copy(fingerprint = "")
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY), PasswordCopy.pinForRow(RowLabel.NotPaired(keyless), FoundRow("Studio", mapOf("p" to "1")), SavedMacs(listOf(keyless)), emptySet()))
    }

    @Test fun anUnsavedRowUnderASavedMacsNameIsCodeOnly() {
        // A tag naming no saved Mac, or none, under a saved Mac's name: that Mac set up again, or a look-alike.
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC), PasswordCopy.pinForRow(RowLabel.NotPaired(null), FoundRow("Studio", mapOf("p" to "1", "r" to "AAAAAAAAAAAAAAAA")), saved, emptySet()))
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC), PasswordCopy.pinForRow(RowLabel.NotPaired(null), FoundRow("Studio", mapOf("p" to "1")), saved, emptySet()))
    }

    @Test fun anUnsavedRowAtAKnownAddressTakesThatAddresssPinAsTheSheetDoes() {
        // mac was reached at 100.64.0.9: an unsaved row there pins its key, or the code alone when it is suspected.
        val row = FoundRow("Office", mapOf("p" to "1"))
        val at = PasswordCopy.pinForRowAt(RowLabel.NotPaired(null), row, "100.64.0.9:51000", saved, emptySet(), null)
        assertArrayEquals(fp, (at as PasswordPin.Key).fingerprint)
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY), PasswordCopy.pinForRowAt(RowLabel.NotPaired(null), row, "100.64.0.9:51000", saved, setOf("M1"), null))
        // The guest's address: the guest's key.
        val g = GuestMac("G", Random.nextBytes(32), "Lab", "Lab", "192.168.1.30:5000")
        assertArrayEquals(g.fingerprint, (PasswordCopy.pinForRowAt(RowLabel.NotPaired(null), row, "192.168.1.30:6000", saved, emptySet(), g) as PasswordPin.Key).fingerprint)
        // An address nobody is known at: any key, as before; a row's own pin stands.
        assertEquals(PasswordPin.AnyKey, PasswordCopy.pinForRowAt(RowLabel.NotPaired(null), row, "192.168.1.31:6000", saved, emptySet(), null))
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC),
            PasswordCopy.pinForRowAt(RowLabel.NotPaired(null), FoundRow("Studio", mapOf("p" to "1")), "192.168.1.31:6000", saved, emptySet(), null))
    }

    @Test fun anUnknownMacsRowTakesAnyKey() =
        assertEquals(PasswordPin.AnyKey, PasswordCopy.pinForRow(RowLabel.NotPaired(null), FoundRow("Office", mapOf("p" to "1")), saved, emptySet()))

    @Test fun aGuestsRowPinsTheGuestsKey() {
        val g = GuestMac("G", Random.nextBytes(32), "Office", "Office", "x:1")
        assertArrayEquals(g.fingerprint, (PasswordCopy.pinForRow(RowLabel.Guest(g), FoundRow("Office", emptyMap()), saved, emptySet()) as PasswordPin.Key).fingerprint)
    }

    @Test fun anAddressASavedMacWasReachedAtPinsItsKey() {
        assertArrayEquals(fp, (PasswordCopy.pinForAddress("100.64.0.9:7455", saved, emptySet(), null) as PasswordPin.Key).fingerprint)
        assertEquals(PasswordPin.AnyKey, PasswordCopy.pinForAddress("203.0.113.9:7455", saved, emptySet(), null))
    }

    @Test fun theCardsTabs() {
        assertEquals(PairingOpening(listOf(PairingTab.PASSWORD, PairingTab.CODE), PairingTab.PASSWORD, askNow = false), PairingTabs.opening(true, PasswordPin.AnyKey))
        assertEquals(PairingOpening(listOf(PairingTab.PASSWORD, PairingTab.CODE), PairingTab.PASSWORD, askNow = false), PairingTabs.opening(true, PasswordPin.Key(fp)))
        assertEquals(PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = true), PairingTabs.opening(false, PasswordPin.AnyKey))
        assertEquals(PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = true), PairingTabs.opening(true, PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY)))
        assertEquals(PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = false), PairingTabs.OLDER_MAC)
    }

    @Test fun aSuspectedMacIsCodeOnlyNewKey() {
        val row = FoundRow("Studio", mapOf("p" to "1"))
        val newKey = PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY)
        assertEquals(newKey, PasswordCopy.pinForRow(RowLabel.Paired(mac), row, saved, setOf("M1")))
        val revoked = mac.copy(revoked = true)
        assertEquals(newKey, PasswordCopy.pinForRow(RowLabel.NotPaired(revoked), row, SavedMacs(listOf(revoked)), setOf("M1")))
        assertEquals(newKey, PasswordCopy.pinForAddress("100.64.0.9:7455", saved, setOf("M1"), null))
        assertTrue(PasswordCopy.pinForRow(RowLabel.Paired(mac), row, saved, setOf("Other")) is PasswordPin.Key)
        assertTrue(PasswordCopy.pinForAddress("100.64.0.9:7455", saved, setOf("Other"), null) is PasswordPin.Key)
    }

    @Test fun anOpenRowIsAnUnsavedMacsAndAPlainOneHasNoPin() {
        val row = FoundRow("Office", emptyMap())
        assertEquals(PasswordPin.AnyKey, PasswordCopy.pinForRow(RowLabel.Open, row, saved, emptySet()))
        val none = PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)
        assertEquals(none, PasswordCopy.pinForRow(RowLabel.NeedsUpdate, row, saved, emptySet()))
        // A plain door is never dialed: the Code tab, and nothing asked.
        assertEquals(PairingTabs.OLDER_MAC, PairingTabs.opening(true, none))
    }

    @Test fun addressesMatchByHostWhateverTheCaseOrPort() {
        val m = mac.copy(worked = listOf("Studio.Example.TS.net:7455"), addresses = listOf(MacAddress("[fe80::1]".trim('[', ']'), 9, "lan", "x")))
        val s = SavedMacs(listOf(m))
        for (a in listOf("studio.example.ts.net:7455", "STUDIO.example.ts.net:50000", "[FE80::1]:1234"))
            assertArrayEquals(a, fp, (PasswordCopy.pinForAddress(a, s, emptySet(), null) as PasswordPin.Key).fingerprint)
        assertEquals(PasswordPin.AnyKey, PasswordCopy.pinForAddress("other.example:7455", s, emptySet(), null))
    }

    @Test fun bareAndUnbracketedHostsAreReadAndGarbageIsNotPairable() {
        val m = mac.copy(worked = listOf("[fe80::1]:7455", "100.64.0.9:7455"))
        val s = SavedMacs(listOf(m))
        for (a in listOf("100.64.0.9", "fe80::1", "fe80:0:0:0:0:0:0:0001", "FE80::0001", "[fe80::1]", "[FE80::0001]:9"))
            assertTrue(a, PasswordCopy.pinForAddress(a, s, emptySet(), null) is PasswordPin.Key)
        assertEquals(PasswordPin.AnyKey, PasswordCopy.pinForAddress("fe80::2", s, emptySet(), null))
        val none = PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)
        for (a in listOf("", "  ", "host:notaport", "a b", "fe80::zz", "[fe80::1", ":7455"))
            assertEquals(a, none, PasswordCopy.pinForAddress(a, s, emptySet(), null))
    }

    @Test fun aSavedMacAndTheGuestAtOneHostIsOtherMacUnlessTheSameMac() {
        val other = GuestMac("G", Random.nextBytes(32), "x", "x", "100.64.0.9:1")
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC), PasswordCopy.pinForAddress("100.64.0.9:7455", saved, emptySet(), other))
        val same = GuestMac("M1", Random.nextBytes(32), "x", "x", "100.64.0.9:1")
        assertTrue(PasswordCopy.pinForAddress("100.64.0.9:7455", saved, emptySet(), same) is PasswordPin.Key)
    }

    @Test fun lastWorkedAndTypedAddressesCount() {
        val m = mac.copy(worked = emptyList(), lastWorked = "10.0.0.5:1")
        assertTrue(PasswordCopy.pinForAddress("10.0.0.5:99", SavedMacs(listOf(m)), emptySet(), null) is PasswordPin.Key)
    }

    @Test fun theGuestsAddressPinsTheGuestsKey() {
        val g = GuestMac("G", Random.nextBytes(32), "Office", "Office", "Office.local:7455")
        assertArrayEquals(g.fingerprint, (PasswordCopy.pinForAddress("office.LOCAL:1", saved, emptySet(), g) as PasswordPin.Key).fingerprint)
        val short = GuestMac("G", Random.nextBytes(5), "Office", "Office", "Office.local:7455")
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY), PasswordCopy.pinForAddress("office.local:1", saved, emptySet(), short))
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY), PasswordCopy.pinForRow(RowLabel.Guest(short), FoundRow("Office", emptyMap()), saved, emptySet()))
    }

    @Test fun twoMacsAtOneHostIsNeverPicked() {
        val other = mac.copy(macID = "M2", fingerprint = Base64Url.encode(Random.nextBytes(32)), worked = listOf("100.64.0.9:1"))
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC), PasswordCopy.pinForAddress("100.64.0.9:7455", SavedMacs(listOf(mac, other)), emptySet(), null))
    }

    @Test fun aWrongLengthKeyIsNoKey() {
        val bad = mac.copy(fingerprint = Base64Url.encode(Random.nextBytes(31)))
        assertEquals(PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY), PasswordCopy.pinForAddress("100.64.0.9:7455", SavedMacs(listOf(bad)), emptySet(), null))
    }

    @Test fun aKeyPinEqualsByContent() {
        val a = PasswordPin.Key(byteArrayOf(1, 2)); val b = PasswordPin.Key(byteArrayOf(1, 2))
        assertEquals(a, b); assertEquals(a.hashCode(), b.hashCode())
        assertFalse(a == PasswordPin.Key(byteArrayOf(1, 3)))
    }

    @Test fun waitHoldsItsInputToo() {
        assertEquals(Wait(1, Wait.Unit.SECONDS), PasswordCopy.wait(-5))
        assertEquals(Wait(1, Wait.Unit.SECONDS), PasswordCopy.wait(0))
        assertEquals(Wait(24, Wait.Unit.HOURS), PasswordCopy.wait(Int.MAX_VALUE))
    }

    @Test fun deleteTakesAWholeSurrogatePairAndTheArrayIsZeroed() {
        val b = PasswordBuffer(8)
        b.append('a'); for (c in "\uD83D\uDE00") b.append(c)
        b.delete()
        assertEquals(1, b.length)
        assertEquals('\u0000', b.backing()[1]); assertEquals('\u0000', b.backing()[2])
        b.append('z')
        b.take()
        assertTrue(b.backing().all { it == '\u0000' })
        b.append('q'); b.clear()
        assertTrue(b.backing().all { it == '\u0000' })
        // a lone low surrogate goes alone
        b.append('\uDE00'); b.delete(); assertEquals(0, b.length)
    }

    @Test fun theBufferTakesAndZeroes() {
        val b = PasswordBuffer(4)
        for (c in "abcd") assertTrue(b.append(c))
        assertFalse(b.append('e'))
        b.delete()
        val taken = b.take()
        assertEquals("abc", String(taken))
        assertTrue(b.isEmpty)
        assertEquals(0, b.length)
        b.append('x')
        b.clear()
        assertTrue(b.isEmpty)
    }

    @Test fun aPasswordMayBeTriedOnlyWithAKeyAndOnceTheWaitIsOver() {
        val key = PasswordPin.Key(fp)
        assertTrue(PasswordCopy.mayTry(key, retryAtMs = null, nowMs = 10))
        assertTrue(PasswordCopy.mayTry(PasswordPin.AnyKey, retryAtMs = null, nowMs = 10))
        assertFalse(PasswordCopy.mayTry(key, retryAtMs = 11, nowMs = 10))
        assertTrue(PasswordCopy.mayTry(key, retryAtMs = 10, nowMs = 10))
        for (why in CodeOnlyReason.entries) assertFalse(PasswordCopy.mayTry(PasswordPin.CodeOnly(why), retryAtMs = null, nowMs = 10))
        // A paused password's wait, as the refusal says it.
        val paused = PasswordCopy.refusal(io.github.cuongnq93.vyu.protocol.model.PairResult.PAUSED, null, 300.0, oneTime = false)!!
        val at = PasswordCopy.retryAtMs(paused, 1_000)
        assertFalse(PasswordCopy.mayTry(key, at, 300_999))
        assertTrue(PasswordCopy.mayTry(key, at, 301_000))
    }
}
