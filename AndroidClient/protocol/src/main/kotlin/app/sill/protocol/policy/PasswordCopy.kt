package app.sill.protocol.policy

import app.sill.protocol.model.PairResult
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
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

    /** "Update Sill on ‹Mac› to use a password.": an older Mac's `closed` to the second generation. */
    data object OlderMac : PasswordRefusal

    /** "‹Mac› is checking another password. Try again in ‹wait›.": too soon after a wrong one; never retried by itself. */
    data class Busy(val wait: Wait, val seconds: Int) : PasswordRefusal
}

/** Which key a typed password's proof may go to (PasswordCopy.passwordPin, the security review of 2026-11-08). */
sealed interface PasswordPin {
    /** An unknown Mac's row or address: its key, as a probe sees it (password spec §11's accepted risk). */
    data object AnyKey : PasswordPin

    /** A Mac this device knows: this key alone. */
    class Key(val fingerprint: ByteArray) : PasswordPin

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

    /** An open door or a plain one: nothing to pair with a password (a tap connects, or asks to update). */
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

    fun wait(seconds: Int): Wait = when {
        seconds < 60 -> Wait(seconds, Wait.Unit.SECONDS)
        seconds < 3600 -> Wait((seconds + 59) / 60, Wait.Unit.MINUTES)
        else -> Wait((seconds + 3599) / 3600, Wait.Unit.HOURS)
    }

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
     * The key a password typed at a row may go to: a saved Mac's row (by its tag: a Mac that may no longer
     * know this device, or one that removed it) its saved key, unless the Mac is in [suspected] (it answered
     * with another key: the code alone); a guest's row the guest's key; an unsaved row under a saved Mac's
     * Bonjour name no key at all; any other unsaved row any key.
     */
    fun pinForRow(label: RowLabel, row: FoundRow, saved: SavedMacs, suspected: Set<String>): PasswordPin = when (label) {
        is RowLabel.Paired -> keyOf(label.mac, suspected)
        is RowLabel.NotPaired -> label.revoked?.let { keyOf(it, suspected) }
            ?: if (saved.macs.any { it.bonjourName == row.serviceName }) PasswordPin.CodeOnly(CodeOnlyReason.OTHER_MAC) else PasswordPin.AnyKey
        is RowLabel.Guest -> PasswordPin.Key(label.guest.fingerprint.copyOf())
        // Never a pairing card: an open door connects, a plain one is never dialed.
        RowLabel.Open, RowLabel.NeedsUpdate -> PasswordPin.CodeOnly(CodeOnlyReason.NOT_PAIRABLE)
    }

    /** The key a password typed with an address may go to: a saved Mac reached at that address, its key (not a suspected one's); else any key. */
    fun pinForAddress(hostPort: String, saved: SavedMacs, suspected: Set<String>): PasswordPin =
        saved.byAddress(hostPort)?.let { keyOf(it, suspected) } ?: PasswordPin.AnyKey

    private fun keyOf(mac: SavedMac, suspected: Set<String>): PasswordPin {
        if (mac.macID in suspected) return PasswordPin.CodeOnly(CodeOnlyReason.NEW_KEY)
        return mac.fingerprintBytes.takeIf { it.size == 32 }?.let { PasswordPin.Key(it) } ?: PasswordPin.CodeOnly(CodeOnlyReason.NO_KEY)
    }
}

/** The pairing card's tabs (spec Q4): a Mac that takes a password (TXT `w`) opens on Password and sends nothing yet. */
object PairingTabs {
    fun opening(takesPassword: Boolean, pin: PasswordPin): PairingOpening =
        if (takesPassword && pin !is PasswordPin.CodeOnly) PairingOpening(listOf(PairingTab.PASSWORD, PairingTab.CODE), PairingTab.PASSWORD, askNow = false)
        else PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = true)

    /** After an older Mac's `closed` to a password: the Code tab alone, and the Mac asked only from its button. */
    val OLDER_MAC = PairingOpening(listOf(PairingTab.CODE), PairingTab.CODE, askNow = false)
}
