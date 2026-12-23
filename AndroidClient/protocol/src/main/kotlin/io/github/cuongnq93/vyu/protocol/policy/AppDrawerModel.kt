package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.AppInfo
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.WindowInfo

/** An app with windows on the Mac, in the Apps drawer's "Open now"; its name is its first window's. */
data class OpenApp(val bundleID: String, val name: String, val windows: List<WindowInfo>)

/**
 * What the Apps drawer lists (iOSClient's AppDrawer, spec §11): the Mac's open apps, grouped from its
 * window list and kept in its front-to-back order, then the installed apps with no window, by name.
 * A search keeps the apps whose name holds it, ignoring case and the spaces around it.
 */
object AppDrawerModel {
    fun openApps(windows: List<WindowInfo>, query: String): List<OpenApp> {
        val grouped = LinkedHashMap<String, MutableList<WindowInfo>>()
        for (w in windows) grouped.getOrPut(w.bundleID) { ArrayList() }.add(w)
        return grouped.map { (bundleID, ws) -> OpenApp(bundleID, ws.first().appName, ws) }.filter { matches(it.name, query) }
    }

    /** Installed apps with no window, by name whatever its case (iOS sorts with the Finder's rule; this one is plainer). */
    fun closedApps(apps: List<AppInfo>, windows: List<WindowInfo>, query: String): List<AppInfo> {
        val running = windows.mapTo(HashSet()) { it.bundleID }
        return apps.filter { it.bundleID !in running && matches(it.name, query) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** The window a tap on [app] streams: its first, or the one after the window that streams now, round to the first. */
    fun windowToShow(app: OpenApp, active: StreamSource): Long? {
        if (app.windows.isEmpty()) return null
        val showing = (active as? StreamSource.Window)?.let { a -> app.windows.indexOfFirst { it.id == a.id } } ?: -1
        return app.windows[(showing + 1) % app.windows.size].id
    }

    /** The app whose window streams now; null for the Desktop, nothing, or a window the list no longer has. */
    fun activeBundleID(windows: List<WindowInfo>, active: StreamSource): String? {
        val id = (active as? StreamSource.Window)?.id ?: return null
        return windows.firstOrNull { it.id == id }?.bundleID
    }

    /**
     * Where the search matched in [name]: the first occurrence of the trimmed [query], ignoring case, as chars of
     * [name] (one char of the query is one char of the name, so the range is as long as the trimmed query).
     * Null for an empty query or no match; agrees with the filter above.
     */
    fun matchRange(name: String, query: String): IntRange? {
        val q = query.trim()
        if (q.isEmpty()) return null
        val at = name.indexOf(q, ignoreCase = true)
        return if (at < 0) null else at until at + q.length
    }

    private fun matches(name: String, query: String): Boolean = query.trim().let { it.isEmpty() || matchRange(name, it) != null }
}
