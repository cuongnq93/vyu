package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.PairResult
import io.github.cuongnq93.vyu.protocol.pairing.AddressParser
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import io.github.cuongnq93.vyu.protocol.saved.splitHostPort
import kotlin.math.ceil

/** A wait as the words say it: whole units, rounded up (PasswordCopy.duration in Swift). */
data class Wait(val value: Int, val unit: Unit) {
    enum class Unit { SECONDS, MINUTES, HOURS }
}

/** Which words a refused password gets (kind 20 not ok, to a `password` or `oneTime` request); the app words each. */
sealed interface PasswordRefusal {
    /** "Wrong password. ‹n› tries left.", or "Wrong password." with no count. */
    data class Wrong(val triesLeft: Int?) : PasswordRefusal

    /** "Wrong one-time password. ‹Mac› shows a new one now.": the last try of the one-time password. */
    data object WrongOneTimeLast : PasswordRefusal

    /** "Too many wrong passwords. Try again in ‹wait›.": Pair stays off for [seconds]. */
    data class Paused(val wait: Wait, val seconds: Int) : PasswordRefusal

    /** "‹Mac› has no password set." or "‹Mac›’s one-time password is off." */
    data class Off(val oneTime: Boolean) : PasswordRefusal

    /** "Update Vyu on ‹Mac› to use a password.": an older Mac's `closed` to the second generation. */
    data object OlderMac : PasswordRefusal

    /** "‹Mac› is checking another password. Try again in ‹wait›.": too soon after a wrong one; never retried by itself. */
    data class Busy(val wait: Wait, val seconds: Int) : PasswordRefusal
}

/** Which key a typed password's proof may go to (PasswordCopy.passwordPin, the security review of 2026-11-08). */
sealed interface PasswordPin {
    /** An unknown Mac's row or address: its key, as a probe sees it (password spec §11's accepted risk). */
    data object AnyKey : PasswordPin

    /** A Mac this device knows: this key alone. */
    class Key(val fingerprint: ByteArray) : PasswordPin {
        override fun equals(other: Any?): Boolean = other is Key && fingerprint.contentEquals(other.fingerprint)
        override fun hashCode(): Int = fingerprint.contentHashCode()
    }

    /** No key to pin: no password; the code, which proves the Mac, pairs it. [why] picks the words. */
    data class CodeOnly(val why: CodeOnlyReason) : PasswordPin
}

/** Why no password may go to a row (iOSClient's PasswordPin.CodeOnly); the app words each. */
enum class CodeOnlyReason {
    /** A saved Mac that answered with another key since (suspected). */
    NEW_KEY,

    /** An unsaved row under a saved Mac's Bonjour name: that Mac set up again, or a look-alike. */
    OTHER_MAC,

    /** A saved record without a usable key. */
    NO_KEY,

    /**
     * A plain door (no `p`, a row that needs Vyu updated), which this client never dials: no password and
     * no code to ask for. An open door is an unsaved Mac's row ([PasswordPin.AnyKey]), not this.
     */
    NOT_PAIRABLE,
}

enum class PairingTab { PASSWORD, CODE }

/** What the pairing card opens with: its tabs, the one selected, and whether the Mac is asked for its code at once. */
data class PairingOpening(val tabs: List<PairingTab>, val selected: PairingTab, val askNow: Boolean)

object PasswordCopy {
    /** The longest wait a refusal names: a day. */
    const val MAX_WAIT_SECONDS = 86_400

    /** [retryAfter] (or [default] without one) held to 1 s…a day, NaN as 1 s, rounded up: whatever answered chose the number. */
    fun clampedSeconds(retryAfter: Double?, default: Double): Int {
        val s = retryAfter ?: default
        val held = if (s.isNaN()) 1.0 else s.coerceIn(1.0, MAX_WAIT_SECONDS.toDouble())
        return ceil(held).toInt()
    }

    fun wait(input: Int): Wait = held(input).let { seconds -> when {
        seconds < 60 -> Wait(seconds, Wait.Unit.SECONDS)
        seconds < 3600 -> Wait((seconds + 59) / 60, Wait.Unit.MINUTES)
        else -> Wait((seconds + 3599) / 3600, Wait.Unit.HOURS)
    } }

