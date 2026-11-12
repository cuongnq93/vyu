package app.sill.protocol.policy

import app.sill.protocol.client.PairingClient

/**
 * A guest's Mac (password spec §6.5): let in for one session by the one-time password, kept in memory
 * alone. Never in saved-macs.json, PinSet, a Remote row or SavedMac.worked; its kind 18 is never taken.
 * Found again by the Bonjour name of the row it paired at ([bonjourName]; spec Q3: the host gives a guest
 * a random recognition key, so its tag names nothing), else at [hostPort], always pinned to [fingerprint].
 */
class GuestMac(val macID: String, val fingerprint: ByteArray, val name: String, val bonjourName: String?, val hostPort: String)

object GuestPolicy {
    /** The Mac forgets its guest this long after the guest's last session (GuestPass.grace on the host). */
    const val GRACE_MS = 60_000L

    /** A reconnect may still dial the guest's Mac, [lostAtMs] being when its session was lost. */
    fun reconnectAllowed(lostAtMs: Long, nowMs: Long): Boolean = nowMs - lostAtMs < GRACE_MS

    fun of(answer: PairingClient.Answer.Guest, bonjourName: String?, hostPort: String): GuestMac =
        GuestMac(answer.macID, answer.macFingerprint.copyOf(), answer.name, bonjourName, hostPort)
}
