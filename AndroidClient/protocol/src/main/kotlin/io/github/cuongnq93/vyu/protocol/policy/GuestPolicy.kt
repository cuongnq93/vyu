package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.client.PairingClient

/**
 * A guest's Mac (password spec §6.5): let in for one session by the one-time password, kept in memory
 * alone. Never in saved-macs.json, PinSet, a Remote row or SavedMac.worked; its kind 18 is never taken.
 * Found again by the Bonjour name of the row it paired at ([bonjourName]; spec Q3: the host gives a guest
 * a random recognition key, so its tag names nothing), else at [hostPort], always pinned to [fingerprint].
 */
class GuestMac(val macID: String, val fingerprint: ByteArray, val name: String, val bonjourName: String?, val hostPort: String) {
    // Equality is by content, the fingerprint included, so RowLabel.Guest compares by what the guest is.
    override fun equals(other: Any?): Boolean = other is GuestMac && macID == other.macID &&
        fingerprint.contentEquals(other.fingerprint) && name == other.name &&
        bonjourName == other.bonjourName && hostPort == other.hostPort

    override fun hashCode(): Int = listOf(macID, fingerprint.contentHashCode(), name, bonjourName, hostPort).hashCode()
}

object GuestPolicy {
    /** The Mac forgets its guest this long after the guest's last session (GuestPass.grace on the host). */
    const val GRACE_MS = 60_000L

    /** A reconnect may still dial the guest's Mac, [lostAtMs] being when its session was lost. */
    fun reconnectAllowed(lostAtMs: Long, nowMs: Long): Boolean = nowMs - lostAtMs < GRACE_MS

    /** How long until the guest lost at [lostAtMs] is forgotten: what is left of the grace, never below 0. */
    fun forgetInMs(lostAtMs: Long, nowMs: Long): Long = (GRACE_MS - (nowMs - lostAtMs)).coerceAtLeast(0L)

    /** Whether this device still holds the guest a decision is about. */
    enum class Held {
        /** That very guest. */
        SAME,

        /** None: it was forgotten (its 60 s ran out in the background, or the session ended). */
        NONE,

        /** Another guest, let in since: its own timer decides for it. */
        OTHER,
    }

    /** What becomes of a guest: kept, its session ended (the connect screen, no reconnect), or quietly forgotten. */
    enum class Fate { KEEP, END, FORGET }

    /**
     * The guest's fate when its forget timer fires, when the app comes back to the front with it, and before
     * a reconnect dials it. [sessionUp]: a session with it is connected. [underWay]: something waits to reach
     * it (a reconnect, a dial, a stream screen held for the front). [lostAtMs]: when its last session was
     * lost (or it was let in). Within the grace, or with a session up, nothing changes. Past it, whatever waits
     * for it ends in front; in the background it is only forgotten, and the return ends what waited
     * ([Held.NONE] with something under way). Another guest let in since is never touched.
     */
    fun fate(held: Held, sessionUp: Boolean, underWay: Boolean, foreground: Boolean, lostAtMs: Long, nowMs: Long): Fate = when {
        held == Held.OTHER -> Fate.KEEP
        held == Held.NONE -> if (underWay && foreground) Fate.END else Fate.KEEP
        sessionUp -> Fate.KEEP
        reconnectAllowed(lostAtMs, nowMs) -> Fate.KEEP
        underWay && foreground -> Fate.END
        else -> Fate.FORGET
    }

    /**
     * A goodbye after which the guest is over at once: any that asks for no reconnect (guestEnded, removed,
     * pairing required, a notice). A row that dials a Mac that refused it is never left for 60 s.
     */
    fun endedBy(outcome: GoodbyePolicy.Outcome): Boolean = !outcome.reconnect

    fun of(answer: PairingClient.Answer.Guest, bonjourName: String?, hostPort: String): GuestMac =
        GuestMac(answer.macID, answer.macFingerprint.copyOf(), answer.name, bonjourName, hostPort)
}