    private fun held(seconds: Int): Int = seconds.coerceIn(1, MAX_WAIT_SECONDS)

    /** The refusal's kind; null when [reason] is none of a password's (the caller's own words apply). */
    fun refusal(reason: String?, triesLeft: Int?, retryAfter: Double?, oneTime: Boolean): PasswordRefusal? = when (reason) {
        PairResult.WRONG_PASSWORD -> if (oneTime && triesLeft == 0) PasswordRefusal.WrongOneTimeLast else PasswordRefusal.Wrong(triesLeft?.takeIf { it > 0 })
        PairResult.PAUSED -> clampedSeconds(retryAfter, 60.0).let { PasswordRefusal.Paused(wait(it), it) }
        PairResult.OFF -> PasswordRefusal.Off(oneTime)
        PairResult.CLOSED -> PasswordRefusal.OlderMac
        PairResult.BUSY -> clampedSeconds(retryAfter, 1.0).let { PasswordRefusal.Busy(wait(it), it) }
        else -> null
    }

    /** Until when Pair stays off after [refusal]; null when it may be pressed at once. */
    fun retryAtMs(refusal: PasswordRefusal, nowMs: Long): Long? = when (refusal) {
        is PasswordRefusal.Paused -> nowMs + refusal.seconds * 1_000L
        is PasswordRefusal.Busy -> nowMs + refusal.seconds * 1_000L
        else -> null
    }

    /**
     * Whether a password may go now: never with no key to pin it to ([PasswordPin.CodeOnly]), and never
     * before [retryAtMs] (a pause or a busy's wait; never retried by itself).
     */
    fun mayTry(pin: PasswordPin, retryAtMs: Long?, nowMs: Long): Boolean =
        pin !is PasswordPin.CodeOnly && (retryAtMs == null || nowMs >= retryAtMs)

