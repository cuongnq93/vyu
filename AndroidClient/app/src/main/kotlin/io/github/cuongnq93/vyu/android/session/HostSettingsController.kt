package io.github.cuongnq93.vyu.android.session

import android.content.res.Resources
import android.os.SystemClock
import android.util.Log
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.policy.HostSettingsLedger
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Mac's streaming settings on the live session (kinds 16 and 17; iOS StreamClient's "Host
 * settings"): [HostSettingsLedger] keeps the Mac's last word with this device's unanswered picks over
 * it, and this class adds what needs a clock or words: the tokens, the timeout of a pick the Mac never
 * answers, the two seconds after which a Mac that sent nothing runs a Vyu without settings, and the
 * notices. Main thread, on the client's [scope]; [publish] gets the panel's data after every change.
 */
class HostSettingsController(
    private val scope: CoroutineScope,
    private val res: Resources,
    /** What the notices call the Mac. */
    private val macName: () -> String,
    /** The session's worst round trip of the last second that measured one, in ms; 0 before any. */
    private val worstRoundTripMs: () -> Long,
    private val publish: (SettingsUi) -> Unit,
) {
    private val ledger = HostSettingsLedger()
    private var unsupported = false
    private var notice: String? = null
    private var expiry: Job? = null
    private var olderMac: Job? = null

    /** The panel's data as it stands. */
    val ui: SettingsUi
        get() = SettingsUi(ledger.host, ledger.displayed, ledger.pending.keys.toSet(), unsupported, notice)

    /** The session's first window list: a Mac that sends no state within 2 s runs a Vyu without settings (iOS's `olderMac`). */
    fun sessionStarted() {
        olderMac?.cancel()
        olderMac = scope.launch {
            delay(OLDER_MAC_MS)
            if (ledger.host == null && !unsupported) {
                unsupported = true
                Log.i(TAG, "settings: no state from ${macName()} in 2 s; its Vyu is too old to change them from here")
                changed()
            }
        }
    }

    /** A kind 16: a broadcast, or the answer to one of this device's picks. */
    fun receive(state: HostSettingsState) {
        val refused = ledger.receive(state)
        olderMac?.cancel()
        unsupported = false
        // An answer clears the last notice (a late one applies normally, rule 6); one that refused says so.
        if (state.answering != null) notice = null
        if (refused.isNotEmpty()) {
            notice = res.getString(R.string.settings_kept, macName())
            Log.i(TAG, "settings: ${macName()} kept ${refused.joinToString { it.name.lowercase() }}")
        }
        scheduleExpiry()
        changed()
    }

    /**
     * A control's action: its field set to an absolute value. Returns the kind 17 to send, or null when
     * it changes nothing shown or no state came yet. A token is spent only on a message that goes out.
     */
    fun pick(change: HostSettingsChange): HostSettingsChange? {
        val out = ledger.pick(change, tokens.get(), SystemClock.elapsedRealtime()) ?: return null
        tokens.incrementAndGet()
        notice = null
        Log.i(TAG, "settings: asking ${macName()} for ${WireJson.encode(out).decodeToString()}")
        scheduleExpiry()
        changed()
        return out
    }

    /** The session ended: nothing of it is kept (rule 7). */
    fun reset() {
        expiry?.cancel()
        expiry = null
        olderMac?.cancel()
        olderMac = null
        ledger.reset()
        unsupported = false
        notice = null
        changed()
    }

    /** 4 s, or four round trips on a slow link (iOS's `settingsTimeout`). */
    private fun timeoutMs(): Long = maxOf(TIMEOUT_FLOOR_MS, 4 * worstRoundTripMs())

    /** Arms the timeout check for the oldest pending pick, replacing any armed one. */
    private fun scheduleExpiry() {
        expiry?.cancel()
        expiry = null
        val oldest = ledger.pending.values.minOfOrNull { it.sentAtMs } ?: return
        val due = oldest + timeoutMs() + 50 - SystemClock.elapsedRealtime()
        expiry = scope.launch {
            delay(maxOf(50L, due))
            expire()
        }
    }

    /** Picks the Mac never answered go back to its value, with the notice. */
    private fun expire() {
        expiry = null
        val timeout = timeoutMs()
        if (ledger.expire(SystemClock.elapsedRealtime(), timeout)) {
            notice = res.getString(R.string.settings_no_answer, macName())
            Log.i(TAG, "settings: ${macName()} didn’t answer in $timeout ms")
            changed()
        }
        scheduleExpiry() // a later pick, or a timeout that grew with the round trip
    }

    private fun changed() = publish(ui)

    companion object {
        /** The next pick's token: strictly increasing for the life of the process, never reused, so an answer is never taken for one to an earlier session's pick. */
        private val tokens = AtomicInteger(1)

        const val TIMEOUT_FLOOR_MS = 4_000L
        const val OLDER_MAC_MS = 2_000L
    }
}
