package app.sill.android.session

import android.content.Context

/**
 * This device's own settings and memory, kept on this device and never sent to the Mac (backup is
 * off in the manifest). For now only the order of the Sill bar's thumbnails, per Mac; Tasks 11, 12
 * and 14 add the hints already shown and the three "This device" settings.
 */
class DevicePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("sill_device", Context.MODE_PRIVATE)

    /** The window ids the person arranged for [mac], first to last; empty when none or unreadable. */
    fun windowOrder(mac: String): List<Long> = try {
        prefs.getString(windowOrderKey(mac), null).orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
    } catch (_: Exception) {
        emptyList()
    }

    fun setWindowOrder(mac: String, ids: List<Long>) {
        prefs.edit().putString(windowOrderKey(mac), ids.joinToString(",")).apply()
    }

    private fun windowOrderKey(mac: String) = "windowOrder:$mac"
}
