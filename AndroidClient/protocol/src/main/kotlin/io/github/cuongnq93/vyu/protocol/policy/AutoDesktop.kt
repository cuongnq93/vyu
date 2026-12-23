package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.StreamSource

/**
 * When the device asks for the Desktop by itself (iOSClient's DiscoveryPolicy.autoDesktop, spec
 * §8): the Mac streams nothing. At once on a fresh session, at most every 10 s; after the watched
 * window closed, 2 s plus the worst round trip later, and not at all if the person picked something
 * meanwhile. Times in milliseconds of one monotonic clock.
 */
class AutoDesktop(private val spacingMs: Long = 10_000, private val closedWaitMs: Long = 2_000) {
    private var lastAskAt: Long? = null
    private var pickedAt: Long? = null

    /** A window list says [active], the one before said [previous]: how long from [now] to wait before asking, or null not to ask. */
    fun onList(active: StreamSource, previous: StreamSource?, now: Long, worstRttMs: Long): Long? {
        if (active != StreamSource.None) return null
        val wait = if (previous is StreamSource.Window) closedWaitMs + worstRttMs else 0L
        val spaced = lastAskAt?.let { maxOf(0L, it + spacingMs - now) } ?: 0L
        return maxOf(wait, spaced)
    }

    /** The ask scheduled at [scheduledAt] is due at [now]: whether to send it (nothing was picked since it was scheduled). */
    fun due(scheduledAt: Long, now: Long): Boolean {
        if (pickedAt?.let { it >= scheduledAt } == true) return false
        lastAskAt = now
        return true
    }

    /** The person picked a source (a window, the Desktop) at [now]. */
    fun userPicked(now: Long) {
        pickedAt = now
    }
}
