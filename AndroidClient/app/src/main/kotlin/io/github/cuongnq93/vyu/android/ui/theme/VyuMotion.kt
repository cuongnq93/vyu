package io.github.cuongnq93.vyu.android.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** design/android/motion.md: durations in ms and Material 3's curves. */
object VyuMotion {
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val StandardDecelerate = CubicBezierEasing(0f, 0f, 0f, 1f)
    val StandardAccelerate = CubicBezierEasing(0.3f, 0f, 1f, 1f)
    const val KEY_UP = 100
    const val THUMB_LIFT = 150
    const val PANEL_OUT = 200
    const val AA = 250
    const val CROSSFADE = 250
    const val PANEL_IN = 300
    const val POSTURE = 300
    const val HINT_FADE = 500
    const val HINT = 4_000
    /** Book → laptop: the bar, then the keys, then the trackpad, each this much after the one before. */
    const val POSTURE_STAGGER = 30
}

/** Android's "Remove animations" (animator duration scale 0): every change happens at once. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** A tween of the design, or a snap when [reduce]. */
fun <T> vyuTween(durationMs: Int, easing: Easing, reduce: Boolean, delayMs: Int = 0): FiniteAnimationSpec<T> =
    if (reduce) snap() else tween(durationMs, delayMs, easing)
