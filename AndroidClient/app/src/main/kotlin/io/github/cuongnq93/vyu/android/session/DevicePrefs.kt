package io.github.cuongnq93.vyu.android.session

import android.content.Context
import io.github.cuongnq93.vyu.protocol.input.PointerSpeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * This device's own settings and memory, kept on this device and never sent to the Mac (backup is
 * off in the manifest). The order of the Vyu bar's thumbnails, per Mac, and how often the
 * trackpad's and the book's hints have shown, and the three "This device" settings (Settings › This device).
 */
class DevicePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("vyu_device", Context.MODE_PRIVATE)

    /** The window ids the person arranged for [mac], first to last; empty when none or unreadable. */
    fun windowOrder(mac: String): List<Long> = try {
        prefs.getString(windowOrderKey(mac), null).orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
    } catch (_: Exception) {
        emptyList()
    }

    fun setWindowOrder(mac: String, ids: List<Long>) {
        prefs.edit().putString(windowOrderKey(mac), ids.joinToString(",")).apply()
    }

    /** How many stream screens have shown the trackpad's hint; it shows for the first few. */
    val trackpadHints: Int get() = try {
        prefs.getInt("trackpadHints", 0)
    } catch (_: Exception) {
        0
    }

    /** The hint was shown once more. */
    fun trackpadHintShown() {
        prefs.edit().putInt("trackpadHints", trackpadHints + 1).apply()
    }

    /** How many stream screens have shown the book's hint; it shows for the first few. */
    val bookHints: Int get() = try {
        prefs.getInt("bookHints", 0)
    } catch (_: Exception) {
        0
    }

    /** The book's hint was shown once more. */
    fun bookHintShown() {
        prefs.edit().putInt("bookHints", bookHints + 1).apply()
    }

    private val touchPictureFlow = MutableStateFlow(readBoolean("touchPicture"))
    private val hapticsTypingFlow = MutableStateFlow(readBoolean("hapticsTyping"))
    private val pointerSpeedFlow = MutableStateFlow(readSpeed())

    /** "Touch the picture": in the laptop posture, touching the picture clicks on the Mac (on by default). */
    val touchPicture: StateFlow<Boolean> = touchPictureFlow

    /** "Haptics when typing": a key press feels like a key; latches keep their own feel (on by default). */
    val hapticsTyping: StateFlow<Boolean> = hapticsTypingFlow

    /** "Pointer speed": an index into [PointerSpeed.FACTORS]. */
    val pointerSpeed: StateFlow<Int> = pointerSpeedFlow

    fun setTouchPicture(on: Boolean) {
        touchPictureFlow.value = on
        prefs.edit().putBoolean("touchPicture", on).apply()
    }

    fun setHapticsTyping(on: Boolean) {
        hapticsTypingFlow.value = on
        prefs.edit().putBoolean("hapticsTyping", on).apply()
    }

    fun setPointerSpeed(index: Int) {
        val i = index.coerceIn(0, PointerSpeed.FACTORS.lastIndex)
        pointerSpeedFlow.value = i
        prefs.edit().putInt("pointerSpeed", i).apply()
    }

    private fun readBoolean(key: String): Boolean = try {
        prefs.getBoolean(key, true)
    } catch (_: Exception) {
        true
    }

    private fun readSpeed(): Int = try {
        prefs.getInt("pointerSpeed", PointerSpeed.DEFAULT).coerceIn(0, PointerSpeed.FACTORS.lastIndex)
    } catch (_: Exception) {
        PointerSpeed.DEFAULT
    }

    private fun windowOrderKey(mac: String) = "windowOrder:$mac"
}
