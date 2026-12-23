package io.github.cuongnq93.vyu.protocol.input

import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers

/**
 * The keys this device sends (iOSClient/KeyChords.swift): a shortcut with its modifiers' own keys
 * pressed around it, and every key's up after its down, so the Mac is never left holding a modifier
 * (the stuck command after Spotlight, 2026-09-27).
 */
object ModifierKeys {
    /** ⌃, ⌥ and ⌘ make shortcuts; shift only changes the character, which the text path handles. */
    const val SHORTCUT_MAKERS = KeyModifiers.CONTROL or KeyModifiers.OPTION or KeyModifiers.COMMAND

    /** Each of [modifiers]' own keys, the HID usage and its bit, in control, shift, option, command order. */
    fun keys(modifiers: Long): List<Pair<Int, Long>> = buildList {
        if (modifiers and KeyModifiers.CONTROL != 0L) add(0xE0 to KeyModifiers.CONTROL)
        if (modifiers and KeyModifiers.SHIFT != 0L) add(0xE1 to KeyModifiers.SHIFT)
        if (modifiers and KeyModifiers.OPTION != 0L) add(0xE2 to KeyModifiers.OPTION)
        if (modifiers and KeyModifiers.COMMAND != 0L) add(0xE3 to KeyModifiers.COMMAND)
    }

    /** The modifier a key is (left and right, 0xE0 to 0xE7), or null for any other key. */
    fun flag(usage: Int): Long? = when (usage) {
        0xE0, 0xE4 -> KeyModifiers.CONTROL
        0xE1, 0xE5 -> KeyModifiers.SHIFT
        0xE2, 0xE6 -> KeyModifiers.OPTION
        0xE3, 0xE7 -> KeyModifiers.COMMAND
        else -> null
    }
}

object KeyChord {
    /** One key with [modifiers] as a keyboard sends it: each modifier's key down, the key down and up, each modifier's key up. */
    fun press(usage: Int, modifiers: Long): List<InputEvent> =
        modifiersDown(modifiers) + listOf(InputEvent.Key(usage, true, modifiers), InputEvent.Key(usage, false, modifiers)) + modifiersUp(modifiers)

    /** Each of [modifiers]' keys going down, each carrying the flags in force once it is down. */
    fun modifiersDown(modifiers: Long): List<InputEvent> {
        var held = 0L
        return ModifierKeys.keys(modifiers).map { (usage, flag) ->
            held = held or flag
            InputEvent.Key(usage, true, held)
        }
    }

    /** The same keys going up in reverse, each carrying the flags still in force after it. */
    fun modifiersUp(modifiers: Long): List<InputEvent> {
        var held = modifiers and KeyModifiers.CAPS_LOCK.inv()
        return ModifierKeys.keys(modifiers).reversed().map { (usage, flag) ->
            held = held and flag.inv()
            InputEvent.Key(usage, false, held)
        }
    }
}

/**
 * A hardware keyboard's keys on their way to the Mac (iOSClient's ForwardedKeys, without the Esc key
 * command iPadOS needed). A key goes to the Mac as a key, or is typed as text, when it goes down,
 * and its up follows the same way whatever the modifiers say by then. A key's down carries the
 * modifiers Android gives it; a modifier's own key and every up carry only the modifier keys down on
 * the Mac.
 */
class ForwardedKeys {
    private val down = ArrayList<Int>()

    /** A key pressed with [modifiers]: its down, when it goes to the Mac as a key; null when it is typed as text. */
    fun began(usage: Int, modifiers: Long): InputEvent.Key? {
        if (!goesAsKey(usage, modifiers)) return null
        if (usage !in down) down.add(usage)
        val isModifier = ModifierKeys.flag(usage) != null
        return InputEvent.Key(usage, true, if (isModifier) held() else modifiers)
    }

    /** A key released: its up, when its down went to the Mac; null when it was typed. */
    fun ended(usage: Int): InputEvent.Key? {
        if (!down.remove(usage)) return null
        return InputEvent.Key(usage, false, held())
    }

    /** Every key still down on the Mac going up, the last pressed first: the view lost the keyboard. */
    fun releaseAll(): List<InputEvent.Key> {
        val ups = ArrayList<InputEvent.Key>()
        while (down.isNotEmpty()) ended(down.last())?.let(ups::add)
        return ups
    }

    private fun held(): Long = down.fold(0L) { m, usage -> m or (ModifierKeys.flag(usage) ?: 0L) }

    companion object {
        /** Keys the text path never types: arrows, escape, forward delete, home, end, page up and down, F1–F12, and ⌃, ⌥, ⌘ themselves. */
        val KEY_USAGES: Set<Int> = setOf(
            0x4F, 0x50, 0x51, 0x52,
            0x29, 0x4C, 0x4A, 0x4D, 0x4B, 0x4E,
            0x3A, 0x3B, 0x3C, 0x3D, 0x3E, 0x3F, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45,
            0xE0, 0xE2, 0xE3, 0xE4, 0xE6, 0xE7,
        )

        /** Return and tab: keys too while shift is held (⇧Return in a chat is a new line, ⇧Tab goes back). */
        val SHIFTED_KEY_USAGES: Set<Int> = setOf(0x28, 0x2B)

        fun goesAsKey(usage: Int, modifiers: Long): Boolean =
            usage in KEY_USAGES || modifiers and ModifierKeys.SHORTCUT_MAKERS != 0L ||
                (usage in SHIFTED_KEY_USAGES && modifiers and KeyModifiers.SHIFT != 0L)
    }
}

/**
 * A hardware key HidUsage has no usage for (the numeric keypad's digits and operators, +, *, #, @…):
 * typed as the character it makes, when it makes one and no ⌃, ⌥ or ⌘ is held (a shortcut sent as a
 * bare character would type it). Only a key whose down was typed has its up taken; any other is left
 * to the system, which may send a fallback key (the keypad's End with Num Lock off).
 */
class UnmappedKeys {
    private val typed = HashSet<Int>()

    /** [keyCode] pressed, making [unicodeChar] (KeyEvent.getUnicodeChar: 0 for none, negative for a dead key): the text it types, or null. */
    fun began(keyCode: Int, unicodeChar: Int, modifiers: Long): String? {
        if (unicodeChar <= 0 || !Character.isValidCodePoint(unicodeChar) || modifiers and ModifierKeys.SHORTCUT_MAKERS != 0L) {
            typed.remove(keyCode)
            return null
        }
        typed.add(keyCode)
        return String(Character.toChars(unicodeChar))
    }

    /** [keyCode] released: whether its down was typed, so its up is taken too. */
    fun ended(keyCode: Int): Boolean = typed.remove(keyCode)
}
