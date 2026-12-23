package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Device → Mac input (Input.swift). Positions are fractions of the streamed frame, 0…1. Serialized by [InputEventSerializer]. */
sealed interface InputEvent {
    data class Pointer(val action: PointerAction, val x: Double, val y: Double) : InputEvent

    /** dx, dy: fractions of the frame the content moves; positive dy moves it down (natural scrolling). */
    data class Scroll(val x: Double, val y: Double, val dx: Double, val dy: Double) : InputEvent

    /** "\n", "\t" and "\u0008" arrive as their keys; everything else is typed as Unicode. */
    data class Text(val text: String) : InputEvent

    /** began → deltas → ended, then optionally momentumBegan → deltas → momentumEnded. */
    data class ScrollGesture(val phase: ScrollPhase, val x: Double, val y: Double) : InputEvent

    /** A key by USB HID usage, with [KeyModifiers] bits. */
    data class Key(val hidUsage: Int, val down: Boolean, val modifiers: Long) : InputEvent
}

enum class PointerAction(val wire: String) {
    MOVE("move"), LEFT_DOWN("leftDown"), LEFT_UP("leftUp"), RIGHT_DOWN("rightDown"), RIGHT_UP("rightUp");

    companion object {
        fun of(wire: String): PointerAction? = entries.firstOrNull { it.wire == wire }
    }
}

enum class ScrollPhase(val wire: String) {
    BEGAN("began"), ENDED("ended"), MOMENTUM_BEGAN("momentumBegan"), MOMENTUM_ENDED("momentumEnded");

    companion object {
        fun of(wire: String): ScrollPhase? = entries.firstOrNull { it.wire == wire }
    }
}

/** UIKeyModifierFlags bits: the same positions as CGEventFlags for these four. */
object KeyModifiers {
    /** The alpha-shift bit iOS's hardware keyboards send; the host reads it as caps lock. */
    const val CAPS_LOCK = 1L shl 16
    const val SHIFT = 1L shl 17
    const val CONTROL = 1L shl 18
    const val OPTION = 1L shl 19
    const val COMMAND = 1L shl 20
}

object InputEventSerializer : KSerializer<InputEvent> {
    private const val TYPE = "InputEvent"
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("io.github.cuongnq93.vyu.protocol.model.InputEvent")

    override fun serialize(encoder: Encoder, value: InputEvent) {
        val json = encoder as? JsonEncoder ?: throw SerializationException("$TYPE is JSON only")
        json.encodeJsonElement(
            when (value) {
                is InputEvent.Pointer -> swiftCase("pointer", buildJsonObject {
                    put("_0", value.action.wire); put("x", value.x); put("y", value.y)
                })
                is InputEvent.Scroll -> swiftCase("scroll", buildJsonObject {
                    put("x", value.x); put("y", value.y); put("dx", value.dx); put("dy", value.dy)
                })
                is InputEvent.Text -> swiftCase("text", buildJsonObject { put("_0", value.text) })
                is InputEvent.ScrollGesture -> swiftCase("scrollGesture", buildJsonObject {
                    put("_0", value.phase.wire); put("x", value.x); put("y", value.y)
                })
                is InputEvent.Key -> swiftCase("key", buildJsonObject {
                    put("hidUsage", value.hidUsage); put("down", value.down); put("modifiers", value.modifiers)
                })
            },
        )
    }

    override fun deserialize(decoder: Decoder): InputEvent {
        val json = decoder as? JsonDecoder ?: throw SerializationException("$TYPE is JSON only")
        val (name, b) = splitSwiftCase(json.decodeJsonElement(), TYPE)
        return when (name) {
            "pointer" -> InputEvent.Pointer(
                PointerAction.of(b.swiftString("_0", TYPE)) ?: throw SerializationException("$TYPE: pointer action"),
                b.swiftDouble("x", TYPE), b.swiftDouble("y", TYPE),
            )
            "scroll" -> InputEvent.Scroll(b.swiftDouble("x", TYPE), b.swiftDouble("y", TYPE), b.swiftDouble("dx", TYPE), b.swiftDouble("dy", TYPE))
            "text" -> InputEvent.Text(b.swiftString("_0", TYPE))
            "scrollGesture" -> InputEvent.ScrollGesture(
                ScrollPhase.of(b.swiftString("_0", TYPE)) ?: throw SerializationException("$TYPE: scroll phase"),
                b.swiftDouble("x", TYPE), b.swiftDouble("y", TYPE),
            )
            "key" -> InputEvent.Key(b.swiftLong("hidUsage", TYPE).toInt(), b.swiftBoolean("down", TYPE), b.swiftLong("modifiers", TYPE))
            else -> throw SerializationException("$TYPE: unknown case $name")
        }
    }
}
