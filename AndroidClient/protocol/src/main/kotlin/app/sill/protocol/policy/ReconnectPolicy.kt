package app.sill.protocol.policy

/**
 * The automatic reconnect at home (iOSClient's DiscoveryPolicy.redialRow and reconnectLine, spec
 * §12): a dial at once, then 5, 10 and 20 s after the last one started, then every 30 s, 12 dials
 * at most, only while the app is in front.
 */
object ReconnectPolicy {
    const val MAX_DIALS = 12

    /** A reconnect waits this long after the Mac's row left the network before it dials from afar. */
    const val REMOTE_AFTER_LAN_MS = 10_000L

    /**
     * When the reconnect may dial [macID] from afar (Android spec §12): never while this network lists
     * it (it reconnects at home at once); [REMOTE_AFTER_LAN_MS] after its row went; at once when no row
     * of it went since the browser started (a session that was away all along).
     *
     * Callers filter out guests and revoked Macs first (neither is ever dialed from afar). Task 13 adds
     * Swift's loss wait, `max(lostAt + 3 s, leftAt + 10 s)`, the exception for a path change and the 120 s
     * redial window (iOSClient/DiscoveryPolicy.swift `remoteDialDue`).
     */
    fun remoteDialAt(sightings: LanSightings, macID: String, nowMs: Long): Long? {
        if (sightings.isListed(macID)) return null
        val gone = sightings.goneAt(macID) ?: return nowMs
        return maxOf(nowMs, gone + REMOTE_AFTER_LAN_MS)
    }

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
 * NSD reports nothing while the browser is stopped (Android stops it while streaming), so Task 13 calls
 * [browserStopped] whenever the browser stops or is made again.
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
