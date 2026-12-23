package io.github.cuongnq93.vyu.protocol

import java.math.BigDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import org.junit.Assert.assertTrue

object JsonAssert {
    /** Equal as JSON values: numbers by value (Swift writes 0 where Kotlin writes 0.0), objects whatever their key order. */
    fun same(a: JsonElement, b: JsonElement): Boolean = when {
        a is JsonObject && b is JsonObject -> a.keys == b.keys && a.keys.all { same(a.getValue(it), b.getValue(it)) }
        a is JsonArray && b is JsonArray -> a.size == b.size && a.indices.all { same(a[it], b[it]) }
        a is JsonNull || b is JsonNull -> a is JsonNull && b is JsonNull
        a is JsonPrimitive && b is JsonPrimitive -> when {
            a.isString || b.isString -> a.isString && b.isString && a.content == b.content
            a.booleanOrNull != null || b.booleanOrNull != null -> a.booleanOrNull == b.booleanOrNull
            else -> BigDecimal(a.content).compareTo(BigDecimal(b.content)) == 0
        }
        else -> false
    }

    fun assertSameJson(message: String, expected: String, actual: String) {
        assertTrue("$message\n  expected $expected\n  actual   $actual", same(Json.parseToJsonElement(expected), Json.parseToJsonElement(actual)))
    }
}
