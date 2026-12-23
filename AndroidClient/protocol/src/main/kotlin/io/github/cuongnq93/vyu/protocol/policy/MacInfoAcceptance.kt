package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.model.MacInfo
import io.github.cuongnq93.vyu.protocol.model.SignedMacInfo
import io.github.cuongnq93.vyu.protocol.pairing.MacInfoSignature
import io.github.cuongnq93.vyu.protocol.saved.SavedAddresses
import io.github.cuongnq93.vyu.protocol.saved.SavedMac

/**
 * Whether a session's kind 18 updates a saved Mac (spec §3, the security review of 2026-11-08): only
 * on a session pinned to a saved Mac's key, never a guest's, an open door's or an unsaved address's;
 * signed by that very key, which is also the session's; newer than the one taken. A kind 18 is where a
 * Mac says where to find it from afar, so one taken from anything else would point this device's next
 * dial, and every password and keystroke after it, where its sender chose.
 */
object MacInfoAcceptance {
    sealed interface Verdict {
        /** [addresses]: the info's, filtered (SavedAddresses), for SavedMac.applying. */
        data class Accepted(val info: MacInfo, val addresses: List<MacAddress>) : Verdict
        data class Refused(val why: Why) : Verdict
    }

    enum class Why { GUEST, NO_SAVED_MAC, NOT_PINNED, SIGNATURE, OTHER_KEY, OTHER_MAC, NOT_NEWER }

    /**
     * [sessionFingerprint]: the key the session's handshake saw; [sessionPin]: the key it was pinned to
     * (null for a dial that took any key); [mac]: the saved record the session is with, as saved now.
     */
    fun judge(signed: SignedMacInfo, sessionFingerprint: ByteArray, sessionPin: ByteArray?, mac: SavedMac?, guest: Boolean, allowLoopback: Boolean): Verdict {
        if (guest) return Verdict.Refused(Why.GUEST)
        if (mac == null) return Verdict.Refused(Why.NO_SAVED_MAC)
        val saved = mac.fingerprintBytes
        if (sessionPin == null || saved.isEmpty() || !sessionPin.contentEquals(saved)) return Verdict.Refused(Why.NOT_PINNED)
        val v = MacInfoSignature.verify(signed) ?: return Verdict.Refused(Why.SIGNATURE)
        if (!v.fingerprint.contentEquals(sessionFingerprint) || !v.fingerprint.contentEquals(saved)) return Verdict.Refused(Why.OTHER_KEY)
        if (v.info.macID != mac.macID) return Verdict.Refused(Why.OTHER_MAC)
        val issued = v.info.issuedAt
        if (!issued.isFinite() || issued <= (mac.issuedAt ?: 0.0)) return Verdict.Refused(Why.NOT_NEWER)
        return Verdict.Accepted(v.info, SavedAddresses.filtered(v.info.addresses, allowLoopback))
    }
}