    /**
     * The key a password typed at a row may go to: a saved Mac's row (by its tag: a Mac that may no longer
     * know this device, or one that removed it) its saved key, unless the Mac is in [suspected] (it answered
     * with another key: the code alone); a guest's row the guest's key; an unsaved row under a saved Mac's
     * Bonjour name no key at all; any other unsaved row any key.
     */
    fun pinForRow(label: RowLabel, row: FoundRow, saved: SavedMacs, suspected: Set<String>): PasswordPin = when (label) {
        is RowLabel.Paired -> keyOf(label.mac, suspected)
        is RowLabel.NotPaired -> label.revoked?.let { keyOf(it, suspected) }
            ?: if (saved.macs.any { it.bonjourName == row.serviceName }) PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC) else PasswordPin.AnyKey
        is RowLabel.Guest -> guestKey(label.guest)
        // An open row is an unsaved Mac's (RowPolicy): any key, as on iOS. A plain door is never dialed.
        RowLabel.Open -> PasswordPin.AnyKey
        RowLabel.NeedsUpdate -> PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)
    }

    /**
     * The key a password typed at a row may go to, its address weighed as the sheet weighs one ([afterResolve]):
     * an unsaved row ([pinForRow] any key) at an address a saved Mac or the guest was reached at pins that key,
     * or takes the code alone (a suspected Mac's, one two Macs or the guest and a Mac share). [hostPort]: the
     * address the network gave the row.
     */
    fun pinForRowAt(label: RowLabel, row: FoundRow, hostPort: String, saved: SavedMacs, suspected: Set<String>, guest: GuestMac?): PasswordPin =
        afterResolve(pinForRow(label, row, saved, suspected), pinForAddress(hostPort, saved, suspected, guest))

    /**
     * The key a password typed with an address may go to. Hosts are compared as [splitHostPort] reads them,
     * any case, whatever the port (a home door's changes at each launch), against every address a saved Mac
     * carries: [SavedMac.reached] and kind 18's. One saved Mac there: its key (a suspected one's: the code
     * alone); two or more: the code alone, never one picked. Else the guest's [guest] address its key; else any key.
     */
    fun pinForAddress(hostPort: String, saved: SavedMacs, suspected: Set<String>, guest: GuestMac?): PasswordPin {
        // Text that names no host is no address to pin: never a password's proof to whatever answers.
        val host = hostOf(hostPort) ?: return PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)
        val macs = saved.macs.filter { m -> m.reached.any { hostOf(it) == host } || m.addresses.any { hostOf(it.host) == host } }
        val guestHere = guest != null && hostOf(guest.hostPort) == host
        if (macs.size > 1) return PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC)
        macs.firstOrNull()?.let { mac ->
            // A saved Mac and the guest at one host: the same Mac or a look-alike; nothing says which.
            if (guestHere && guest.macID != mac.macID) return PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC)
            return keyOf(mac, suspected)
        }
        if (guestHere) return guestKey(guest)
        return PasswordPin.AnyKey
    }

    /**
     * The pin for a typed address once its name is looked up (Task 15's review): a name's text matches no saved
     * address, so [textPin] any key is replaced by [resolvedPin], [pinForAddress] of the address it resolved to
     * (a known Mac's key, or the code alone at a suspected Mac's or one the guest shares). A pin the text gave
     * stands; an address that does not read keeps the text's.
     */
    fun afterResolve(textPin: PasswordPin, resolvedPin: PasswordPin): PasswordPin = when {
        textPin != PasswordPin.AnyKey -> textPin
        resolvedPin == PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE) -> textPin
        else -> resolvedPin
    }

    /** The one saved Mac [pinForAddress] reads at [hostPort] (any port), or null: none there, two or more, or no host. */
    fun macAt(hostPort: String, saved: SavedMacs): SavedMac? {
        val host = hostOf(hostPort) ?: return null
        return saved.macs.filter { m -> m.reached.any { hostOf(it) == host } || m.addresses.any { hostOf(it.host) == host } }.singleOrNull()
    }

    /**
     * A host as text names it, compared canonically: "host:port", "[v6]:port", a bare host, a bare or
     * bracketed IPv6; lower case, an IPv6 literal written as inet_ntop does ("fe80::0001" is "fe80::1"), its
     * zone kept. Literals only, never a lookup. Null when it reads as none.
     */
    private fun hostOf(text: String): String? {
        val t = text.trim()
        val host = when {
            splitHostPort(t) != null -> splitHostPort(t)!!.first
            t.startsWith("[") && t.endsWith("]") -> t.substring(1, t.length - 1)
            t.count { it == ':' } > 1 -> t
            ':' in t -> return null
            else -> t
        }
        if (host.isEmpty() || host.any { it.isWhitespace() || it == '[' || it == ']' }) return null
        if (':' !in host) return host.lowercase()
        val zone = host.substringAfter('%', "")
        val bytes = AddressParser.inetPton6(host.substringBefore('%')) ?: return null
        return AddressParser.inetNtop6(bytes) + if ('%' in host) "%" + zone.lowercase() else ""
    }

    private fun guestKey(g: GuestMac): PasswordPin =
        if (g.fingerprint.size == 32) PasswordPin.Key(g.fingerprint.copyOf()) else PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY)

    private fun keyOf(mac: SavedMac, suspected: Set<String>): PasswordPin {
        if (mac.macID in suspected) return PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY)
        return mac.fingerprintBytes.takeIf { it.size == 32 }?.let { PasswordPin.Key(it) } ?: PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY)
    }
}

/** The pairing card's tabs (spec Q4): a Mac that takes a password (TXT `w`) opens on Password and sends nothing yet. */
object PairingTabs {
    fun opening(takesPassword: Boolean, pin: PasswordPin): PairingOpening =
        if (takesPassword && pin !is PasswordPin.CodeOnly) PairingOpening(listOf(PairingTab.PASSWORD, PairingTab.CODE), PairingTab.PASSWORD, askNow = false)
        else if (pin == PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)) OLDER_MAC
        else PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = true)

    /** After an older Mac's `closed` to a password: the Code tab alone, and the Mac asked only from its button. */
    val OLDER_MAC = PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = false)
}
