package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.pairing.SafeText

/**
 * What the device says and does when a session ends (iOSClient/GoodbyePolicy.swift): with the
 * Mac's goodbye (kind 22) or without one. This decides which words; the app's string resources hold
 * them. "update" and any reason this build does not know are notices: the Mac's own words, and a
 * reconnect only when it asks for one, so a Mac that refuses this device is not dialled again and
 * again.
 */
object GoodbyePolicy {
    enum class Words { DISCONNECTED, QUIT, REMOVED, REMOTE_OFF, INTERNET_OFF, BUSY, PAIRING_REQUIRED, UPDATE, CLOSED, GUEST_ENDED }

    data class Outcome(
        val words: Words,
        /** The Mac's own words, one safe line: shown instead of [words]. */
        val message: String? = null,
        val reconnect: Boolean,
        /** The reconnect may dial the saved Mac from afar (plan 4). */
        val remoteAllowed: Boolean,
        /** Shown by the Mac's words: "update" and any reason this build does not know. */
        val isNotice: Boolean = false,
        /** "removed" from a saved Mac: its record is marked revoked. */
        val revoke: Boolean = false,
        /** "update": the version the Mac needs, for words without its message. */
        val minimumVersion: String? = null,
        /** The first reconnect dial waits this long: after "quit" the Mac's row outlives its goodbye by about a second. */
        val firstDialDelayMs: Long = 0,
    )

    const val MESSAGE_LIMIT = 300
    const val QUIT_WAIT_MS = 3_000L

    fun outcome(goodbye: Goodbye?, saved: Boolean, guest: Boolean = false): Outcome {
        if (guest && goodbye != null && (goodbye.reason == Goodbye.GUEST_ENDED || goodbye.reason == Goodbye.REMOVED)) {
            // The Mac's user ended it, or the Mac forgot its guest: over, with nothing saved to revoke.
            return Outcome(Words.GUEST_ENDED, message(goodbye), reconnect = false, remoteAllowed = false, isNotice = goodbye.message != null)
        }
        if (goodbye == null) return Outcome(Words.DISCONNECTED, reconnect = true, remoteAllowed = saved && !guest)
        return when (goodbye.reason) {
            Goodbye.QUIT -> Outcome(Words.QUIT, reconnect = true, remoteAllowed = saved && !guest, firstDialDelayMs = QUIT_WAIT_MS)
            Goodbye.REMOVED -> Outcome(Words.REMOVED, reconnect = false, remoteAllowed = false, revoke = saved)
            Goodbye.REMOTE_OFF -> Outcome(Words.REMOTE_OFF, reconnect = true, remoteAllowed = false)
            Goodbye.INTERNET_OFF -> Outcome(Words.INTERNET_OFF, reconnect = true, remoteAllowed = false)
            Goodbye.BUSY -> Outcome(Words.BUSY, reconnect = true, remoteAllowed = saved && !guest)
            Goodbye.PAIRING_REQUIRED -> Outcome(Words.PAIRING_REQUIRED, reconnect = false, remoteAllowed = false)
            Goodbye.GUEST_ENDED -> Outcome(Words.GUEST_ENDED, message(goodbye), reconnect = false, remoteAllowed = false, isNotice = true)
            Goodbye.UPDATE -> Outcome(
                Words.UPDATE, message(goodbye), reconnect = goodbye.reconnect == true, remoteAllowed = saved && !guest,
                isNotice = true, minimumVersion = goodbye.minimumVersion?.takeIf { VERSION.matches(it) },
            )
            else -> Outcome(Words.CLOSED, message(goodbye), reconnect = goodbye.reconnect == true, remoteAllowed = saved && !guest, isNotice = true)
        }
    }

    /** The Mac's message as the status line shows it: one line, at most [MESSAGE_LIMIT] characters; null when nothing printable is left. */
    fun message(goodbye: Goodbye): String? = SafeText.label(goodbye.message ?: "", MESSAGE_LIMIT).ifEmpty { null }

    private val VERSION = Regex("[0-9]+(\\.[0-9]+){0,3}")
}
