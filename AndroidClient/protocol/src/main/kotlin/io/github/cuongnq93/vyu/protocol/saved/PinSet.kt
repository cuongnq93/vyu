package io.github.cuongnq93.vyu.protocol.saved

/**
 * The keys a session dialed at a typed address no saved Mac was reached at may be answered with
 * (spec §6): every saved Mac's that has not removed this device ([SavedMac.revoked]) and is not
 * suspected of no longer knowing it, so a Mac paired at home is found by its key at any address
 * (Tailscale's, say) without an ask, and no key outside the saved, trusted set is ever taken for a
 * session. An empty set dials nothing: the address asks, as before. The bridge until
 * RemoteDialPolicy (plan 5).
 */
object PinSet {
    /** The saved Macs whose keys may answer, in the saved order: not revoked, not in [suspected] (Mac IDs), with a key that reads. */
    fun trusted(saved: SavedMacs, suspected: Set<String>): List<SavedMac> =
        saved.macs.filter { !it.revoked && it.macID !in suspected && it.fingerprintBytes.isNotEmpty() }

    /** The Mac of [trusted] whose key is [fingerprint] (the key the handshake saw), or null. */
    fun answering(trusted: List<SavedMac>, fingerprint: ByteArray): SavedMac? =
        if (fingerprint.isEmpty()) null else trusted.firstOrNull { it.fingerprintBytes.contentEquals(fingerprint) }
}
