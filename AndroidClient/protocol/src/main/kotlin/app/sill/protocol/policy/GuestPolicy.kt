package app.sill.protocol.policy

import app.sill.protocol.client.PairingClient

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

    fun of(answer: PairingClient.Answer.Guest, bonjourName: String?, hostPort: String): GuestMac =
        GuestMac(answer.macID, answer.macFingerprint.copyOf(), answer.name, bonjourName, hostPort)
}
