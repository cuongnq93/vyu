package io.github.cuongnq93.vyu.protocol.input

/** A modifier key's state on the deck (design/android/components/ModifierKey.md). */
enum class ModState { OFF, LATCHED, LOCKED }

/**
 * ⇧ ⌃ ⌥ ⌘ on the deck and the key row: a tap latches one for the next key, typed character or click
 * (the trackpad's too), after which it lets go by itself ([spent]); a second tap within
 * [DOUBLE_TAP_MS] of the one that latched it locks it until the next tap; a tap on a locked one, or
 * on a latched one after the window, lets go. Immutable, so the stream screen keeps it in a state.
 */
data class ModifierLatch(
    val latched: Long = 0L,
    val locked: Long = 0L,
    /** When each latched modifier was tapped, for the double tap. */
    private val tappedAt: Map<Long, Long> = emptyMap(),
) {
    /** What the next key, character or click carries. */
    val active: Long get() = latched or locked

    fun state(flag: Long): ModState = when {
        locked and flag != 0L -> ModState.LOCKED
        latched and flag != 0L -> ModState.LATCHED
        else -> ModState.OFF
    }

    /** [flag]'s key tapped at [nowMs] (any monotonic clock). */
    fun tapped(flag: Long, nowMs: Long): ModifierLatch = when (state(flag)) {
        ModState.OFF -> copy(latched = latched or flag, tappedAt = tappedAt + (flag to nowMs))
        ModState.LATCHED -> {
            val quick = tappedAt[flag]?.let { nowMs - it <= DOUBLE_TAP_MS } == true
            copy(
                latched = latched and flag.inv(),
                locked = if (quick) locked or flag else locked,
                tappedAt = tappedAt - flag,
            )
        }
        ModState.LOCKED -> copy(locked = locked and flag.inv())
    }

    /** A key, a character or a click used the modifiers: the latched ones let go, the locked stay. */
    fun spent(): ModifierLatch = if (latched == 0L) this else copy(latched = 0L, tappedAt = emptyMap())

    /** Everything off: an arrangement without the keys that would show them. */
    fun cleared(): ModifierLatch = ModifierLatch()

    companion object {
        /** Android's double-tap timeout (ViewConfiguration.getDoubleTapTimeout). */
        const val DOUBLE_TAP_MS = 300L
    }
}

/**
 * The deck's modifier keys under fingers: one pressed and released with no other key in between is
 * a tap (ModifierLatch.tapped); one held while another key goes down joins that key as a chord and
 * is no tap when it comes up (design/android/components/ModifierKey.md: "Giữ một ngón, bấm phím khác
 * bằng ngón kia"). Keyed by the key's id, since both shift keys carry one flag.
 */
class HeldModifiers {
    private val down = LinkedHashMap<String, Long>()
    private val used = HashSet<String>()

    /** The flags of the modifier keys under a finger now. */
    val flags: Long get() = down.values.fold(0L) { acc, f -> acc or f }

    fun pressed(keyId: String, flag: Long) {
        down[keyId] = flag
        used.remove(keyId)
    }

    /** Another key went down: every held modifier joins it. Returns their flags. */
    fun otherKey(): Long {
        used.addAll(down.keys)
        return flags
    }

    /** [keyId] came up: true when that was a tap, no other key pressed while it was down. */
    fun released(keyId: String): Boolean {
        if (down.remove(keyId) == null) return false
        return !used.remove(keyId)
    }

    /** Every finger gone at once (a panel opened, the deck went): no tap for any of them. */
    fun clear() {
        down.clear()
        used.clear()
    }
}
