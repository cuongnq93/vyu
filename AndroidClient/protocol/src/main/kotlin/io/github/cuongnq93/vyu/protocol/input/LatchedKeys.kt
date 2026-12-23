package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers
import java.util.Locale

/**
 * The USB HID usages the key row sends, and the small character table a latched ⌃, ⌥ or ⌘ needs
 * (iOSClient/PortraitStreamScreen.swift's HIDKey): those combinations never reach the soft keyboard
 * as text, so a typed character becomes the key that makes it on a US keyboard.
 */
object HidCharacters {
    const val ESCAPE = 0x29
    const val RETURN = 0x28
    const val TAB = 0x2B
    const val BACKSPACE = 0x2A
    const val RIGHT_ARROW = 0x4F
    const val LEFT_ARROW = 0x50
    const val DOWN_ARROW = 0x51
    const val UP_ARROW = 0x52

    /**
     * A one-character [text]'s key, or null for anything outside the table (an accented letter, an
     * emoji, an input method's output, a shifted symbol), which stays on the text path. Shortcuts are
     * named by the unshifted key (⌘⇧S is the S key with two modifiers), so the text is lowercased first.
     */
    fun usage(text: String): Int? {
        val lowered = text.lowercase(Locale.ROOT)
        if (lowered.length != 1) return null
        return when (val c = lowered[0]) {
            in 'a'..'z' -> 0x04 + (c - 'a')
            in '1'..'9' -> 0x1E + (c - '1')
            '0' -> 0x27
            ' ' -> 0x2C
            '\n', '\r' -> RETURN
            '\t' -> TAB
            '\u0008' -> BACKSPACE
            '-' -> 0x2D
            '=' -> 0x2E
            '[' -> 0x2F
            ']' -> 0x30
            '\\' -> 0x31
            ';' -> 0x33
            '\'' -> 0x34
            '`' -> 0x35
            ',' -> 0x36
            '.' -> 0x37
            '/' -> 0x38
            else -> null
        }
    }

    private val SHIFTED: Map<Char, Char> = mapOf(
        '1' to '!', '2' to '@', '3' to '#', '4' to '$', '5' to '%', '6' to '^', '7' to '&', '8' to '*', '9' to '(', '0' to ')',
        '-' to '_', '=' to '+', '[' to '{', ']' to '}', '\\' to '|', ';' to ':', '\'' to '"', '`' to '~', ',' to '<', '.' to '>', '/' to '?',
    )

    /**
     * The character [usage] types on a US keyboard, shifted or not; null for a key that types none
     * (return, tab, delete, the arrows, a modifier). The deck typing into one of the app's own fields.
     */
    fun character(usage: Int, shift: Boolean): Char? {
        val plain = when (usage) {
            in 0x04..0x1D -> 'a' + (usage - 0x04)
            in 0x1E..0x26 -> '1' + (usage - 0x1E)
            0x27 -> '0'
            0x2C -> return ' '
            0x2D -> '-'
            0x2E -> '='
            0x2F -> '['
            0x30 -> ']'
            0x31 -> '\\'
            0x33 -> ';'
            0x34 -> '\''
            0x35 -> '`'
            0x36 -> ','
            0x37 -> '.'
            0x38 -> '/'
            else -> return null
        }
        if (!shift) return plain
        return if (plain in 'a'..'z') plain.uppercaseChar() else SHIFTED[plain]
    }
}

/**
 * The key row's latched modifiers meeting what is typed (iOSClient/InputOverlay.swift, insertText and
 * deleteBackward). Shift alone changes which character a keyboard makes, so a shift latch types plain
 * text, but for return and tab, whose "\n" and "\t" carry no shift: those go out as ⇧Return and ⇧Tab
 * keys, as a hardware keyboard sends them. Control, option and command make shortcuts, never
 * characters, so while one is latched a character in [HidCharacters]' table goes out as its key,
 * pressed with every latched modifier (⌘S, ⌘⇧S). Either way the caller spends the latch afterwards:
 * it is a one-shot, like a sticky key.
 */
object LatchedKeys {
    /** [text] typed while [latched] is held for it: the keys it becomes, or null to type it as text. */
    fun typed(text: String, latched: Long): List<InputEvent>? {
        if (latched and ModifierKeys.SHORTCUT_MAKERS != 0L) {
            HidCharacters.usage(text)?.let { return KeyChord.press(it, latched) }
        }
        if (latched and KeyModifiers.SHIFT != 0L && (text == "\n" || text == "\t")) {
            HidCharacters.usage(text)?.takeIf { it in ForwardedKeys.SHIFTED_KEY_USAGES }?.let { return KeyChord.press(it, latched) }
        }
        return null
    }

    /** The backspace key while [latched] is held: ⌘⌫, ⌥⌫ or ⌃⌫ as a key; null (type a backspace) without ⌃, ⌥ or ⌘. */
    fun backspace(latched: Long): List<InputEvent>? =
        if (latched and ModifierKeys.SHORTCUT_MAKERS != 0L) KeyChord.press(HidCharacters.BACKSPACE, latched) else null

    /** A key of the key row (esc, tab, an arrow): down and up carrying whatever is latched, so ⌥← is opt, then ←. */
    fun press(usage: Int, latched: Long): List<InputEvent> = KeyChord.press(usage, latched)
}

/** F1–F12 (HID 0x3A–0x45), which the Vyu bar shows while fn is held (design/android/components/VyuBar.md). */
object FunctionKeys {
    fun usage(n: Int): Int {
        require(n in 1..12) { "F$n is not a function key" }
        return 0x3A + n - 1
    }
}
