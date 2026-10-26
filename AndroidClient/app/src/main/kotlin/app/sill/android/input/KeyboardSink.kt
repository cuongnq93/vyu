package app.sill.android.input

import android.content.Context
import android.graphics.Rect
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import app.sill.protocol.input.ForwardedKeys
import app.sill.protocol.input.HidUsage
import app.sill.protocol.input.LatchedKeys
import app.sill.protocol.input.ModifierKeys
import app.sill.protocol.input.TextComposer
import app.sill.protocol.input.UnmappedKeys
import app.sill.protocol.model.InputEvent

/**
 * The keyboard's way to the Mac (spec §10): an invisible view that holds focus. The soft keyboard
 * talks to it through an InputConnection, whose edits TextComposer turns into typed text and
 * backspaces; a hardware keyboard's keys arrive as key events, which ForwardedKeys sends as keys
 * (shortcuts, arrows, escape…) or types as text, and a key with no HID usage (the numeric keypad's
 * digits and operators, +, *…) UnmappedKeys types as its character. [send] runs on the main thread.
 */
class KeyboardSink(context: Context, private val send: (List<InputEvent>) -> Unit) : View(context) {
    private val composer = TextComposer()
    private val forwarded = ForwardedKeys()
    private val unmapped = UnmappedKeys()

    /**
     * The key row's latched modifiers (the stream screen's), read whenever text is typed: LatchedKeys
     * turns a character typed under ⌃, ⌥ or ⌘ into its shortcut, and return or tab under shift into
     * ⇧Return or ⇧Tab. A latch that typed text used is spent through [onLatchSpent].
     */
    var latched: () -> Long = { 0L }

    /**
     * Which InputConnection is current. Every [onCreateInputConnection] makes a new one; after a
     * [restartInput] the old one may still get the input method's late commit or finish of a region it
     * should have dropped, and those must send nothing.
     */
    private var generation = 0

    /** The latch was used: the stream screen lets go of it. */
    var onLatchSpent: () -> Unit = {}

    private val imm = context.getSystemService(InputMethodManager::class.java)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // No suggestions and no full-screen editor: the text goes to the Mac as it is typed.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        val mine = ++generation
        return object : BaseInputConnection(this, false) {
            private val stale get() = mine != generation

            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                if (stale || !forwarding()) return true
                val typed = text.toString()
                // A latch applies only when nothing is composing on the Mac: a region already typed there
                // is committed as it stands, and the latch waits for the next key.
                val wasComposing = composer.isComposing
                val keys = if (wasComposing) null else LatchedKeys.typed(typed, latched())
                if (keys != null) {
                    send(keys)
                    onLatchSpent()
                } else {
                    send(composer.commit(typed))
                    if (typed.isNotEmpty() && !wasComposing) spendLatch()
                }
                return true
            }

            override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
                if (stale || !forwarding()) return true
                val typed = text.toString()
                // An input method that composes every letter (Gboard's Telex) calls this before commitText.
                // Typing the letter first would replace the Mac's selection before ⌘C could copy it, so a
                // shortcut-making latch takes the letter here, and the input method forgets the region.
                if (!composer.isComposing && latched() and ModifierKeys.SHORTCUT_MAKERS != 0L) {
                    LatchedKeys.typed(typed, latched())?.let { keys ->
                        send(keys)
                        onLatchSpent()
                        imm?.restartInput(this@KeyboardSink)
                        return true
                    }
                }
                send(composer.setComposing(typed))
                return true
            }

            override fun finishComposingText(): Boolean {
                if (stale || !forwarding()) return true
                send(composer.finish())
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (stale || !forwarding()) return true
                val keys = if (beforeLength > 0) LatchedKeys.backspace(latched()) else null
                if (keys != null) {
                    // ⌘⌫ deletes on the Mac what it deletes; the region it was part of is over.
                    send(composer.finish() + keys)
                    onLatchSpent()
                } else {
                    send(composer.deleteBefore(beforeLength))
                    if (beforeLength > 0) spendLatch()
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean = !forwarding() || this@KeyboardSink.dispatchKeyEvent(event)
        }
    }

    /**
     * Whether a hardware key goes to the Mac: false while a panel (Settings, Apps) is open, as iOS's
     * panel blocks them. The stream screen says when; the drawer's search field types on its own.
     */
    var forwarding: () -> Boolean = { true }

    /** Every key still down on the Mac comes up (a panel opens over the stream). */
    fun releaseHeld() = send(forwarded.releaseAll())

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!forwarding()) return super.onKeyDown(keyCode, event) // nothing to the Mac; Back and the volume keys go on
        val usage = HidUsage.of(keyCode)
        if (usage == null) {
            val text = unmapped.began(keyCode, event.getUnicodeChar(event.metaState), HidUsage.modifiers(event.metaState))
                ?: return super.onKeyDown(keyCode, event)
            typeFromKey(text)
            return true
        }
        forwarded.began(usage, HidUsage.modifiers(event.metaState))?.let {
            send(listOf(it))
            return true
        }
        val text = when (keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> "\n"
            KeyEvent.KEYCODE_TAB -> "\t"
            KeyEvent.KEYCODE_DEL -> TextComposer.BACKSPACE
            else -> event.getUnicodeChar(event.metaState)
                .takeIf { it > 0 && it and KeyCharacterMap.COMBINING_ACCENT == 0 }
                ?.let { String(Character.toChars(it)) }
        } ?: return super.onKeyDown(keyCode, event)
        typeFromKey(text)
        return true
    }

    /**
     * Text a key event types (a hardware keyboard's letter, the soft keyboard's Enter or Delete sent as
     * a key event): the latch applies to it as to the soft keyboard's text, as on iOS, where both reach
     * insertText and deleteBackward. A key ForwardedKeys sends as a key carries its own modifiers and
     * leaves the latch alone.
     */
    private fun typeFromKey(text: String) {
        send(LatchedKeys.typed(text, latched()) ?: listOf(InputEvent.Text(text)))
        spendLatch()
    }

    private fun spendLatch() {
        if (latched() != 0L) onLatchSpent()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (!forwarding()) return super.onKeyUp(keyCode, event)
        // An unmapped key's up is taken only when its down was typed.
        val usage = HidUsage.of(keyCode) ?: return unmapped.ended(keyCode) || super.onKeyUp(keyCode, event)
        forwarded.ended(usage)?.let { send(listOf(it)) }
        return true
    }

    /**
     * Whether the focus comes back here when something else takes it. False while a text field of
     * Sill's own may hold it (the Apps drawer's search): the stream screen says when.
     */
    var takesFocusBack: () -> Boolean = { true }

    /**
     * Focus gone: every key still down on the Mac comes up, as Android sends this view no more key
     * events. The focus comes back here at once unless [takesFocusBack] says otherwise: a tap on the
     * picture must not leave a hardware keyboard typing nowhere, but the drawer's search field keeps it.
     */
    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus) {
            send(forwarded.releaseAll())
            post { if (isAttachedToWindow && !hasFocus() && takesFocusBack()) requestFocus() }
        }
    }

    override fun onDetachedFromWindow() {
        send(forwarded.releaseAll())
        super.onDetachedFromWindow()
    }

    fun showKeyboard() {
        requestFocus()
        imm?.showSoftInput(this, 0)
    }

    fun hideKeyboard() {
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }
}
