package app.sill.protocol.policy

/**
 * The automatic reconnect (iOSClient's DiscoveryPolicy.redialRow, reconnectLine and remoteDialDue,
 * spec §12): at home a dial at once, then 5, 10 and 20 s after the last one started, then every 30 s,
 * 12 dials at most; from afar ([remoteDialAt]) within 120 s of the loss, again 2, 4, 8, then every 10 s
 * after a failure. Only while the app is in front.
 */
object ReconnectPolicy {
    const val MAX_DIALS = 12

    /** A reconnect waits this long after the Mac's row left the network before it dials from afar (Swift's networkGrace). */
    const val REMOTE_AFTER_LAN_MS = 10_000L

    /** And this long after the loss (Swift's remoteWait). */
    const val REMOTE_AFTER_LOSS_MS = 3_000L

    /** No automatic remote dial this long after the loss (Swift's redialWindow). */
    const val REMOTE_WINDOW_MS = 120_000L

    /**
     * When the reconnect may dial [macID] from afar (iOSClient/DiscoveryPolicy.swift's `remoteDialDue`): never
     * while this network lists it (it reconnects at home), never once [REMOTE_WINDOW_MS] have passed since
     * the loss at [lostAtMs] (null: no dial, and none later). Otherwise [REMOTE_AFTER_LOSS_MS] after the loss,
     * and not within [REMOTE_AFTER_LAN_MS] of the moment its row went (LanSightings: a Mac the network
     * listed moments ago is taken to be blinking, not gone) unless this device's path changed since the
     * loss ([pathChanged]: it left home, or Wi-Fi became cellular). The time returned is never before
     * [nowMs]: a dial due already is due now.
     *
     * Callers filter out guests and revoked Macs first (neither is ever dialed from afar).
     */
    fun remoteDialAt(sightings: LanSightings, macID: String, lostAtMs: Long, pathChanged: Boolean, nowMs: Long): Long? {
        if (sightings.isListed(macID)) return null
        val windowEnd = lostAtMs + REMOTE_WINDOW_MS
        if (nowMs >= windowEnd) return null
        var due = lostAtMs + REMOTE_AFTER_LOSS_MS
        if (!pathChanged) sightings.goneAt(macID)?.let { due = maxOf(due, it + REMOTE_AFTER_LAN_MS) }
        if (due >= windowEnd) return null
        return maxOf(nowMs, due)
    }

    /** The wait before the next automatic remote dial after [failures] failed ones (Swift's remoteRetry: 2, 4, 8, then every 10 s). */
    fun remoteRetryMs(failures: Int): Long = REMOTE_RETRY_MS[failures.coerceIn(1, REMOTE_RETRY_MS.size) - 1]

    private val REMOTE_RETRY_MS = longArrayOf(2_000L, 4_000L, 8_000L, 10_000L)

    enum class Line { RECONNECTING, QUIET, STOPPED }

    /** How long after the last dial started the next one starts, [dials] dials made; null after the last. */
    fun delayAfter(dials: Int): Long? = when {
        dials <= 0 -> 0L
        dials == 1 -> 5_000L
        dials == 2 -> 10_000L
        dials == 3 -> 20_000L
        dials < MAX_DIALS -> 30_000L
        else -> null
    }

    /** The words over the picture after [dials] dials that did not connect. */
    fun line(dials: Int): Line = when {
        dials >= MAX_DIALS -> Line.STOPPED
        dials >= 3 -> Line.QUIET
        else -> Line.RECONNECTING
    }
}

/**
 * A real Mac refuses a key it no longer knows by closing the connection right after the handshake,
 * with no alert to read (plan 1's results). Two such drops in a row from the same saved Mac read as
 * "it may no longer know this device": the app offers to pair again. Never a reason to mark it
 * revoked, and one Mac's drop says nothing about another.
 */
class RefusalSuspicion {
    private var mac: String? = null
    private var drops = 0

    /**
     * A pinned handshake to [macID] ended before the first window list; true once that Mac has done so
     * [THRESHOLD] times in a row. A drop from another Mac starts the count again, for that Mac.
     */
    fun dropped(macID: String): Boolean {
        if (macID != mac) {
            mac = macID
            drops = 0
        }
        drops++
        return drops >= THRESHOLD
    }

    /** A window list came: the count starts again. */
    fun connected() {
        mac = null
        drops = 0
    }

    companion object {
        const val THRESHOLD = 2
    }
}

/**
 * When each saved Mac's row left the network (iOS's sightings by Mac ID): the moment it went, kept while it
 * stays gone, forgotten once it is listed again. A restarted browser's first (empty) list makes every Mac
 * listed before "gone" then, so a remote dial waits for the network to show it again first. Main thread.
 *
 * NSD reports nothing while the browser is stopped (Android stops it while streaming), so StreamClient
 * calls [browserStopped] whenever the browser stops or is made again.
 */
class LanSightings {
    private var listed: Set<String> = emptySet()
    private val gone = HashMap<String, Long>()

    fun update(listedMacIDs: Set<String>, nowMs: Long) {
        for (id in listed - listedMacIDs) gone.putIfAbsent(id, nowMs)
        for (id in listedMacIDs) gone.remove(id)
        listed = listedMacIDs
    }

    /** The browser stopped: every Mac listed is gone as of [nowMs] (nothing will say so later). */
    fun browserStopped(nowMs: Long) = update(emptySet(), nowMs)

    fun isListed(macID: String): Boolean = macID in listed

    fun goneAt(macID: String): Long? = gone[macID]
}
