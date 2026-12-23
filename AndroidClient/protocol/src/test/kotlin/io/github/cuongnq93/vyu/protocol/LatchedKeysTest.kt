package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.FunctionKeys
import io.github.cuongnq93.vyu.protocol.input.HidCharacters
import io.github.cuongnq93.vyu.protocol.input.LatchedKeys
import io.github.cuongnq93.vyu.protocol.model.InputEvent.Key
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.COMMAND
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.CONTROL
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.OPTION
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers.SHIFT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LatchedKeysTest {
    @Test fun theTableHasAUsKeyboardsCharacters() {
        val expected = mapOf(
            "a" to 0x04, "s" to 0x16, "z" to 0x1D, "1" to 0x1E, "9" to 0x26, "0" to 0x27,
            " " to 0x2C, "\n" to 0x28, "\r" to 0x28, "\t" to 0x2B, "\u0008" to 0x2A,
            "-" to 0x2D, "=" to 0x2E, "[" to 0x2F, "]" to 0x30, "\\" to 0x31, ";" to 0x33,
            "'" to 0x34, "`" to 0x35, "," to 0x36, "." to 0x37, "/" to 0x38,
        )
        for ((text, usage) in expected) assertEquals("'$text'", usage, HidCharacters.usage(text))
    }

    @Test fun aCapitalIsTheSameKey() = assertEquals(0x16, HidCharacters.usage("S"))

    @Test fun anythingElseStaysText() {
        for (text in listOf("é", "😀", "ab", "", "!", "?", "İ")) assertNull("'$text'", HidCharacters.usage(text))
    }

    @Test fun aLatchedCommandTurnsALetterIntoItsShortcut() = assertEquals(
        listOf(Key(0xE3, true, COMMAND), Key(0x16, true, COMMAND), Key(0x16, false, COMMAND), Key(0xE3, false, 0)),
        LatchedKeys.typed("s", COMMAND),
    )

    @Test fun everyLatchedModifierJoinsTheShortcut() {
        val both = COMMAND or SHIFT
        assertEquals(
            listOf(
                Key(0xE1, true, SHIFT), Key(0xE3, true, both),
                Key(0x16, true, both), Key(0x16, false, both),
                Key(0xE3, false, SHIFT), Key(0xE1, false, 0),
            ),
            LatchedKeys.typed("S", both),
        )
    }

    @Test fun controlAndOptionMakeShortcutsToo() {
        assertEquals(
            listOf(Key(0xE0, true, CONTROL), Key(0x06, true, CONTROL), Key(0x06, false, CONTROL), Key(0xE0, false, 0)),
            LatchedKeys.typed("c", CONTROL),
        )
        assertEquals(
            listOf(Key(0xE2, true, OPTION), Key(0x2C, true, OPTION), Key(0x2C, false, OPTION), Key(0xE2, false, 0)),
            LatchedKeys.typed(" ", OPTION),
        )
    }

    @Test fun aLatchedCommandMakesASpaceSpotlight() = assertEquals(
        listOf(Key(0xE3, true, COMMAND), Key(0x2C, true, COMMAND), Key(0x2C, false, COMMAND), Key(0xE3, false, 0)),
        LatchedKeys.typed(" ", COMMAND),
    )

    @Test fun textOutsideTheTableIsTypedWhateverIsLatched() {
        assertNull(LatchedKeys.typed("é", COMMAND))
        assertNull(LatchedKeys.typed("ab", CONTROL))
        assertNull(LatchedKeys.typed("!", OPTION))
    }

    @Test fun shiftAloneTypesText() {
        assertNull(LatchedKeys.typed("a", SHIFT))
        assertNull(LatchedKeys.typed("A", SHIFT))
        assertNull(LatchedKeys.typed(" ", SHIFT))
    }

    @Test fun shiftWithReturnOrTabIsAKey() {
        assertEquals(
            listOf(Key(0xE1, true, SHIFT), Key(0x28, true, SHIFT), Key(0x28, false, SHIFT), Key(0xE1, false, 0)),
            LatchedKeys.typed("\n", SHIFT),
        )
        assertEquals(
            listOf(Key(0xE1, true, SHIFT), Key(0x2B, true, SHIFT), Key(0x2B, false, SHIFT), Key(0xE1, false, 0)),
            LatchedKeys.typed("\t", SHIFT),
        )
    }

    @Test fun nothingLatchedTypesEverything() {
        assertNull(LatchedKeys.typed("s", 0))
        assertNull(LatchedKeys.typed("\n", 0))
        assertNull(LatchedKeys.backspace(0))
    }

    @Test fun backspaceIsAKeyOnlyWithAShortcutMaker() {
        assertEquals(
            listOf(Key(0xE3, true, COMMAND), Key(0x2A, true, COMMAND), Key(0x2A, false, COMMAND), Key(0xE3, false, 0)),
            LatchedKeys.backspace(COMMAND),
        )
        assertEquals(
            listOf(
                Key(0xE1, true, SHIFT), Key(0xE2, true, SHIFT or OPTION),
                Key(0x2A, true, SHIFT or OPTION), Key(0x2A, false, SHIFT or OPTION),
                Key(0xE2, false, SHIFT), Key(0xE1, false, 0),
            ),
            LatchedKeys.backspace(OPTION or SHIFT),
        )
        assertNull(LatchedKeys.backspace(SHIFT))
    }

    @Test fun theKeyRowsKeysCarryTheLatch() {
        assertEquals(
            listOf(Key(0xE2, true, OPTION), Key(0x50, true, OPTION), Key(0x50, false, OPTION), Key(0xE2, false, 0)),
            LatchedKeys.press(HidCharacters.LEFT_ARROW, OPTION),
        )
        assertEquals(listOf(Key(0x29, true, 0), Key(0x29, false, 0)), LatchedKeys.press(HidCharacters.ESCAPE, 0))
    }

    @Test fun charactersAKeyTypes() {
        assertEquals('a', HidCharacters.character(0x04, shift = false))
        assertEquals('A', HidCharacters.character(0x04, shift = true))
        assertEquals('1', HidCharacters.character(0x1E, shift = false))
        assertEquals('!', HidCharacters.character(0x1E, shift = true))
        assertEquals(')', HidCharacters.character(0x27, shift = true))
        assertEquals('~', HidCharacters.character(0x35, shift = true))
        assertEquals(' ', HidCharacters.character(0x2C, shift = true))
        assertEquals('?', HidCharacters.character(0x38, shift = true))
        assertNull(HidCharacters.character(HidCharacters.RETURN, shift = false))
        assertNull(HidCharacters.character(0xE1, shift = false))
    }

    @Test fun everyPlainCharacterGoesBackToItsKey() {
        for (usage in 0x04..0x38) {
            val c = HidCharacters.character(usage, shift = false) ?: continue
            assertEquals("$usage", usage, HidCharacters.usage(c.toString()))
        }
    }

    @Test fun functionKeys() {
        assertEquals(0x3A, FunctionKeys.usage(1))
        assertEquals(0x45, FunctionKeys.usage(12))
        assertThrows(IllegalArgumentException::class.java) { FunctionKeys.usage(13) }
    }
}
