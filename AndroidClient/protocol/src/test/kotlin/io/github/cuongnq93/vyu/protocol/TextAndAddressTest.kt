package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.AddressParser
import io.github.cuongnq93.vyu.protocol.pairing.SafeText
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class TextAndAddressTest {
    @Test fun safeTextAsSwift() {
        for (c in Golden.load("safetext.json").jsonArray.map { it.jsonObject }) {
            val input = c.getValue("input").jsonPrimitive.content
            assertEquals("label(\"$input\")", c.getValue("label").jsonPrimitive.content, SafeText.label(input))
            assertEquals("label(\"$input\", 300)", c.getValue("label300").jsonPrimitive.content, SafeText.label(input, 300))
            assertEquals("label(\"$input\", 9)", c.getValue("label9").jsonPrimitive.content, SafeText.label(input, 9))
        }
    }

    @Test fun addressesAsSwift() {
        for (c in Golden.load("addresses.json").jsonArray.map { it.jsonObject }) {
            val input = c.getValue("input").jsonPrimitive.content
            val got = AddressParser.parse(input)
            val ok = c["ok"]?.jsonObject
            if (ok != null) {
                val value = (got as? Outcome.Ok)?.value ?: throw AssertionError("parse(\"$input\") should be ok, got $got")
                assertEquals("host of \"$input\"", ok.getValue("host").jsonPrimitive.content, value.host)
                val port = ok.getValue("port").let { if (it is JsonNull) null else it.jsonPrimitive.int }
                assertEquals("port of \"$input\"", port, value.port)
                assertEquals("kind of \"$input\"", ok.getValue("kind").jsonPrimitive.content, value.kind.name.lowercase())
                assertEquals("text of \"$input\"", ok.getValue("text").jsonPrimitive.content, value.text)
            } else {
                val failure = c.getValue("failure").jsonPrimitive.content
                val error = (got as? Outcome.Err)?.error ?: throw AssertionError("parse(\"$input\") should fail with $failure, got $got")
                assertEquals("failure of \"$input\"", failure, error.wireName)
            }
        }
    }

    private val AddressParser.Failure.wireName: String
        get() = when (this) {
            AddressParser.Failure.PAIRING_LINK -> "pairingLink"
            else -> name.lowercase()
        }
}
