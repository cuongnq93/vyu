package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

// Swift's synthesized Codable for an enum with associated values: {"case":{"_0":…,"label":…}}, and
// {"case":{}} for a case without any (json.json's golden vectors show it).

internal fun swiftCase(name: String, body: JsonObject = JsonObject(emptyMap())): JsonObject = JsonObject(mapOf(name to body))

internal fun splitSwiftCase(element: JsonElement, type: String): Pair<String, JsonObject> {
    val obj = element as? JsonObject ?: throw SerializationException("$type: an object expected")
    val entry = obj.entries.singleOrNull() ?: throw SerializationException("$type: exactly one case expected")
    val body = entry.value as? JsonObject ?: throw SerializationException("$type: a case's body is an object")
    return entry.key to body
}

private fun JsonObject.primitive(key: String, type: String): JsonPrimitive =
    this[key] as? JsonPrimitive ?: throw SerializationException("$type: $key missing")

internal fun JsonObject.swiftDouble(key: String, type: String): Double {
    val p = primitive(key, type)
    if (p.isString) throw SerializationException("$type: $key is a number")
    return p.doubleOrNull ?: throw SerializationException("$type: $key is a number")
}

internal fun JsonObject.swiftLong(key: String, type: String): Long {
    val p = primitive(key, type)
    if (p.isString) throw SerializationException("$type: $key is an integer")
    return p.longOrNull ?: throw SerializationException("$type: $key is an integer")
}

internal fun JsonObject.swiftString(key: String, type: String): String {
    val p = primitive(key, type)
    if (!p.isString) throw SerializationException("$type: $key is a string")
    return p.content
}

internal fun JsonObject.swiftBoolean(key: String, type: String): Boolean {
    val p = primitive(key, type)
    if (p.isString) throw SerializationException("$type: $key is a boolean")
    return p.booleanOrNull ?: throw SerializationException("$type: $key is a boolean")
}
