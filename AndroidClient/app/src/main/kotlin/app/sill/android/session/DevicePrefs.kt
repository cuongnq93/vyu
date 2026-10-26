package app.sill.android.session

import android.content.Context

/**
 * This device's own settings and memory, kept on this device and never sent to the Mac (backup is
 * off in the manifest). The order of the Sill bar's thumbnails, per Mac, and how often the
 * trackpad's hint has shown; Tasks 12 and 14 add the other hints and the three "This device" settings.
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

    private fun windowOrderKey(mac: String) = "windowOrder:$mac"
}
