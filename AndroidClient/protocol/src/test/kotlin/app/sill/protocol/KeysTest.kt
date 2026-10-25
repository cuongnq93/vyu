package app.sill.protocol

import app.sill.protocol.input.ForwardedKeys
import app.sill.protocol.input.HidUsage
import app.sill.protocol.input.KeyChord
import app.sill.protocol.model.InputEvent.Key
import app.sill.protocol.model.KeyModifiers.COMMAND
import app.sill.protocol.model.KeyModifiers.CONTROL
import app.sill.protocol.model.KeyModifiers.OPTION
import app.sill.protocol.model.KeyModifiers.SHIFT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeysTest {
    @Test fun aShortcutPressesItsModifiersAroundIt() = assertEquals(
        listOf(Key(0xE3, true, COMMAND), Key(0x2C, true, COMMAND), Key(0x2C, false, COMMAND), Key(0xE3, false, 0)),
        KeyChord.press(0x2C, COMMAND),
    )

    @Test fun modifiersGoDownInOrderAndUpInReverse() {
        val both = CONTROL or SHIFT
        assertEquals(listOf(Key(0xE0, true, CONTROL), Key(0xE1, true, both)), KeyChord.modifiersDown(both))
        assertEquals(listOf(Key(0xE1, false, CONTROL), Key(0xE0, false, 0)), KeyChord.modifiersUp(both))
    }

    @Test fun plainLettersAreTextAndShortcutsAreKeys() {
        val f = ForwardedKeys()
        assertNull(f.began(0x04, 0))
        assertNull(f.began(0x04, SHIFT))
        assertEquals(Key(0x04, true, COMMAND), f.began(0x04, COMMAND))
        assertEquals(Key(0x29, true, 0), f.began(0x29, 0))
        assertEquals(Key(0x28, true, SHIFT), f.began(0x28, SHIFT))
        assertNull(ForwardedKeys().began(0x28, 0))
    }

    @Test fun aModifierKeyCarriesWhatIsHeldAndUpsCarryWhatStays() {
        val f = ForwardedKeys()
        assertEquals(Key(0xE3, true, COMMAND), f.began(0xE3, COMMAND))
        assertEquals(Key(0x06, true, COMMAND), f.began(0x06, COMMAND))
        assertEquals(Key(0xE3, false, 0), f.ended(0xE3))
        assertEquals(Key(0x06, false, 0), f.ended(0x06))
        assertNull(f.ended(0x06))
    }

    @Test fun releaseAllLetsGoTheLastPressedFirst() {
        val f = ForwardedKeys()
        f.began(0xE0, CONTROL)
        f.began(0x50, CONTROL)
        assertEquals(listOf(Key(0x50, false, CONTROL), Key(0xE0, false, 0)), f.releaseAll())
        assertTrue(f.releaseAll().isEmpty())
    }

    @Test fun androidKeyCodesMapToHidUsages() {
        assertEquals(0x04, HidUsage.of(29))
        assertEquals(0x1D, HidUsage.of(54))
        assertEquals(0x27, HidUsage.of(7))
        assertEquals(0x1E, HidUsage.of(8))
        assertEquals(0x29, HidUsage.of(111))
        assertEquals(0x52, HidUsage.of(19))
        assertEquals(0x3A, HidUsage.of(131))
        assertEquals(0x45, HidUsage.of(142))
        assertEquals(0xE3, HidUsage.of(117))
        assertNull(HidUsage.of(4)) // back
    }

    @Test fun metaStateMapsToModifiers() {
        assertEquals(0L, HidUsage.modifiers(0))
        assertEquals(SHIFT or COMMAND, HidUsage.modifiers(0x1 or 0x10000))
        assertEquals(CONTROL or OPTION, HidUsage.modifiers(0x1000 or 0x2))
    }
}
