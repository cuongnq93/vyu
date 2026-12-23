package io.github.cuongnq93.vyu.protocol.model

import kotlinx.serialization.Serializable

/** One way to reach the Mac from afar (Remote.swift). */
@Serializable
data class MacAddress(val host: String, val port: Int? = null, val kind: String, val via: String) {
    companion object {
        const val VPN = "vpn"
        const val LAN = "lan"
        const val INTERNET = "internet"
    }
}

/** Inside kind 18: who this Mac is and how to reach it from afar. */
@Serializable
data class MacInfo(
    val v: Int = 1,
    val macID: String,
    val name: String,
    val issuedAt: Double,
    val remoteAccess: Boolean,
    val remotePort: Int,
    val internet: Boolean,
    val addresses: List<MacAddress>,
    /** What kind of Mac it is (password spec §4.7): laptop, mini, imac, studio, pro or desktop; null from a Mac before it. Any other value reads as desktop. */
    val form: String? = null,
)

/** Kind 18: `info` is base64 of MacInfo's exact JSON bytes, `key` base64 of the Mac's X9.63 point, `sig` base64 of a DER ECDSA signature over those bytes. */
@Serializable
data class SignedMacInfo(val info: String, val key: String, val sig: String)

/** Kind 19, the one message of a pairing connection. */
@Serializable
data class PairRequest(
    val v: Int = VERSION,
    val method: String,
    val proof: String,
    val name: String,
    val model: String? = null,
    val cable: Boolean? = null,
) {
    companion object {
        const val VERSION = 1
        const val QR = "qr"
        const val CODE = "code"
        const val ASK = "ask"
        const val CANCEL = "cancel"

        /** Kind 19's second generation (password spec §4.1): its two methods, at v 2. */
        const val PASSWORD_VERSION = 2
        const val PASSWORD = "password"
        const val ONE_TIME = "oneTime"

        /** The generation a method belongs to (Remote.swift's PairRequest.version(for:)). */
        fun versionFor(method: String): Int = if (method == PASSWORD || method == ONE_TIME) PASSWORD_VERSION else VERSION

        /** A request at its method's own generation, which the Mac judges it by. */
        fun make(method: String, proof: String, name: String, model: String?): PairRequest =
            PairRequest(v = versionFor(method), method = method, proof = proof, name = name, model = model)
    }
}

/** Kind 20, the Mac's answer to kind 19; the Mac then closes the connection. */
@Serializable
data class PairResult(
    val ok: Boolean,
    val proof: String? = null,
    val macID: String? = null,
    val name: String? = null,
    val recognitionKey: String? = null,
    val reason: String? = null,
    val triesLeft: Int? = null,
    val retryAfter: Double? = null,
    val method: String? = null,
    val message: String? = null,
    /** "guest" for the one-time password: let in for one session, saved nowhere. */
    val access: String? = null,
) {
    companion object {
        /** A password's refusals (second generation only, each with its `message`). */
        const val WRONG_PASSWORD = "password"
        const val PAUSED = "paused"
        const val OFF = "off"

        /** `access`'s one value. */
        const val GUEST = "guest"

        const val CODE = "code"
        const val CLOSED = "closed"
        const val EXPIRED = "expired"
        const val STOPPED = "stopped"
        const val BUSY = "busy"
        const val SHOWN = "shown"
        const val OPEN_ON_MAC = "openOnMac"
        const val LOCKED = "locked"

        /** `method` of an ok without a proof: paired over the USB cable, which an Android device never claims. */
        const val CABLE = "cable"

        val KNOWN_REASONS = setOf(CODE, CLOSED, EXPIRED, STOPPED, BUSY, SHOWN, OPEN_ON_MAC, LOCKED)
    }
}

/** Kind 22: why the Mac is about to close the session, and what to do then. */
@Serializable
data class Goodbye(
    val reason: String,
    val message: String? = null,
    val minimumVersion: String? = null,
    val reconnect: Boolean? = null,
) {
    companion object {
        const val REMOVED = "removed"
        const val REMOTE_OFF = "remoteOff"
        const val INTERNET_OFF = "internetOff"
        const val QUIT = "quit"
        const val BUSY = "busy"
        const val PAIRING_REQUIRED = "pairingRequired"
        const val UPDATE = "update"

        /** The Mac's user ended this guest's session: always with `message` and `reconnect` false. */
        const val GUEST_ENDED = "guestEnded"
    }
}
