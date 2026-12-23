package io.github.cuongnq93.vyu.android

import android.view.inputmethod.EditorInfo
import io.github.cuongnq93.vyu.android.input.ImeFlags
import org.junit.Assert.assertEquals
import org.junit.Test

/** The keyboard learns nothing from what is typed in Vyu (Android's own constants, compile-time, so no device is needed). */
class ImeFlagsTest {
    @Test fun noLearningAddsTheFlagAndKeepsTheRest() {
        assertEquals(0x1000000, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        val options = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_FULLSCREEN
        assertEquals(options or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, ImeFlags.noLearning(options))
        assertEquals(ImeFlags.noLearning(options), ImeFlags.noLearning(ImeFlags.noLearning(options)))
    }

    @Test fun theKeyboardSinkAsksForIt() = assertEquals(
        EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
        ImeFlags.KEYBOARD_SINK,
    )
}
