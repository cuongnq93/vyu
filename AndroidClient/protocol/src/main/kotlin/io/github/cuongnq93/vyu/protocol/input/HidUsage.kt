package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.KeyModifiers

/**
 * Android key codes to USB HID usages, and its meta state to [KeyModifiers]. The numbers are
 * android.view.KeyEvent's, written out so this module needs no Android; the app's
 * HidUsageAndroidTest holds them to KeyEvent's own constants.
 */
object HidUsage {
    const val META_SHIFT_ON = 0x1
    const val META_ALT_ON = 0x2
    const val META_CTRL_ON = 0x1000
    const val META_META_ON = 0x10000

    private val byKeyCode: Map<Int, Int> = buildMap {
        for (i in 0..25) put(29 + i, 0x04 + i) // KEYCODE_A … KEYCODE_Z
        for (i in 1..9) put(7 + i, 0x1E + i - 1) // KEYCODE_1 … KEYCODE_9
        put(7, 0x27) // KEYCODE_0
        put(66, 0x28) // ENTER
        put(160, 0x28) // NUMPAD_ENTER
        put(111, 0x29) // ESCAPE
        put(67, 0x2A) // DEL (backspace)
        put(61, 0x2B) // TAB
        put(62, 0x2C) // SPACE
        put(69, 0x2D) // MINUS
        put(70, 0x2E) // EQUALS
        put(71, 0x2F) // LEFT_BRACKET
        put(72, 0x30) // RIGHT_BRACKET
        put(73, 0x31) // BACKSLASH
        put(74, 0x33) // SEMICOLON
        put(75, 0x34) // APOSTROPHE
        put(68, 0x35) // GRAVE
        put(55, 0x36) // COMMA
        put(56, 0x37) // PERIOD
        put(76, 0x38) // SLASH
        put(115, 0x39) // CAPS_LOCK
        for (i in 0..11) put(131 + i, 0x3A + i) // F1 … F12
        put(124, 0x49) // INSERT
        put(122, 0x4A) // MOVE_HOME
        put(92, 0x4B) // PAGE_UP
        put(112, 0x4C) // FORWARD_DEL
        put(123, 0x4D) // MOVE_END
        put(93, 0x4E) // PAGE_DOWN
        put(22, 0x4F) // DPAD_RIGHT
        put(21, 0x50) // DPAD_LEFT
        put(20, 0x51) // DPAD_DOWN
        put(19, 0x52) // DPAD_UP
        put(113, 0xE0) // CTRL_LEFT
        put(59, 0xE1) // SHIFT_LEFT
        put(57, 0xE2) // ALT_LEFT
        put(117, 0xE3) // META_LEFT
        put(114, 0xE4) // CTRL_RIGHT
        put(60, 0xE5) // SHIFT_RIGHT
        put(58, 0xE6) // ALT_RIGHT
        put(118, 0xE7) // META_RIGHT
    }

    fun of(keyCode: Int): Int? = byKeyCode[keyCode]

    /** Ctrl is ⌃, Alt is ⌥, the Meta (Windows or Search) key is ⌘. */
    fun modifiers(metaState: Int): Long {
        var m = 0L
        if (metaState and META_SHIFT_ON != 0) m = m or KeyModifiers.SHIFT
        if (metaState and META_CTRL_ON != 0) m = m or KeyModifiers.CONTROL
        if (metaState and META_ALT_ON != 0) m = m or KeyModifiers.OPTION
        if (metaState and META_META_ON != 0) m = m or KeyModifiers.COMMAND
        return m
    }
}
