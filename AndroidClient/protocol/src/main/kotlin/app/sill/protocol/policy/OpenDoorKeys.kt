package app.sill.protocol.policy

/**
 * The key an automatic redial pins (iOSClient's DiscoveryPolicy.trust(readyWith:), reconnectKey and
 * reconnectTrust, and StreamClient's openKeys; the security review of 2026-11-08, A1). A tap on an
 * open door's row (Require pairing off, TXT `p=0`) takes any key, and the reconnect finds that row
 * again by its Bonjour name or its address alone, which anyone on the network can take: with any key
 * there, the session, and every touch and key this device sends, went with no tap to whatever took
 * them. So an open door's session keeps the key its handshake saw ([sessionUp]), and every automatic
 * redial ([redial]: the reconnect after a loss, the return from the background) is pinned to it;
 * another key ends the reconnect, and a tap still connects with any key. The key the last session
 * under each Bonjour name saw is kept in memory too, for a redial whose own session saw none. A saved
 * Mac's dial (pinned to its saved key) and a typed address's (the saved Macs' keys, PinSet) are left
 * as they are. Main thread.
 */
class OpenDoorKeys {
    /** What a dial is, as far as its pin goes. */
    enum class Door {
        /** A saved Mac's: pinned to its saved key. */
        SAVED,

        /** A typed address no saved Mac was reached at: any saved Mac's key (PinSet), then the Mac whose key answered. */
        BY_KEY,

        /** An unsaved Mac whose door lets any device in: a tap takes any key. */
        OPEN,
    }

    /** The key the last session under each Bonjour name of an open door saw. */
    private val seen = HashMap<String, ByteArray>()

    /**
     * The pin a session keeps once its handshake saw [fingerprint]: an open door's with none takes
     * that key, which is remembered under [rowName]; any other pin is unchanged (an open door's that
     * had one is the key that answered).
     */
    fun sessionUp(door: Door, pin: ByteArray?, rowName: String?, fingerprint: ByteArray): ByteArray? {
        if (door != Door.OPEN || fingerprint.isEmpty()) return pin
        val kept = pin ?: fingerprint.copyOf()
        if (rowName != null) seen[rowName] = kept.copyOf()
        return kept
    }

    /**
     * The pin an automatic redial uses: its own; for an open door that has none, the key the last
     * session under [rowName] saw, else none (no session there has seen a key).
     */
    fun redial(door: Door, pin: ByteArray?, rowName: String?): ByteArray? {
        if (door != Door.OPEN || pin != null) return pin
        return rowName?.let { seen[it]?.copyOf() }
    }

    /** The key the last session under [rowName] saw, if one did. */
    fun last(rowName: String): ByteArray? = seen[rowName]?.copyOf()

    companion object {
        /** The door of a dial: a saved Mac's, a typed address's key set, else an open door's. */
        fun door(saved: Boolean, byKey: Boolean): Door = when {
            saved -> Door.SAVED
            byKey -> Door.BY_KEY
            else -> Door.OPEN
        }
    }
}
