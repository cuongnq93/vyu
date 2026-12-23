package io.github.cuongnq93.vyu.protocol.pairing

/** How a Mac's home door speaks, from its Bonjour TXT record's `p` (Pairing.swift's HomeDoorTXT). */
enum class HomeDoor {
    /** No `p`: plain TCP, which this client never dials. */
    PLAIN,

    /** `p=1`, or any value but "0", or none: TLS, paired devices only. */
    PAIRING_REQUIRED,

    /** `p=0`: TLS, any device. */
    OPEN;

    companion object {
        const val TXT_KEY = "p"

        /** The door a TXT record describes; a value of null is a key without a value. Keys "p", else "P". */
        fun of(txt: Map<String, String?>): HomeDoor {
            val key = when {
                txt.containsKey("p") -> "p"
                txt.containsKey("P") -> "P"
                else -> return PLAIN
            }
            return if (txt[key] == "0") OPEN else PAIRING_REQUIRED
        }
    }
}
