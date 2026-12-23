package io.github.cuongnq93.vyu.android.ui.theme

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/** design/android/motion.md's haptics: one per thing the person just did. */
enum class Haptic { KEY, CLICK, RIGHT_CLICK, DRAG, LATCH, UNLATCH, DETENT, LONG_PRESS, DRAG_END, REJECT, CONFIRM }

fun View.haptic(h: Haptic) {
    val constant = when (h) {
        Haptic.KEY -> HapticFeedbackConstants.KEYBOARD_PRESS
        Haptic.CLICK -> HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.RIGHT_CLICK -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.DRAG -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.DRAG_START else HapticFeedbackConstants.LONG_PRESS
        Haptic.LATCH -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CLOCK_TICK
        Haptic.UNLATCH -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        Haptic.DETENT -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        Haptic.DRAG_END -> HapticFeedbackConstants.VIRTUAL_KEY_RELEASE
        Haptic.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
        Haptic.REJECT -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Haptic.CONFIRM -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else return
    }
    performHapticFeedback(constant)
}
