package app.sill.protocol

import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
import app.sill.protocol.saved.SavedMacsFile
import app.sill.protocol.saved.hostPort
import java.io.File
import java.nio.file.Files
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

    @Test fun anIpv6HostGoesInBrackets() {
        assertEquals("10.0.0.2:7455", hostPort("10.0.0.2", 7455))
        assertEquals("[fe80::1%wlan0]:52000", hostPort("fe80::1%wlan0", 52000))
        assertEquals("mac.local:7455", hostPort("mac.local", 7455))
    }
}
