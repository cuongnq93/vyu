package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.InputEvent

/**
 * The soft keyboard's edits, one function per InputConnection call, as the Mac receives them: the
 * region TextComposer types as it goes, the key row's latched modifiers (LatchedKeys), and the gate an
 * open panel puts on the stream. KeyboardSink makes the calls and does what each [Edit] says.
 *
 * While nothing goes to the Mac ([forwarding] false: Settings or the Apps drawer is open) every edit
 * ends the region where it stands and sends nothing. The input method ends its own region as the
 * panel takes the keyboard down, and its finish arrives after the gate closed: a region kept here
 * would turn the next letter typed after the panel into backspaces over text already on the Mac.
 */
class SoftKeyboardEdits {
    private val composer = TextComposer()

    /**
     * What one edit does: [events] for the Mac; [latchSpent], the stream screen lets go of the latch;
     * [restartInput], the input method must forget the region it is composing.
     */
    data class Edit(val events: List<InputEvent> = emptyList(), val latchSpent: Boolean = false, val restartInput: Boolean = false)

    /** Whether a region is typed on the Mac and not yet final. */
    val isComposing: Boolean get() = composer.isComposing

    /** commitText. A latch applies only when nothing is composing: a region already typed on the Mac is committed as it stands, and the latch waits for the next key. */
    fun commit(text: String, latched: Long, forwarding: Boolean): Edit {
        if (!forwarding) return ended()
        val wasComposing = composer.isComposing
        if (!wasComposing) LatchedKeys.typed(text, latched)?.let { return Edit(it, latchSpent = true) }
        return Edit(composer.commit(text), latchSpent = text.isNotEmpty() && !wasComposing && latched != 0L)
    }

    /**
     * setComposingText. An input method that composes every letter (Gboard's Telex) calls this before
     * commitText; typing the letter first would replace the Mac's selection before ⌘C could copy it, so
     * a shortcut-making latch takes the letter here, and the input method forgets the region.
     */
    fun setComposing(text: String, latched: Long, forwarding: Boolean): Edit {
        if (!forwarding) return ended()
        if (!composer.isComposing && latched and ModifierKeys.SHORTCUT_MAKERS != 0L) {
            LatchedKeys.typed(text, latched)?.let { return Edit(it, latchSpent = true, restartInput = true) }
        }
        return Edit(composer.setComposing(text))
    }

    /** finishComposingText: the region is final as it stands, already typed; gate or no gate, nothing is sent. */
    fun finish(): Edit = ended()

    /** deleteSurroundingText, [count] characters before the cursor. ⌘⌫ deletes on the Mac what it deletes; the region it was part of is over. */
    fun deleteBefore(count: Int, latched: Long, forwarding: Boolean): Edit {
        if (!forwarding) return ended()
        val keys = if (count > 0) LatchedKeys.backspace(latched) else null
        if (keys != null) return Edit(composer.finish() + keys, latchSpent = true)
        return Edit(composer.deleteBefore(count), latchSpent = count > 0 && latched != 0L)
    }

    /** A new InputConnection: the input method starts it with no region, so none is kept from the last. */
    fun newConnection() {
        composer.finish()
    }

    private fun ended(): Edit {
        composer.finish()
        return Edit()
    }
}
