package io.github.cuongnq93.vyu.android.ui.deck

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween

/** What the cover's two arrangements share: how a bar looks and acts while there is no session, and how their controls appear after a fold or a turn. */

/** Faded and disabled for TalkBack and switch access while there is no session; pair it with [TouchBlock]. */
internal fun Modifier.whileOffline(offline: Boolean): Modifier =
    if (offline) alpha(0.38f).clearAndSetSemantics { disabled() } else this

/** Takes every touch over the controls under it (placed after them in a Box): nothing is touchable with no session. */
@Composable
internal fun TouchBlock(modifier: Modifier = Modifier) {
    Box(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        },
    )
}

/**
 * The controls of an arrangement that appears after another one in the same session fade in over
 * [VyuMotion.CROSSFADE] (linear); with [fadeIn] false, or the system's animations off, they are
 * there at once. Only the incoming controls fade, never the outgoing arrangement: two live
 * arrangements would both report their pane through StreamControls.onPane to the session's one
 * SurfaceView, which can sit in one place only. Returns the modifier that draws them at that alpha.
 */
@Composable
internal fun rememberControlsFade(fadeIn: Boolean): Modifier {
    val reduce = rememberReduceMotion()
    val progress = remember { Animatable(if (fadeIn && !reduce) 0f else 1f) }
    LaunchedEffect(reduce) {
        if (reduce) progress.snapTo(1f) else progress.animateTo(1f, vyuTween(VyuMotion.CROSSFADE, LinearEasing, false))
    }
    return Modifier.graphicsLayer { alpha = progress.value }
}
