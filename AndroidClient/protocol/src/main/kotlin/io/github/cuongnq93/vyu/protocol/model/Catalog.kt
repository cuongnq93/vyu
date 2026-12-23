package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One on-screen Mac window (Switcher.swift). `id` is a CGWindowID, an unsigned 32-bit number. */
@Serializable
data class WindowInfo(val id: Long, val title: String, val appName: String, val bundleID: String, val width: Int, val height: Int)

@Serializable
data class AppInfo(val name: String, val bundleID: String)

/** Kind 2. Every field after `active` is optional: older hosts send none of them. */
@Serializable
data class WindowList(
    val macName: String,
    val windows: List<WindowInfo>,
    @Serializable(with = StreamSourceSerializer::class) val active: StreamSource,
    val launchID: String? = null,
    val hostVersion: String? = null,
    @SerialName("protocol") val protocolVersion: Int? = null,
    val gestures: Int? = null,
    val clipboard: Int? = null,
)

@Serializable
data class LaunchApp(val bundleID: String)

/** Kind 15: the three traffic lights of a window. */
@Serializable
data class WindowCommand(val id: Long, val action: Action) {
    @Serializable
    enum class Action {
        @SerialName("close") CLOSE,
        @SerialName("minimize") MINIMIZE,
        @SerialName("fullScreen") FULL_SCREEN,
    }
}
