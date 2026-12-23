package io.github.cuongnq93.vyu.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween

/** How far a panel slides in from, and back out toward, its side (design/android/motion.md). */
private const val SLIDE_DP = 24f

/** Where a panel is in its coming or going: 0 is gone, 1 is shown; [exiting] once its panel has been closed. */
internal class PanelPresence(val progress: Float, val exiting: Boolean)

/**
 * The shared presence of the panels hanging over the picture (Settings now, the Apps drawer too): [panel]
 * is the one the screen wants open; this keeps drawing the last one while it leaves, so a close slides it
 * 24 dp back toward the button that opened it while it fades ([VyuMotion.PANEL_OUT], accelerate), and an
 * open slides it in ([VyuMotion.PANEL_IN], decelerate); both at once with animations off. Only one panel
 * is ever drawn: a switch (Apps to Settings) drops the old one and brings the new one in. [content] puts
 * the panel where it goes and applies [panelPresence] to it.
 */
@Composable
internal fun PanelHost(panel: Panel?, content: @Composable (Panel, PanelPresence) -> Unit) {
    val reduce = rememberReduceMotion()
    var shown by remember { mutableStateOf(panel) }
    val progress = remember { Animatable(if (panel != null) 1f else 0f) }
    LaunchedEffect(panel) {
        if (panel != null) {
            if (shown != panel) {
                shown = panel
                progress.snapTo(0f)
            }
            progress.animateTo(1f, vyuTween(VyuMotion.PANEL_IN, VyuMotion.EmphasizedDecelerate, reduce))
        } else {
            progress.animateTo(0f, vyuTween(VyuMotion.PANEL_OUT, VyuMotion.EmphasizedAccelerate, reduce))
            shown = null
        }
    }
    val drawn = shown ?: return
    content(drawn, PanelPresence(progress.value, exiting = panel == null))
}

/**
 * The panel's coming and going: fades with [PanelPresence.progress] and slides [slideDp] toward its [side]
 * (+1: it comes from the right, -1: from the left; 0 only fades). While it exits it takes no
 * touch (the controls under the finger do nothing), no focus and no place in TalkBack.
 */
internal fun Modifier.panelPresence(p: PanelPresence, side: Float = 0f): Modifier =
    graphicsLayer {
        alpha = p.progress
        translationX = (1f - p.progress) * side.coerceIn(-1f, 1f) * SLIDE_DP * density
    }.then(
        if (!p.exiting) Modifier else Modifier
            .focusProperties { canFocus = false }
            .clearAndSetSemantics {}
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    // Before the panel's own controls see it: consumed, they do nothing.
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
    )
