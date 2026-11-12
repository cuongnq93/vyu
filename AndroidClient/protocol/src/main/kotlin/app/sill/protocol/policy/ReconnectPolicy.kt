package app.sill.protocol.policy

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * The automatic reconnect (iOSClient's DiscoveryPolicy.redialRow, reconnectLine and remoteDialDue,
 * spec §12): at home a dial at once, then 5, 10 and 20 s after the last one started, then every 30 s,
 * 12 dials at most; from afar ([next]) within 120 s of the loss, again 2, 4, 8, then every 10 s after a
 * failure, never counted among the dials at home. Only while the app is in front.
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
     * What the reconnect knows at one look (iOSClient/StreamClient+Remote.swift's reconnectIfListed).
     * [rowDials]: the dials at home (the Mac's row, or its last address) that did not connect, the last
     * started at [lastRowDialAtMs]; remote attempts never count there. [remoteFromMs]: the loss, or the
     * return to the front; [nextRemoteAtMs]: a failed remote dial's retry (0: none); [goneAtMs]: when the
     * Mac's row left the network (LanSightings); [lastWasAway]: the lost session reached the Mac from afar
     * ([wasAway]).
     */
    data class Look(
        val listed: Boolean,
        val rowDials: Int,
        val lastRowDialAtMs: Long?,
        val remoteAllowed: Boolean,
        val saved: Boolean,
        val revoked: Boolean,
        val guest: Boolean,
        val hasCandidates: Boolean,
        /** RefusalSuspicion's: the Mac may no longer know this device, so its next connection asks; never dialed from afar. */
        val suspected: Boolean,
        val lastWasAway: Boolean,
        val remoteFromMs: Long,
        val nextRemoteAtMs: Long,
        val pathChanged: Boolean,
        val goneAtMs: Long?,
        val nowMs: Long,
    )

    sealed interface Next {
        /** The Mac's row, now. */
        data object DialRow : Next

        /** The home schedule's back-off: look again at [atMs] (or when the rows change). */
        data class WaitRow(val atMs: Long) : Next

        /** The saved Mac from afar, now. */
        data object DialRemote : Next

        /** A remote dial comes due at [atMs] (or the rows change first). */
        data class WaitRemote(val atMs: Long) : Next

        /** Where the lost session ran, on this network: a session at home whose Mac the browser does not list. */
        data object DialLast : Next

        /** Nothing to dial but a row: the rows are watched, and nothing else is dialed. */
        data object WaitForRow : Next

        /** The home schedule ran out: "Stopped trying…". */
        data object Stop : Next
    }

    /** What to do, and whether remote dials are still allowed after this look (the window's end turns them off for good). */
    data class Decision(val next: Next, val remoteAllowed: Boolean)

    /**
     * One look of the reconnect, as Swift's: a listed row on the home schedule ([delayAfter], 12 dials
     * at most), never a remote dial while listed; else, for a saved Mac neither a guest nor removed with
     * remote dials allowed, a remote dial (Swift's `remoteDialDue`: [REMOTE_AFTER_LOSS_MS] after
     * [Look.remoteFromMs], not within [REMOTE_AFTER_LAN_MS] of its row going unless the path changed,
     * not before a failure's retry); the end of [REMOTE_WINDOW_MS], or a due time at or past it, ends
     * remote dials and the rows are still watched. Without remote dials, a session that was away waits
     * for a row (its last address is a remote one: never dialed by itself, a guest's included); one at
     * home dials its last address on the home schedule.
     */
    fun next(look: Look): Decision {
        val now = look.nowMs
        var allowed = look.remoteAllowed && look.saved && !look.guest && !look.revoked && !look.suspected
        if (look.listed) return Decision(homeDial(look, Next.DialRow), allowed)
        if (allowed) {
            val windowEnd = look.remoteFromMs + REMOTE_WINDOW_MS
            var due = look.remoteFromMs + REMOTE_AFTER_LOSS_MS
            if (!look.pathChanged) look.goneAtMs?.let { due = maxOf(due, it + REMOTE_AFTER_LAN_MS) }
            due = maxOf(due, look.nextRemoteAtMs)
            when {
                // No candidates ends remote dials for good: they come from the saved record's addresses, which a
                // reconnect never gains (kind 18 comes only on a session), so none would come later.
                now >= windowEnd || due >= windowEnd || !look.hasCandidates -> allowed = false
                due <= now -> return Decision(Next.DialRemote, true)
                else -> return Decision(Next.WaitRemote(due), true)
            }
        }
        if (look.lastWasAway) return Decision(Next.WaitForRow, allowed)
        return Decision(homeDial(look, Next.DialLast), allowed)
    }

    /** [dial] on the home schedule: now, after the back-off, or no more. */
    private fun homeDial(look: Look, dial: Next): Next {
        val wait = delayAfter(look.rowDials) ?: return Next.Stop
        val last = look.lastRowDialAtMs ?: return dial
        val at = last + wait
        return if (look.rowDials == 0 || look.nowMs >= at) dial else Next.WaitRow(at)
    }

    /**
     * Whether a session reached its Mac from afar: by a remote dial ([remoteRoute]); never a row of this
     * network's ([fromRow]); else by the [address] it was dialed at, as resolved (a typed name by what it
     * resolved to): at home when loopback, link-local, an IPv4 address in one of [localIPv4]'s subnets or an
     * IPv6 one in one of [localIPv6]'s prefixes; away otherwise, and when it was never resolved.
     */
    fun wasAway(remoteRoute: Boolean, fromRow: Boolean, address: InetAddress?, localIPv4: List<LocalIPv4>, localIPv6: List<LocalIPv6>): Boolean {
        if (remoteRoute) return true
        if (fromRow) return false
        val a = address ?: return true
        if (a.isLoopbackAddress || a.isLinkLocalAddress) return false
        val bytes = a.address.map { it.toInt() and 0xFF }
        return when (a) {
            is Inet4Address -> localIPv4.none { RemoteDialPolicy.IPv4.sameNetwork(bytes.toIntArray(), it.address.toIntArray(), it.prefix) }
            is Inet6Address -> localIPv6.none { samePrefix(bytes, it.address, it.prefix) }
            else -> true
        }
    }

    /** Whether two addresses of one family share their first [prefix] bits. */
    private fun samePrefix(a: List<Int>, b: List<Int>, prefix: Int): Boolean {
        if (a.size != b.size || prefix !in 1..a.size * 8) return false
        var bits = prefix
        for (i in a.indices) {
            val n = bits.coerceIn(0, 8)
            if (n == 0) break
            val mask = (0xFF shl (8 - n)) and 0xFF
            if ((a[i] and mask) != (b[i] and mask)) return false
            bits -= 8
        }
        return true
    }

    /**
     * Whether a row of the reconnect's Mac listed afresh is dialed now: once the first look has run (a goodbye
     * "quit"'s 3 s stand), in front, and with no dial under way, or one from afar with no window list yet,
     * which the row takes over (Swift's reconnectIfListed); never a dial at home's.
     */
    fun rowTakesOver(listedAfresh: Boolean, looked: Boolean, foreground: Boolean, dialUnderWay: Boolean, dialIsRemote: Boolean): Boolean =
        listedAfresh && looked && foreground && (!dialUnderWay || dialIsRemote)

    enum class AfterRemoteFailure {
        /** A drop that makes the Mac suspected of no longer knowing this device: it asks next time. */
        SUSPECT,

        /** The reconnect's next remote dial after [remoteRetryMs]. */
        RETRY,

        /** The Mac answered for good (another key, this device removed, Remote Access off): no more remote dials, the rows still count. */
        END_REMOTE,

        /** A tap's dial that dropped once: dialed once more, as a drop at home is. */
        DIAL_AGAIN,

        /** A tap's dial: the words why. */
        SAY_WHY,
    }

    /** What a failed remote dial does (Swift's remoteDialFailed); [suspectedNow]: RefusalSuspicion's verdict on a drop. */
    fun afterRemoteFailure(f: RemoteDialPolicy.Failure, automatic: Boolean, suspectedNow: Boolean): AfterRemoteFailure = when (f) {
        RemoteDialPolicy.Failure.DROPPED -> when {
            suspectedNow -> AfterRemoteFailure.SUSPECT
            automatic -> AfterRemoteFailure.RETRY
            else -> AfterRemoteFailure.DIAL_AGAIN
        }
        RemoteDialPolicy.Failure.WRONG_MAC, RemoteDialPolicy.Failure.REVOKED, RemoteDialPolicy.Failure.REMOTE_OFF ->
            if (automatic) AfterRemoteFailure.END_REMOTE else AfterRemoteFailure.SAY_WHY
        else -> if (automatic) AfterRemoteFailure.RETRY else AfterRemoteFailure.SAY_WHY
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
