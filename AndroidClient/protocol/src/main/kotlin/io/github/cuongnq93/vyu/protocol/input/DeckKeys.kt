package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers

/** Where the deck's keys go (design/android/components/Keyboard.md). */
sealed interface DeckTarget {
    /** The Mac: each key as its HID usage, pressed with the modifiers in force (KeyChord). */
    fun interface Mac : DeckTarget {
        fun send(events: List<InputEvent>)
    }

    /** One of the app's own fields (the connect screen's address, the Apps drawer's search): characters and three actions. */
    interface Field : DeckTarget {
        fun type(c: Char)
        fun delete()
        fun submit()
        fun escape()
    }
}

/** What the deck makes the person feel; the app maps it to VyuHaptics. */
enum class DeckFeedback { KEY, LATCH, UNLATCH }

/** Runs [action] once after [delayMs]; the function it returns cancels it. */
fun interface Scheduler {
    fun after(delayMs: Long, action: () -> Unit): () -> Unit
}

/**
 * The deck's Mac keyboard and the Vyu bar's esc and F-keys, as the person presses them: a key goes
 * to the Mac as one whole press the moment it goes down (the Mac never repeats a key a device sends,
 * so a held delete, arrow, space or return repeats here, KeyRepeat), carrying the latched and locked
 * modifiers (ModifierLatch) and the ones held under another finger (HeldModifiers); a tap on a
 * modifier latches it, a double tap locks it. Caps lock goes to the Mac and lights its LED by this
 * device's guess. fn is never sent: held, the Vyu bar shows F1–F12 ([onFn]); tapped, the system
 * keyboard comes up ([onFnTap]). Into one of the app's own fields the keys become characters of the
 * US layout. [now] is any monotonic clock in ms; every call on one thread (the app's main thread).
 */
class DeckKeys(private val scheduler: Scheduler, private val now: () -> Long, private val feedback: (DeckFeedback) -> Unit) {
    var target: DeckTarget? = null

    var latch: ModifierLatch = ModifierLatch()
        private set

    /** The latch changed here (a tap, a key that spent it); the stream screen keeps its copy. */
    var onLatch: (ModifierLatch) -> Unit = {}

    var capsOn = false
        private set
    var onCaps: (Boolean) -> Unit = {}
    var onFn: (Boolean) -> Unit = {}
    var onFnTap: () -> Unit = {}

    private val held = HeldModifiers()
    // Keyed by key id: in a split book the space bar is two places of one key, and two fingers on both
    // halves at once share one repeat (the first lift stops it): an accepted edge case.
    private val repeats = HashMap<String, () -> Unit>()
    private var fnDownAt: Long? = null
    private var fnUsed = false

    /** What a click carries now: the latched, the locked and the held. */
    val modifiers: Long get() = latch.active or held.flags

    /**
     * What a click or a drag carries, taken at that moment: the latched, the locked and the held modifiers,
     * and every held one is marked as used, so letting it go afterwards is no tap (it was a chord with
     * the click, ModifierKey.md). The latch itself is spent by the caller, as a key spends it.
     */
    fun chordModifiers(): Long = latch.active or held.otherKey()

    /** The stream screen's latch changed elsewhere (the key row, a click that spent it, an arrangement that cleared it). */
    fun setLatch(l: ModifierLatch) {
        latch = l
    }

    fun down(key: MacKey) {
        feedback(DeckFeedback.KEY)
        when (key.kind) {
            KeyKind.MODIFIER -> held.pressed(key.id, key.modifier)
            KeyKind.FN -> {
                fnDownAt = now()
                fnUsed = false
                onFn(true)
            }
            KeyKind.CAPS_LOCK -> {
                (target as? DeckTarget.Mac)?.send(KeyChord.press(key.usage ?: return, 0L))
                capsOn = !capsOn
                onCaps(capsOn)
            }
            else -> {
                val usage = key.usage ?: return
                val mods = latch.active or held.otherKey()
                val at = target
                press(usage, mods)
                spend()
                // A press that moved the target (the drawer's return closed it) is not held down on the new one.
                if (key.repeats && target === at) repeat(key.id, usage, mods, 1, at)
            }
        }
    }

