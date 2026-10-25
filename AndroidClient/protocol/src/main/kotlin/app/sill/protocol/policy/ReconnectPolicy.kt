package app.sill.protocol.policy

/**
 * The automatic reconnect at home (iOSClient's DiscoveryPolicy.redialRow and reconnectLine, spec
 * §12): a dial at once, then 5, 10 and 20 s after the last one started, then every 30 s, 12 dials
 * at most, only while the app is in front.
 */
object ReconnectPolicy {
    const val MAX_DIALS = 12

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
 * with no alert to read (plan 1's results). Two such drops in a row from a saved Mac read as "it may
 * no longer know this device": the app offers to pair again. Never a reason to mark it revoked.
 */
class RefusalSuspicion {
    private var drops = 0

    /** A pinned handshake ended before the first window list; true once that has happened [THRESHOLD] times in a row. */
    fun dropped(): Boolean {
        drops++
        return drops >= THRESHOLD
    }

    /** A window list came: the count starts again. */
    fun connected() {
        drops = 0
    }

    companion object {
        const val THRESHOLD = 2
    }
}
