package io.github.cuongnq93.vyu.android

import android.view.KeyEvent
import io.github.cuongnq93.vyu.protocol.input.HidUsage
import org.junit.Assert.assertEquals
import org.junit.Test

/** HidUsage writes Android's key codes and meta flags out by number; here they meet KeyEvent's own constants (compile-time, so no device is needed). */
class HidUsageAndroidTest {
    @Test fun keyCodesAreAndroids() {
        val expected = mapOf(
            KeyEvent.KEYCODE_A to 0x04, KeyEvent.KEYCODE_Z to 0x1D, KeyEvent.KEYCODE_1 to 0x1E, KeyEvent.KEYCODE_9 to 0x26,
            KeyEvent.KEYCODE_0 to 0x27, KeyEvent.KEYCODE_ENTER to 0x28, KeyEvent.KEYCODE_NUMPAD_ENTER to 0x28,
            KeyEvent.KEYCODE_ESCAPE to 0x29, KeyEvent.KEYCODE_DEL to 0x2A, KeyEvent.KEYCODE_TAB to 0x2B, KeyEvent.KEYCODE_SPACE to 0x2C,
            KeyEvent.KEYCODE_MINUS to 0x2D, KeyEvent.KEYCODE_EQUALS to 0x2E, KeyEvent.KEYCODE_LEFT_BRACKET to 0x2F,
            KeyEvent.KEYCODE_RIGHT_BRACKET to 0x30, KeyEvent.KEYCODE_BACKSLASH to 0x31, KeyEvent.KEYCODE_SEMICOLON to 0x33,
            KeyEvent.KEYCODE_APOSTROPHE to 0x34, KeyEvent.KEYCODE_GRAVE to 0x35, KeyEvent.KEYCODE_COMMA to 0x36,
            KeyEvent.KEYCODE_PERIOD to 0x37, KeyEvent.KEYCODE_SLASH to 0x38, KeyEvent.KEYCODE_CAPS_LOCK to 0x39,
            KeyEvent.KEYCODE_F1 to 0x3A, KeyEvent.KEYCODE_F12 to 0x45, KeyEvent.KEYCODE_INSERT to 0x49,
            KeyEvent.KEYCODE_MOVE_HOME to 0x4A, KeyEvent.KEYCODE_PAGE_UP to 0x4B, KeyEvent.KEYCODE_FORWARD_DEL to 0x4C,
            KeyEvent.KEYCODE_MOVE_END to 0x4D, KeyEvent.KEYCODE_PAGE_DOWN to 0x4E, KeyEvent.KEYCODE_DPAD_RIGHT to 0x4F,
            KeyEvent.KEYCODE_DPAD_LEFT to 0x50, KeyEvent.KEYCODE_DPAD_DOWN to 0x51, KeyEvent.KEYCODE_DPAD_UP to 0x52,
            KeyEvent.KEYCODE_CTRL_LEFT to 0xE0, KeyEvent.KEYCODE_SHIFT_LEFT to 0xE1, KeyEvent.KEYCODE_ALT_LEFT to 0xE2,
            KeyEvent.KEYCODE_META_LEFT to 0xE3, KeyEvent.KEYCODE_CTRL_RIGHT to 0xE4, KeyEvent.KEYCODE_SHIFT_RIGHT to 0xE5,
            KeyEvent.KEYCODE_ALT_RIGHT to 0xE6, KeyEvent.KEYCODE_META_RIGHT to 0xE7,
        )
        for ((code, usage) in expected) assertEquals("key code $code", usage, HidUsage.of(code))
    }

    @Test fun metaFlagsAreAndroids() {
        assertEquals(KeyEvent.META_SHIFT_ON, HidUsage.META_SHIFT_ON)
        assertEquals(KeyEvent.META_ALT_ON, HidUsage.META_ALT_ON)
        assertEquals(KeyEvent.META_CTRL_ON, HidUsage.META_CTRL_ON)
        assertEquals(KeyEvent.META_META_ON, HidUsage.META_META_ON)
    }
}
