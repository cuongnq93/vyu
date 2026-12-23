package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** JSON as the Mac's `Wire` writes and reads it: nil fields left out, unknown fields skipped. */
object WireJson {
    @OptIn(ExperimentalSerializationApi::class)
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun <T> encode(serializer: KSerializer<T>, value: T): ByteArray =
        json.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)

    /** Null for anything that does not decode, as Swift's `Wire.decode`. */
    fun <T> decode(serializer: KSerializer<T>, bytes: ByteArray): T? = try {
        json.decodeFromString(serializer, bytes.toString(Charsets.UTF_8))
    } catch (e: IllegalArgumentException) {
        // SerializationException is an IllegalArgumentException.
        null
    }

    inline fun <reified T> encode(value: T): ByteArray = encode(serializer<T>(), value)

    inline fun <reified T> decode(bytes: ByteArray): T? = decode(serializer<T>(), bytes)
}