    fun up(key: MacKey) {
        when (key.kind) {
            KeyKind.MODIFIER -> if (held.released(key.id)) tap(key.modifier)
            KeyKind.FN -> {
                val at = fnDownAt ?: return
                fnDownAt = null
                onFn(false)
                if (!fnUsed && now() - at < FN_TAP_MS) onFnTap()
            }
            else -> repeats.remove(key.id)?.invoke()
        }
    }

    /** F[n] from the Vyu bar while fn is held: to the Mac with the modifiers in force. */
    fun functionKey(n: Int) {
        fnUsed = true
        val mods = latch.active or held.otherKey()
        (target as? DeckTarget.Mac)?.send(KeyChord.press(FunctionKeys.usage(n), withCaps(mods)))
        spend()
    }

    /** The Vyu bar's esc. */
    fun escape() {
        when (val t = target) {
            is DeckTarget.Mac -> {
                t.send(KeyChord.press(HidCharacters.ESCAPE, withCaps(latch.active or held.otherKey())))
                spend()
            }
            is DeckTarget.Field -> t.escape()
            null -> Unit
        }
    }

    /** Every finger gone at once (a panel opened, the deck went): repeats stop, nothing held, fn up. */
    fun releaseAll() {
        repeats.values.forEach { it() }
        repeats.clear()
        held.clear()
        if (fnDownAt != null) {
            fnDownAt = null
            onFn(false)
        }
    }

    private fun tap(flag: Long) {
        latch = latch.tapped(flag, now())
        feedback(if (latch.state(flag) == ModState.OFF) DeckFeedback.UNLATCH else DeckFeedback.LATCH)
        onLatch(latch)
    }

    /** The host reads the alpha-shift bit as caps lock; a synthetic 0x39 press does not toggle macOS's, so every key says it. */
    private fun withCaps(mods: Long): Long = if (capsOn) mods or KeyModifiers.CAPS_LOCK else mods

    private fun spend() {
        if (latch.latched == 0L) return
        latch = latch.spent()
        feedback(DeckFeedback.UNLATCH)
        onLatch(latch)
    }

    private fun press(usage: Int, mods: Long) {
        when (val t = target) {
            is DeckTarget.Mac -> t.send(KeyChord.press(usage, withCaps(mods)))
            is DeckTarget.Field -> when (usage) {
                HidCharacters.BACKSPACE -> t.delete()
                HidCharacters.RETURN -> t.submit()
                else -> {
                    if (mods and ModifierKeys.SHORTCUT_MAKERS != 0L) return
                    val letter = usage in 0x04..0x1D
                    val shift = (mods and KeyModifiers.SHIFT != 0L) xor (capsOn && letter)
                    HidCharacters.character(usage, shift)?.let(t::type)
                }
            }
            null -> Unit
        }
    }

    /** The press after [count] presses of a held key, at KeyRepeat's time, and the one after it. */
    private fun repeat(id: String, usage: Int, mods: Long, count: Int, at: DeckTarget?) {
        val wait = if (count == 1) KeyRepeat.nextAt(1) else KeyRepeat.nextAt(count) - KeyRepeat.nextAt(count - 1)
        repeats[id] = scheduler.after(wait) {
            // The target changed since the key went down: the key is let go, never repeated into another target.
            if (target !== at) {
                repeats.remove(id)
            } else {
                press(usage, mods)
                repeat(id, usage, mods, count + 1, at)
            }
        }
    }

    companion object {
        /** fn let go sooner than this, with no F-key pressed, is a tap. */
        const val FN_TAP_MS = 400L
    }
}
