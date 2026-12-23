package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Kind 9: the stream panel in device points (dp), the Aa scale (null: leave the Mac window alone) and the wanted rate. */
@Serializable
data class Viewport(
    val width: Double,
    val height: Double,
    val scale: Double? = null,
    val localCursor: Boolean? = null,
    val fps: Int? = null,
)

/** Kind 12, once a second: each value that second's median, -1 for a second without a sample. */
@Serializable
data class ClientStats(
    val fps: Int,
    val frameAgeMs: Int,
    val rttMs: Int,
    val device: String,
    val frameAgeMaxMs: Int? = null,
    val rttMaxMs: Int? = null,
)

/** Kind 23: the first message of every session connection. */
@Serializable
data class Hello(
    val appVersion: String? = null,
    val build: String? = null,
    @SerialName("protocol") val protocolVersion: Int? = null,
    val device: String? = null,
)

/** Kind 26: where the Mac's pointer is in the frame while this device is not moving it. */
@Serializable
data class MacPointer(val x: Double? = null, val y: Double? = null, val inside: Boolean? = null, val seen: Int? = null)

object VyuProtocol {
    /** Rises only with a change an older peer cannot skip (Compatibility.swift). */
    const val CURRENT = 1
}
