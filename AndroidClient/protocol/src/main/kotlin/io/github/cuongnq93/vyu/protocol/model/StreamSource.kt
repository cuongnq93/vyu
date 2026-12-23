package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What the Mac streams (Switcher.swift): nothing, a window by its CGWindowID, or the Desktop. Serialized by [StreamSourceSerializer]. */
sealed interface StreamSource {
    data object None : StreamSource
    data object Desktop : StreamSource
    data class Window(val id: Long) : StreamSource
}

object StreamSourceSerializer : KSerializer<StreamSource> {
    private const val TYPE = "StreamSource"
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("io.github.cuongnq93.vyu.protocol.model.StreamSource")

    override fun serialize(encoder: Encoder, value: StreamSource) {
        val json = encoder as? JsonEncoder ?: throw SerializationException("$TYPE is JSON only")
        json.encodeJsonElement(
            when (value) {
                StreamSource.None -> swiftCase("none")
                StreamSource.Desktop -> swiftCase("desktop")
                is StreamSource.Window -> swiftCase("window", JsonObject(mapOf("_0" to JsonPrimitive(value.id))))
            },
        )
    }

    override fun deserialize(decoder: Decoder): StreamSource {
        val json = decoder as? JsonDecoder ?: throw SerializationException("$TYPE is JSON only")
        val (name, body) = splitSwiftCase(json.decodeJsonElement(), TYPE)
        return when (name) {
            "none" -> StreamSource.None
            "desktop" -> StreamSource.Desktop
            "window" -> StreamSource.Window(body.swiftLong("_0", TYPE))
            else -> throw SerializationException("$TYPE: unknown case $name")
        }
    }
}
