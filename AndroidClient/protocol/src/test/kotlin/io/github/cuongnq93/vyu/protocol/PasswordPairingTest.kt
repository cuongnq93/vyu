package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.PairRequest
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.pairing.PairingProof
import io.github.cuongnq93.vyu.protocol.pairing.PasswordPairing
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pairing.swift's PasswordPairing and PairingProof's second generation, against vectors Swift wrote. */
class PasswordPairingTest {
    private val g = Golden.load("password.json").jsonObject
    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
    private val macFp = Hex.decode(g.str("macFingerprintHex"))
    private val devFp = Hex.decode(g.str("deviceFingerprintHex"))

    @Test fun constantsAsSwift() {
        assertEquals(g.str("alphabet"), PasswordPairing.ONE_TIME_ALPHABET)
        assertEquals(g.getValue("length").jsonPrimitive.int, PasswordPairing.ONE_TIME_LENGTH)
        assertEquals(g.str("generation"), PasswordPairing.GENERATION)
    }

    @Test fun classifyAndFoldAsSwift() {
        for (c in g.getValue("classify").jsonArray.map { it.jsonObject }) {
            val input = c.str("input")
            assertEquals(input, c.str("folded"), String(PasswordPairing.fold(input.toCharArray())))
            val want = c.getValue("typed").jsonObject
            val got = PasswordPairing.classify(input.toCharArray())
            when (want.str("kind")) {
                "empty" -> assertTrue(input, got is PasswordPairing.Typed.Empty)
                "password" -> assertEquals(input, want.str("value"), String((got as PasswordPairing.Typed.Password).chars))
                "oneTime" -> assertEquals(input, want.str("value"), String((got as PasswordPairing.Typed.OneTime).chars))
            }
        }
    }

    @Test fun keysAndProofsAsSwift() {
        for (c in g.getValue("keys").jsonArray.map { it.jsonObject }) {
            val input = c.str("input")
            val typed = PasswordPairing.classify(input.toCharArray())
            assertEquals(input, c.str("method"), typed.method)
            val key = PasswordPairing.key(typed, macFp)!!
            assertArrayEquals(input, Hex.decode(c.str("keyHex")), key)
            val gen = PairingProof.generationFor(typed.method!!)
            assertArrayEquals(input, Hex.decode(c.str("deviceProofHex")), PairingProof.deviceProof(key, devFp, macFp, gen))
            assertArrayEquals(input, Hex.decode(c.str("macProofHex")), PairingProof.macProof(key, macFp, devFp, gen))
            assertTrue(PairingProof.isValidMacProof(Hex.decode(c.str("macProofHex")), key, macFp, devFp, gen))
            // A proof of one generation never passes as the other's.
            assertTrue(!PairingProof.isValidMacProof(Hex.decode(c.str("macProofHex")), key, macFp, devFp))
        }
    }

    @Test fun generationsAsSwift() {
        for ((method, label) in g.getValue("generations").jsonObject) assertEquals(method, label.jsonPrimitive.content, PairingProof.generationFor(method))
        assertEquals(PairRequest.PASSWORD_VERSION, PairRequest.versionFor(PairRequest.ONE_TIME))
    }

    @Test fun displayAsSwift() {
        for ((input, shown) in g.getValue("display").jsonObject) assertEquals(shown.jsonPrimitive.content, PasswordPairing.display(input))
    }

    @Test fun theByteWisePbkdf2IsTheCodesForAscii() {
        val digits = List(11) { it % 10 }
        val code = (digits + PairingCode.checkDigit(digits)).joinToString("")
        val bytes = PairingProof.codeKey(code, macFp)!!
        // PairingProof.codeKey goes through PBEKeySpec; the password path's own PBKDF2 must agree on ASCII.
        val salt = "sill-pair-v1".toByteArray() + macFp
        assertArrayEquals(bytes, PasswordPairing.pbkdf2ForTest(code.toByteArray(), salt))
    }

    @Test fun nothingTypedHasNoKeyAndWipeZeroes() {
        assertNull(PasswordPairing.key(PasswordPairing.Typed.Empty, macFp))
        val typed = PasswordPairing.classify("Harbor-Lamp-7-Quiet".toCharArray()) as PasswordPairing.Typed.Password
        typed.wipe()
        assertTrue(typed.chars.all { it == '\u0000' })
        val one = PasswordPairing.classify("k7m2-x9pq".toCharArray()) as PasswordPairing.Typed.OneTime
        one.wipe()
        assertTrue(one.chars.all { it == '\u0000' })
    }

    @Test fun classifyCopiesSoTheCallerCanWipeItsOwnArray() {
        val typed = "Harbor-Lamp-7-Quiet".toCharArray()
        val result = PasswordPairing.classify(typed) as PasswordPairing.Typed.Password
        typed.fill('\u0000')
        assertEquals("Harbor-Lamp-7-Quiet", String(result.chars))
    }
}
