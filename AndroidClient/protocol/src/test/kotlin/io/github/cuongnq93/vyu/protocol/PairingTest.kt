package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.HomeDoor
import io.github.cuongnq93.vyu.protocol.pairing.MacId
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.pairing.PasswordTxt
import io.github.cuongnq93.vyu.protocol.pairing.PairingProof
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.pairing.Spki
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val g = Golden.load("pairing.json").jsonObject
    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.hex(key: String) = Hex.decode(str(key))

    @Test fun dammTableIsSwifts() {
        val table = g.getValue("dammTable").jsonArray.map { row -> row.jsonArray.map { it.jsonPrimitive.int } }
        assertEquals(table, PairingCode.TABLE.map { it.toList() })
    }

    @Test fun codeChecksAsSwift() {
        for (c in g.getValue("codeChecks").jsonArray.map { it.jsonObject }) {
            val input = c.str("input")
            val expected = when (c.str("result")) {
                "ok" -> PairingCode.Check.Ok(c.str("code"))
                "length" -> PairingCode.Check.Length
                else -> PairingCode.Check.Typo
            }
            assertEquals("check(\"$input\")", expected, PairingCode.check(input))
        }
        for (c in g.getValue("checkDigits").jsonArray.map { it.jsonObject }) {
            assertEquals(c.getValue("check").jsonPrimitive.int, PairingCode.checkDigit(c.str("digits").map { it - '0' }))
        }
        for (c in g.getValue("grouped").jsonArray.map { it.jsonObject }) assertEquals(c.str("grouped"), PairingCode.grouped(c.str("code")))
    }

    @Test fun base64UrlAsSwift() {
        for (c in g.getValue("base64url").jsonArray.map { it.jsonObject }) {
            assertEquals(c.str("text"), Base64Url.encode(c.hex("hex")))
            assertArrayEquals(c.hex("hex"), Base64Url.decode(c.str("text")))
        }
        for (c in g.getValue("base64urlDecodes").jsonArray.map { it.jsonObject }) {
            val expected = c.getValue("decodesTo").let { if (it is JsonNull) null else it.jsonPrimitive.content }
            assertEquals("decode(\"${c.str("text")}\")", expected, Base64Url.decode(c.str("text"))?.let(Hex::encode))
        }
    }

    @Test fun spkiFingerprintAndMacIdAsSwift() {
        for (c in g.getValue("spki").jsonArray.map { it.jsonObject }) {
            val point = c.hex("pointHex")
            assertArrayEquals(c.hex("derHex"), Spki.der(point))
            assertArrayEquals(c.hex("fingerprintHex"), Spki.fingerprint(point))
            assertEquals(c.str("macID"), MacId.make(Spki.fingerprint(point)))
            assertEquals(c.str("shortName"), MacId.shortName(Spki.fingerprint(point)))
            val javaKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Spki.der(point)))
            assertArrayEquals("a Java key's point is the same point", point, Spki.point(javaKey))
        }
        for (c in g.getValue("macIDs").jsonArray.map { it.jsonObject }) assertEquals(c.str("macID"), MacId.make(c.hex("fingerprintHex")))
        assertTrue(MacId.isWellFormed("GA5CA6G8FS50QJQV"))
        assertFalse(MacId.isWellFormed("GA5CA6G8FS50QJQI"))
    }

    @Test fun aKeyThatIsNotP256HasNoFingerprint() {
        val p384 = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp384r1")) }.generateKeyPair().public
        assertNull(Spki.point(p384))
        val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public
        assertNull(Spki.fingerprint(rsa))
    }

    @Test fun proofsAsSwift() {
        val p = g.getValue("proofs").jsonObject
        val macFp = p.hex("macFingerprintHex")
        val devFp = p.hex("deviceFingerprintHex")
        val codeKey = PairingProof.codeKey(p.str("code"), macFp)!!
        assertArrayEquals(p.hex("codeKeyHex"), codeKey)
        assertArrayEquals(p.hex("codeDeviceProofHex"), PairingProof.deviceProof(codeKey, devFp, macFp))
        assertArrayEquals(p.hex("codeMacProofHex"), PairingProof.macProof(codeKey, macFp, devFp))
        assertTrue(PairingProof.isValidMacProof(p.hex("codeMacProofHex"), codeKey, macFp, devFp))
        assertFalse(PairingProof.isValidMacProof(p.hex("codeDeviceProofHex"), codeKey, macFp, devFp))
        val qrKey = PairingProof.qrKey(p.hex("secretHex"))
        assertArrayEquals(p.hex("qrDeviceProofHex"), PairingProof.deviceProof(qrKey, devFp, macFp))
        assertArrayEquals(p.hex("qrMacProofHex"), PairingProof.macProof(qrKey, macFp, devFp))
        assertNull(PairingProof.codeKey("12345", macFp))
        assertNull(PairingProof.codeKey("12345678901a", macFp))
    }

    @Test fun recognitionTagsAsSwift() {
        val r = g.getValue("recognition").jsonObject
        val key = r.hex("keyHex")
        for (m in r.getValue("made").jsonArray.map { it.jsonObject }) assertEquals(m.str("tag"), RecognitionTag.make(key, m.hex("nonceHex")))
        for (m in r.getValue("matches").jsonArray.map { it.jsonObject }) {
            assertEquals("matches(${m.str("tag")})", m.getValue("matches").jsonPrimitive.boolean, RecognitionTag.matches(m.str("tag"), m.hex("keyHex")))
        }
    }

    @Test fun homeDoorAsSwift() {
        for (d in g.getValue("doors").jsonArray.map { it.jsonObject }) {
            val txt = d.getValue("txt").jsonObject.mapValues { it.value.jsonPrimitive.content as String? }
            val expected = when (d.str("door")) { "plain" -> HomeDoor.PLAIN; "open" -> HomeDoor.OPEN; else -> HomeDoor.PAIRING_REQUIRED }
            assertEquals("door($txt)", expected, HomeDoor.of(txt))
        }
        assertEquals("a p without a value asks for pairing", HomeDoor.PAIRING_REQUIRED, HomeDoor.of(mapOf("p" to null)))
    }

    @Test fun passwordTxtAsSwift() {
        for (c in g.getValue("passwordTxt").jsonArray.map { it.jsonObject }) {
            val txt = c.getValue("txt").jsonObject.mapValues { it.value.jsonPrimitive.content }
            assertEquals(txt.toString(), c.getValue("takesPassword").jsonPrimitive.boolean, PasswordTxt.takesPassword(txt))
        }
        // A key without a value (NSD hands it as null) is no "1", and does not fall through to "W".
        assertFalse(PasswordTxt.takesPassword(mapOf("w" to null, "W" to "1")))
    }
}
