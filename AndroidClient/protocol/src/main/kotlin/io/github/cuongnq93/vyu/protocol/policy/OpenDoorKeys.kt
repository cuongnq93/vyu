package io.github.cuongnq93.vyu.protocol.policy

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

        /** A guest's Mac: pinned to the key its one-time password paired with; never any other. */
        GUEST,
    }

    /** The key the last session under each Bonjour name of an open door saw. */
    private val seen = HashMap<String, ByteArray>()

    /**
     * The pin a session's target takes once its handshake saw [fingerprint], or null when it keeps
     * the one it has: an open door's with none takes that key; any other pin stays (an open door's
     * that had one is the key that answered). An open door's key is remembered under [rowName].
     */
    fun sessionUp(door: Door, pin: ByteArray?, rowName: String?, fingerprint: ByteArray): ByteArray? {
        if (door != Door.OPEN || fingerprint.isEmpty()) return null
        val kept = pin ?: fingerprint
        if (rowName != null) seen[rowName] = kept.copyOf()
        return if (pin == null) fingerprint.copyOf() else null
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

    /** What follows when the pin refused the key that answered (PinMismatchException), by the dial's door. */
    enum class PinRefused {
        /** A typed address answered with a key no trusted saved Mac has: it asks, as an unknown Mac's address always has. */
        ASK,

        /** An open door's automatic redial met another key: the reconnect ends, "‹Mac› answered with another key…", and a tap takes any key. */
        OTHER_KEY,

        /** A saved Mac's address answered with another key: "This isn't the ‹Mac› this device paired with." */
        NOT_THAT_MAC,

        /** Another key answered as the guest's Mac: the guest session is over. Nothing is marked. */
        GUEST_ENDED,
    }

    companion object {
        /** The door of a dial: a typed address's key set, a saved Mac's, else an open door's. */
        fun door(saved: Boolean, byKey: Boolean, guest: Boolean = false): Door = when {
            guest -> Door.GUEST
            byKey -> Door.BY_KEY
            saved -> Door.SAVED
            else -> Door.OPEN
        }

        /** What a session's end with the pin refusing the key that answered does, for a dial of [door]. */
        fun pinRefused(door: Door): PinRefused = when (door) {
            Door.BY_KEY -> PinRefused.ASK
            Door.OPEN -> PinRefused.OTHER_KEY
            Door.SAVED -> PinRefused.NOT_THAT_MAC
            Door.GUEST -> PinRefused.GUEST_ENDED
        }
    }
}
