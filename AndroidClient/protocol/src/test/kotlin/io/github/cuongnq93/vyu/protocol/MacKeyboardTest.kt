package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.input.HidCharacters
import io.github.cuongnq93.vyu.protocol.input.KeyKind
import io.github.cuongnq93.vyu.protocol.input.MacKeyboard
import io.github.cuongnq93.vyu.protocol.input.ModifierKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** design/android/layout.md, "Bàn phím (US, ANSI)": five rows of exactly 14.5u. */
class MacKeyboardTest {
    private fun width(slots: List<io.github.cuongnq93.vyu.protocol.input.KeySlot>) = slots.sumOf { it.widthU.toDouble() }

    @Test fun fiveRowsOfFourteenAndAHalfUnits() {
        assertEquals(5, MacKeyboard.rows.size)
        for (row in MacKeyboard.rows) assertEquals(14.5, width(row), 1e-6)
    }

    @Test fun slotsPerRow() = assertEquals(listOf(14, 14, 13, 12, 10), MacKeyboard.rows.map { it.size })

    @Test fun theWideKeys() {
        fun w(id: String) = MacKeyboard.rows.flatten().first { s -> s.keys.any { it.id == id } }.widthU
        assertEquals(1.5f, w("delete"))
        assertEquals(1.5f, w("tab"))
        assertEquals(1.75f, w("capslock"))
        assertEquals(1.75f, w("return"))
        assertEquals(2.25f, w("lshift"))
        assertEquals(2.25f, w("rshift"))
        assertEquals(1.25f, w("lcommand"))
        assertEquals(1.25f, w("rcommand"))
        assertEquals(5f, w("space"))
    }

    @Test fun everyKeyButFnHasItsOwnUsage() {
        val keys = MacKeyboard.keys
        assertEquals(listOf("fn"), keys.filter { it.usage == null }.map { it.id })
        val usages = keys.mapNotNull { it.usage }
        assertEquals(usages.size, usages.toSet().size)
    }

    @Test fun lettersAndLegendsSendTheKeyThatTypesThem() {
        for (k in MacKeyboard.keys) when (k.kind) {
            KeyKind.LETTER -> assertEquals(k.id, HidCharacters.usage(k.label.lowercase()), k.usage)
            KeyKind.LEGEND -> assertEquals(k.id, HidCharacters.usage(k.label), k.usage)
            else -> Unit
        }
    }

    @Test fun lettersShowUpperCase() {
        assertEquals("Q", MacKeyboard.key("q").label)
        assertEquals("!", MacKeyboard.key("1").upper)
        assertEquals("1", MacKeyboard.key("1").label)
        assertEquals("{", MacKeyboard.key("lbracket").upper)
    }

    @Test fun modifiersCarryTheirFlag() {
        for (k in MacKeyboard.keys.filter { it.kind == KeyKind.MODIFIER }) {
            assertEquals(k.id, ModifierKeys.flag(k.usage!!), k.modifier)
        }
        assertEquals(7, MacKeyboard.keys.count { it.kind == KeyKind.MODIFIER })
    }

    @Test fun onlyDeleteArrowsSpaceAndReturnRepeat() =
        assertEquals(setOf("delete", "return", "space", "left", "up", "down", "right"), MacKeyboard.keys.filter { it.repeats }.map { it.id }.toSet())

    @Test fun theRightSideFlipsItsCorners() =
        assertEquals(setOf("delete", "return", "rshift", "rcommand", "roption"), MacKeyboard.keys.filter { it.right }.map { it.id }.toSet())

    @Test fun upAndDownShareASlot() {
        val slot = MacKeyboard.rows[4][8]
        assertEquals(listOf("up", "down"), slot.keys.map { it.id })
        assertEquals(1f, slot.widthU)
    }

    @Test fun theSplitBoardForABook() {
        val split = MacKeyboard.splitRows
        assertEquals(listOf(7.0, 6.5, 6.75, 7.25, 6.75), split.map { width(it.first) })
        assertEquals(listOf(7.5, 8.0, 7.75, 7.25, 7.75), split.map { width(it.second) })
        assertEquals(listOf("6", "t", "g", "b"), split.take(4).map { it.first.last().keys.single().id })
        assertEquals("space", split[4].first.last().keys.single().id)
        assertEquals("space", split[4].second.first().keys.single().id)
    }

    @Test fun fnIsNeverSent() {
        val fn = MacKeyboard.key("fn")
        assertNull(fn.usage)
        assertEquals(KeyKind.FN, fn.kind)
    }

    @Test fun everyKeyHasASpokenName() = assertTrue(MacKeyboard.keys.all { it.spoken.isNotBlank() })
}
