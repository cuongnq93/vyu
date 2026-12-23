package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.SignedMacInfo
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.MacInfoSignature
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LinkAndMacInfoTest {
    @Test fun linksAsSwift() {
        for (c in Golden.load("links.json").jsonArray.map { it.jsonObject }) {
            val input = c.getValue("input").jsonPrimitive.content
            val got = PairLink.parse(input)
            val ok = c["ok"]?.jsonObject
            if (ok != null) {
                val link = (got as? Outcome.Ok)?.value ?: throw AssertionError("parse($input) should be ok, got $got")
                assertEquals(input, ok.getValue("macID").jsonPrimitive.content, link.macID)
                assertArrayEquals(input, Hex.decode(ok.getValue("fingerprintHex").jsonPrimitive.content), link.fingerprint)
                assertArrayEquals(input, Hex.decode(ok.getValue("secretHex").jsonPrimitive.content), link.secret)
                assertEquals(input, ok.getValue("name").jsonPrimitive.content, link.name)
                assertEquals(input, ok.getValue("port").jsonPrimitive.int, link.port)
                assertEquals(input, ok.getValue("addresses").jsonArray.map { it.jsonPrimitive.content }, link.addresses.map { it.text })
                assertEquals(input, ok.getValue("url").jsonPrimitive.content, link.url)
            } else {
                val failure = c.getValue("failure").jsonPrimitive.content
                val error = (got as? Outcome.Err)?.error ?: throw AssertionError("parse($input) should fail with $failure, got $got")
                assertEquals(input, failure, error.wireName)
            }
        }
    }

    private val PairLink.Failure.wireName: String
        get() = when (this) {
            PairLink.Failure.NotALink -> "notALink"
            PairLink.Failure.Version -> "version"
            is PairLink.Failure.Field -> "field:$key"
            PairLink.Failure.MacIdMismatch -> "macIDMismatch"
            is PairLink.Failure.Address -> "address:$raw"
        }

    @Test fun macInfoSignaturesAsSwift() {
        for (c in Golden.load("macinfo.json").jsonArray.map { it.jsonObject }) {
            val name = c.getValue("name").jsonPrimitive.content
            val signed = WireJson.decode<SignedMacInfo>(c.getValue("json").jsonPrimitive.content.toByteArray())
            assertNotNull(name, signed)
            val verified = MacInfoSignature.verify(signed!!)
            if (c.getValue("verified").jsonPrimitive.boolean) {
                assertNotNull(name, verified)
                assertEquals(name, c.getValue("macID").jsonPrimitive.content, verified!!.info.macID)
                assertArrayEquals(name, Hex.decode(c.getValue("fingerprintHex").jsonPrimitive.content), verified.fingerprint)
                assertEquals(name, c.getValue("infoName").jsonPrimitive.content, verified.info.name)
                assertEquals(name, c.getValue("addresses").jsonPrimitive.int, verified.info.addresses.size)
            } else {
                assertNull(name, verified)
            }
        }
    }
}
