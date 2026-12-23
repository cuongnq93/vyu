package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.saved.PinSet
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import io.github.cuongnq93.vyu.protocol.saved.SavedMacsFile
import io.github.cuongnq93.vyu.protocol.saved.hostPort
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedMacsTest {
    private fun mac(id: String, keyByte: Int = id.hashCode(), lastWorked: String? = null, revoked: Boolean = false) = SavedMac(
        macID = id,
        fingerprint = Base64Url.encode(ByteArray(32) { keyByte.toByte() }),
        name = "Mac $id",
        recognitionKey = Base64Url.encode(ByteArray(32) { (keyByte + 1).toByte() }),
        pairedAt = 1_800_000_000.0,
        lastWorked = lastWorked,
        revoked = revoked,
    )

    private fun dir(): File = Files.createTempDirectory("saved-macs").toFile()

    @Test fun whatIsSavedLoadsBack() {
        val d = dir()
        val macs = SavedMacs(listOf(mac("A", lastWorked = "127.0.0.1:5000"), mac("B", revoked = true)))
        SavedMacsFile(d).save(macs)
        assertEquals(macs, SavedMacsFile(d).load())
    }

    @Test fun aMissingOrCorruptFileIsNoMacs() {
        val d = dir()
        assertEquals(SavedMacs(), SavedMacsFile(d).load())
        File(d, SavedMacsFile.NAME).writeText("{")
        assertEquals(SavedMacs(), SavedMacsFile(d).load())
    }

    @Test fun aLeftoverTemporaryFileIsReplaced() {
        val d = dir()
        File(d, SavedMacsFile.NAME + ".tmp").writeText("garbage")
        SavedMacsFile(d).save(SavedMacs(listOf(mac("A"))))
        assertEquals(listOf("A"), SavedMacsFile(d).load().macs.map { it.macID })
        assertFalse(File(d, SavedMacsFile.NAME + ".tmp").exists())
    }

    @Test fun deleteForgetsEveryMac() {
        val d = dir()
        SavedMacsFile(d).save(SavedMacs(listOf(mac("A"))))
        SavedMacsFile(d).delete()
        assertEquals(SavedMacs(), SavedMacsFile(d).load())
    }

    @Test fun defaultsAreLeftOutOfTheFile() {
        val d = dir()
        SavedMacsFile(d).save(SavedMacs(listOf(mac("A"))))
        val text = File(d, SavedMacsFile.NAME).readText()
        assertFalse(text, "revoked" in text)
        assertFalse(text, "lastWorked" in text)
        assertTrue(text, "\"v\":1" in text)
    }

    @Test fun pairingAgainReplacesTheRecord() {
        val once = SavedMacs().paired(mac("A", lastWorked = "a:1")).paired(mac("B"))
        val again = once.paired(mac("A", lastWorked = "a:2"))
        assertEquals(listOf("B", "A"), again.macs.map { it.macID })
        assertEquals("a:2", again.byMacID("A")?.lastWorked)
    }

    @Test fun lookups() {
        val key = ByteArray(32) { 7 }
        val a = mac("A", lastWorked = "10.0.0.2:7455").copy(recognitionKey = Base64Url.encode(key))
        val macs = SavedMacs(listOf(a, mac("B")))
        assertEquals("A", macs.byTag(RecognitionTag.make(key, ByteArray(6) { 1 }))?.macID)
        assertNull(macs.byTag(RecognitionTag.make(ByteArray(32) { 9 }, ByteArray(6) { 1 })))
        assertEquals("A", macs.byAddress("10.0.0.2:7455")?.macID)
        assertNull(macs.byAddress("10.0.0.3:7455"))
        assertEquals("A", macs.byFingerprint(a.fingerprintBytes)?.macID)
        assertTrue(macs.updated("A") { it.copy(revoked = true) }.byMacID("A")!!.revoked)
        assertEquals(listOf("B"), macs.removed("A").macs.map { it.macID })
    }

    @Test fun anAddressThatWorkedMovesToTheFrontOnceAndAtMostFourAreKept() {
        var m = mac("A")
        assertEquals(emptyList<String>(), m.reached)
        m = m.reachedAt("a:1")
        assertEquals(listOf("a:1"), m.worked)
        assertEquals("a:1", m.lastWorked)
        m = m.reachedAt("b:2").reachedAt("c:3")
        assertEquals(listOf("c:3", "b:2", "a:1"), m.worked)
        m = m.reachedAt("a:1")
        assertEquals("moved, not repeated", listOf("a:1", "c:3", "b:2"), m.worked)
        m = m.reachedAt("d:4").reachedAt("e:5")
        assertEquals(listOf("e:5", "d:4", "a:1", "c:3"), m.worked)
        assertEquals(SavedMac.MAX_WORKED, m.worked.size)
        assertEquals("the newest is lastWorked, for older readers", "e:5", m.lastWorked)
        assertEquals(m.worked, m.reached)
    }

    @Test fun theHomeDoorsNewPortsNeverPushTheTailscaleAddressOut() {
        // Vyu.app's home door takes a new port at each launch: three launches with a session at home,
        // then a session through Tailscale, then three more launches at home.
        var m = mac("A")
        for (port in 51000..51002) m = m.reachedAt("192.168.1.20:$port")
        m = m.reachedAt("100.101.102.103:7455")
        for (port in 51003..51005) m = m.reachedAt("192.168.1.20:$port")
        assertEquals(listOf("192.168.1.20:51005", "100.101.102.103:7455"), m.worked)
        assertEquals("192.168.1.20:51005", m.lastWorked)
    }

    @Test fun aNewPortAtAHostReplacesItsOlderEntry() {
        val m = mac("A").reachedAt("192.168.1.20:51000").reachedAt("100.101.102.103:7455").reachedAt("192.168.1.20:52000")
        assertEquals(listOf("192.168.1.20:52000", "100.101.102.103:7455"), m.worked)
        // A record from before the list: its lastWorked is that host's older port.
        assertEquals(listOf("10.0.0.2:52000"), mac("B", lastWorked = "10.0.0.2:51000").reachedAt("10.0.0.2:52000").worked)
        // A name is one host whatever its case.
        assertEquals(listOf("mac.example.TS.NET:7456"), mac("C").reachedAt("Mac.Example.ts.net:7455").reachedAt("mac.example.TS.NET:7456").worked)
        // An IPv6 host is one host however it is written.
        assertEquals(listOf("[fe80::0001%wlan0]:7456"), mac("C6").reachedAt("[fe80::1%wlan0]:7455").reachedAt("[fe80::0001%wlan0]:7456").worked)
        // Four hosts are kept, a host's new port not counting twice.
        val four = mac("D").reachedAt("a:1").reachedAt("b:1").reachedAt("c:1").reachedAt("d:1").reachedAt("b:2").reachedAt("e:1")
        assertEquals(listOf("e:1", "b:2", "d:1", "c:1"), four.worked)
    }

    @Test fun anIpv6HostInBracketsIsOneHostWhateverItsPort() {
        assertEquals(listOf("[::1]:61000", "10.0.0.2:7455"), mac("A").reachedAt("[::1]:7455").reachedAt("10.0.0.2:7455").reachedAt("[::1]:61000").worked)
        val scoped = mac("B").reachedAt(hostPort("fe80::1%wlan0", 51000)).reachedAt("10.0.0.2:7455").reachedAt(hostPort("FE80::1%wlan0", 52000))
        assertEquals(listOf("[FE80::1%wlan0]:52000", "10.0.0.2:7455"), scoped.worked)
        // As the dial list reads them, another interface's scope is another host (another link).
        val links = mac("C").reachedAt(hostPort("fe80::1%wlan0", 51000)).reachedAt(hostPort("fe80::1%rmnet0", 51000))
        assertEquals(listOf("[fe80::1%rmnet0]:51000", "[fe80::1%wlan0]:51000"), links.worked)
    }

    @Test fun aRecordFromBeforeTheListIsReachedWhereItLastWorked() {
        val old = mac("A", lastWorked = "10.0.0.2:51000")
        assertEquals(emptyList<String>(), old.worked)
        assertEquals(listOf("10.0.0.2:51000"), old.reached)
        val away = old.reachedAt("100.101.102.103:7455")
        assertEquals(listOf("100.101.102.103:7455", "10.0.0.2:51000"), away.worked)
        assertEquals("100.101.102.103:7455", away.lastWorked)
        assertEquals("the same address again changes nothing", listOf("10.0.0.2:51000"), old.reachedAt("10.0.0.2:51000").worked)
    }

    @Test fun byAddressLooksAtEveryAddressThatWorked() {
        val a = mac("A", lastWorked = "10.0.0.2:51000").reachedAt("100.101.102.103:7455")
        val b = mac("B", lastWorked = "10.0.0.9:7455")
        val macs = SavedMacs(listOf(a, b))
        assertEquals("A", macs.byAddress("10.0.0.2:51000")?.macID)
        assertEquals("A", macs.byAddress("100.101.102.103:7455")?.macID)
        assertEquals("B", macs.byAddress("10.0.0.9:7455")?.macID)
        assertNull(macs.byAddress("10.0.0.3:7455"))
        // Another Mac last reached at A's older address (a new lease): the Mac that last worked there wins, whatever the order.
        val c = mac("C", lastWorked = "10.0.0.2:51000")
        assertEquals("C", SavedMacs(listOf(c, a)).byAddress("10.0.0.2:51000")?.macID)
        assertEquals("C", SavedMacs(listOf(a, c)).byAddress("10.0.0.2:51000")?.macID)
    }

    /** SavedMac as builds before the list wrote and read it. */
    @Serializable
    private data class OldSavedMac(val macID: String, val fingerprint: String, val name: String, val recognitionKey: String, val pairedAt: Double, val lastWorked: String? = null)

    @Serializable
    private data class OldContents(val v: Int, val macs: List<OldSavedMac>)

    /** How builds before the list read the file. */
    private val olderReader = Json { ignoreUnknownKeys = true }

    @Test fun theListIsCompatibleWithOlderFilesBothWays() {
        val d = dir()
        val fp = Base64Url.encode(ByteArray(32) { 1 })
        val rk = Base64Url.encode(ByteArray(32) { 2 })
        File(d, SavedMacsFile.NAME).writeText(
            """{"v":1,"macs":[{"macID":"A","fingerprint":"$fp","name":"Mac A","recognitionKey":"$rk","pairedAt":1.8E9,"lastWorked":"10.0.0.2:51000"}]}""",
        )
        val loaded = SavedMacsFile(d).load().byMacID("A")!!
        assertEquals(emptyList<String>(), loaded.worked)
        assertEquals(listOf("10.0.0.2:51000"), loaded.reached)

        val moved = loaded.reachedAt("100.101.102.103:7455")
        SavedMacsFile(d).save(SavedMacs(listOf(moved)))
        val text = File(d, SavedMacsFile.NAME).readText()
        assertTrue(text, "\"worked\":[\"100.101.102.103:7455\",\"10.0.0.2:51000\"]" in text)
        assertTrue(text, "\"lastWorked\":\"100.101.102.103:7455\"" in text)
        assertEquals(moved, SavedMacsFile(d).load().byMacID("A"))

        // An older build reads the new file: the list is skipped, lastWorked is the newest address.
        val older = olderReader.decodeFromString(OldContents.serializer(), text).macs.single()
        assertEquals("100.101.102.103:7455", older.lastWorked)
    }

    @Test fun aTypedAddressMayBeAnsweredByAnyTrustedSavedMacsKey() {
        val a = mac("A")
        val b = mac("B", revoked = true)
        val c = mac("C")
        val d = mac("D")
        val unreadable = mac("E").copy(fingerprint = "not base64url!")
        val trusted = PinSet.trusted(SavedMacs(listOf(a, b, c, d, unreadable)), suspected = setOf("C"))
        assertEquals("neither removed nor suspected, and a key that reads", listOf("A", "D"), trusted.map { it.macID })
        assertEquals(emptyList<SavedMac>(), PinSet.trusted(SavedMacs(), emptySet()))
        assertEquals(emptyList<SavedMac>(), PinSet.trusted(SavedMacs(listOf(b, c)), setOf("C")))

        assertEquals("A", PinSet.answering(trusted, a.fingerprintBytes)?.macID)
        assertEquals("D", PinSet.answering(trusted, d.fingerprintBytes)?.macID)
        assertNull("a revoked Mac's key", PinSet.answering(trusted, b.fingerprintBytes))
        assertNull("a suspected Mac's key", PinSet.answering(trusted, c.fingerprintBytes))
        assertNull(PinSet.answering(trusted, ByteArray(32) { 99 }))
        assertNull(PinSet.answering(trusted, ByteArray(0)))
    }

    @Test fun anIpv6HostGoesInBrackets() {
        assertEquals("10.0.0.2:7455", hostPort("10.0.0.2", 7455))
        assertEquals("[fe80::1%wlan0]:52000", hostPort("fe80::1%wlan0", 52000))
        assertEquals("mac.local:7455", hostPort("mac.local", 7455))
    }

    // A pairing laid over what was known (Task 15's review).

    private fun known(id: String) = mac(id, lastWorked = null).copy(
        bonjourName = "Studio", remotePort = 7460, form = "laptop",
        addresses = listOf(io.github.cuongnq93.vyu.protocol.model.MacAddress("100.64.0.1", null, "vpn", "Tailscale")),
        worked = listOf("10.0.0.9:7455"), issuedAt = 5.0, lastConnectedAt = 9.0,
    )

    @Test fun pairingAgainKeepsWhatWasKnownOfTheMac() {
        val prior = known("A")
        val again = mac("A").copy(pairedAt = 2_000_000_000.0).reachedAt("100.64.0.1:7455")
        val out = SavedMacs(listOf(prior, mac("B"))).pairing(again).byMacID("A")!!
        assertEquals("Studio", out.bonjourName)
        assertEquals(prior.addresses, out.addresses)
        assertEquals(7460, out.remotePort)
        assertEquals("laptop", out.form)
        assertEquals(listOf("100.64.0.1:7455", "10.0.0.9:7455"), out.worked)
        assertEquals("100.64.0.1:7455", out.lastWorked)
        assertEquals(2_000_000_000.0, out.pairedAt, 0.0)
        // What the pairing itself says wins.
        val said = again.copy(bonjourName = "Studio (2)", remotePort = 7455, addresses = listOf(io.github.cuongnq93.vyu.protocol.model.MacAddress("100.64.0.9", null, "vpn", "Tailscale")))
        val o2 = SavedMacs(listOf(prior)).pairing(said).byMacID("A")!!
        assertEquals("Studio (2)", o2.bonjourName)
        assertEquals(7455, o2.remotePort)
        assertEquals(said.addresses, o2.addresses)
        assertEquals(2, SavedMacs(listOf(prior, mac("B"))).pairing(again).macs.size)
    }

    @Test fun aMacSetUpAgainReplacesTheRecordItSuspected() {
        val old = known("OLD")
        val fresh = mac("NEW").reachedAt("100.64.0.1:7455")
        val out = SavedMacs(listOf(old, mac("X"))).pairing(fresh, replaces = "OLD")
        assertEquals(listOf("X", "NEW"), out.macs.map { it.macID })
        val n = out.byMacID("NEW")!!
        assertEquals("Studio", n.bonjourName)
        assertEquals("laptop", n.form)
        assertEquals(old.addresses, n.addresses)
        assertEquals(listOf("100.64.0.1:7455", "10.0.0.9:7455"), n.worked)
        // Its own key, its own record: nothing of the old key's (kind 18's date, a session's time, a removal).
        assertNull(n.issuedAt)
        assertNull(n.lastConnectedAt)
        assertFalse(n.revoked)
        assertEquals(fresh.fingerprint, n.fingerprint)
        // No record named, or the same Mac after all: nothing else goes.
        assertEquals(3, SavedMacs(listOf(old, mac("X"))).pairing(fresh).macs.size)
        assertEquals(listOf("X", "OLD"), SavedMacs(listOf(old, mac("X"))).pairing(known("OLD").copy(bonjourName = null), replaces = "OLD").macs.map { it.macID })
        assertEquals(2, SavedMacs(listOf(mac("X"))).pairing(fresh, replaces = "GONE").macs.size)
    }
}
