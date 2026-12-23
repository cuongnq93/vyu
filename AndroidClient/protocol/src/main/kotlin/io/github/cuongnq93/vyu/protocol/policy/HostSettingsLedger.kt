package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.StreamSettings

/** One of the six settings a device can change on the Mac. */
enum class SettingsField { MAX_FPS, BITRATE, CAPTURE_SCALE, PRIORITIZE_SPEED, VIRTUAL_DISPLAY, DIRECT_WIRELESS }

/** The setting fields this change names, in [SettingsField]'s order. */
val HostSettingsChange.fields: List<SettingsField>
    get() = buildList {
        if (maxFPS != null) add(SettingsField.MAX_FPS)
        if (bitrate != null) add(SettingsField.BITRATE)
        if (captureScale != null) add(SettingsField.CAPTURE_SCALE)
        if (prioritizeSpeed != null) add(SettingsField.PRIORITIZE_SPEED)
        if (virtualDisplay != null) add(SettingsField.VIRTUAL_DISPLAY)
        if (directWireless != null) add(SettingsField.DIRECT_WIRELESS)
    }

/** All setting fields null; the token does not count (HostSettings.swift's `isEmpty`). */
val HostSettingsChange.isEmpty: Boolean get() = fields.isEmpty()

/** This change's value for [field] alone, without the token. */
fun HostSettingsChange.only(field: SettingsField): HostSettingsChange = when (field) {
    SettingsField.MAX_FPS -> HostSettingsChange(maxFPS = maxFPS)
    SettingsField.BITRATE -> HostSettingsChange(bitrate = bitrate)
    SettingsField.CAPTURE_SCALE -> HostSettingsChange(captureScale = captureScale)
    SettingsField.PRIORITIZE_SPEED -> HostSettingsChange(prioritizeSpeed = prioritizeSpeed)
    SettingsField.VIRTUAL_DISPLAY -> HostSettingsChange(virtualDisplay = virtualDisplay)
    SettingsField.DIRECT_WIRELESS -> HostSettingsChange(directWireless = directWireless)
}

/** This change with [other]'s fields added; the token stays this one's. */
fun HostSettingsChange.adding(other: HostSettingsChange): HostSettingsChange = HostSettingsChange(
    token = token,
    maxFPS = other.maxFPS ?: maxFPS,
    bitrate = other.bitrate ?: bitrate,
    captureScale = other.captureScale ?: captureScale,
    prioritizeSpeed = other.prioritizeSpeed ?: prioritizeSpeed,
    virtualDisplay = other.virtualDisplay ?: virtualDisplay,
    directWireless = other.directWireless ?: directWireless,
)

/**
 * [s] with this change laid over it: the device's merge (HostSettings.swift's `applied(to:)`). The Mac
 * never calls its own: it keeps only the fields it whitelists, so a new field goes into both ends.
 */
fun HostSettingsChange.appliedTo(s: StreamSettings): StreamSettings = s.copy(
    maxFPS = maxFPS ?: s.maxFPS,
    bitrate = bitrate ?: s.bitrate,
    captureScale = captureScale ?: s.captureScale,
    prioritizeSpeed = prioritizeSpeed ?: s.prioritizeSpeed,
    virtualDisplay = virtualDisplay ?: s.virtualDisplay,
    directWireless = directWireless ?: s.directWireless,
)

/**
 * What the Settings panel shows (iOSClient/HostSettingsLedger.swift, rule for rule): the Mac's last
 * word on this connection with this device's unanswered picks laid over it, field by field. Pure
 * logic, times in ms of any monotonic clock; not thread-safe (HostSettingsController's, on the main
 * thread).
 *
 * The rules, each of which iOS's model check exercised over thousands of random runs with two
 * devices, the Mac's menu, disconnects and slow hosts:
 * 1. No state on this connection (an older Mac, or not yet): [pick] sends nothing.
 * 2. A pick sends only the fields whose value differs from what is shown, so picking what is shown
 *    sends nothing, and tapping back to the Mac's value while another pick for that field is pending
 *    does send.
 * 3. Each sent field is held under the pick's token, replacing an older pick for that field.
 * 4. Broadcasts never clear a pick; an answer clears exactly the picks whose token it carries. So a
 *    double tap 60 → 120 → 60 never shows 120 once the second tap is in: the answer to the first
 *    finds the field held by the second.
 * 5. A cleared pick whose value differs from the answer's settings was refused: the control goes
 *    back to the Mac's value and the caller tells the user.
 * 6. A pick unanswered for the timeout goes back to the Mac's value; a late answer or broadcast still
 *    applies normally.
 * 7. Reset on every tear-down, and never persisted: a Mac's settings are only ever the ones it sent
 *    on this connection.
 * 8. Nothing is sent on its own: only [pick], called from a control's action, produces a change.
 * 9. A field this Mac did not report (null in its state: an older host) is never sent, so an older
 *    host is never asked for what it cannot show.
 */
class HostSettingsLedger {
    /** One field's unanswered pick; [change] names that field only. */
    data class Entry(val change: HostSettingsChange, val token: Int, val sentAtMs: Long)

    /** The last state on this connection, `answering` stripped; null until the Mac has sent one. */
    var host: HostSettingsState? = null
        private set

    private val picks = LinkedHashMap<SettingsField, Entry>()

    /** The latest unanswered pick per field. */
    val pending: Map<SettingsField, Entry> get() = picks

    /** `host.settings` with every pending pick applied; null while there is no state. */
    val displayed: StreamSettings?
        get() {
            val h = host ?: return null
            return picks.values.fold(h.settings) { s, e -> e.change.appliedTo(s) }
        }

    /** When the pick for [field] was sent, while it waits for its answer (the row's spinner). */
    fun pendingSince(field: SettingsField): Long? = picks[field]?.sentAtMs

    /**
     * A control changed [change]'s fields. Returns the message to send (carrying [token]), or null when
     * nothing should go out: no state yet, or every field already shows that value.
     */
    fun pick(change: HostSettingsChange, token: Int, nowMs: Long): HostSettingsChange? {
        val shown = displayed ?: return null
        var out = HostSettingsChange(token = token)
        for (field in change.fields) {
            // Rule 9: appliedTo would set the field anyway, and a null differs from any value.
            if (field == SettingsField.DIRECT_WIRELESS && shown.directWireless == null) continue
            val single = change.only(field)
            if (single.appliedTo(shown) == shown) continue
            picks[field] = Entry(single, token, nowMs)
            out = out.adding(single)
        }
        return if (out.isEmpty) null else out
    }

    /** A state arrived from the Mac. Returns the fields this answer refused (empty for a broadcast). */
    fun receive(state: HostSettingsState): Set<SettingsField> {
        val s = state.copy(answering = null)
        host = s
        val token = state.answering ?: return emptySet()
        val refused = LinkedHashSet<SettingsField>()
        val it = picks.entries.iterator()
        while (it.hasNext()) {
            val (field, entry) = it.next()
            if (entry.token != token) continue
            it.remove()
            if (entry.change.appliedTo(s.settings) != s.settings) refused.add(field)
        }
        return refused
    }

    /** Drops the picks older than [timeoutMs]; true if any was dropped. */
    fun expire(nowMs: Long, timeoutMs: Long): Boolean = picks.entries.removeAll { nowMs - it.value.sentAtMs > timeoutMs }

    /** The connection ended: nothing of it is kept. */
    fun reset() {
        host = null
        picks.clear()
    }
}
