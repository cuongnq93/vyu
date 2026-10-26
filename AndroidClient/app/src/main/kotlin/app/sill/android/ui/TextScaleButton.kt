package app.sill.android.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.sill.android.R
import app.sill.protocol.input.TextScale
import kotlin.math.roundToInt

private val RULER = Color(0xFF2C3550)  // iOS Palette.controlOpen
private val LABEL = Color(0xFFC4C9D1)  // Palette.barLabel
private val TEXT = Color(0xFFEEF0F3)   // Palette.text
private val THUMB = Color(0xFF9BB7FF)  // Palette.accent

/** Finger travel, and ruler spacing, per detent. */
private val STEP = 36.dp

/** The ruler's room beyond its first and last detents. */
private val RULER_INSET = 30.dp
private val RULER_HEIGHT = 56.dp
private val TRACK_Y = 22.dp
private val LABEL_TOP = 34.dp

/**
 * Aa (spec §11, iOS's TextScaleControl): the Mac sizes a streamed window to the picture divided by
 * this scale, so a bigger number is a smaller Mac window and bigger text here. A press opens a ruler
 * of the five detents over the button, the detent it began on under the finger; a horizontal drag
 * moves between detents, 36 dp each, with a tick at each; the lift applies the detent once, since
 * every change makes the Mac resize the window and restart the stream. A press with no change of
 * detent changes nothing. [scale] null: the Mac window has never been asked to fit; it shows 1×.
 * [hookRuler]: TEST ONLY (sillOpen aa), the ruler shows with no finger on it, until a tap on it.
 */
@Composable
fun TextScaleButton(scale: Double?, onScale: (Double) -> Unit, modifier: Modifier = Modifier, hookRuler: Boolean = false) {
    val view = LocalView.current
    val stepPx = with(LocalDensity.current) { STEP.toPx() }
    val last = TextScale.DETENTS.size - 1
    val index = TextScale.index(scale)
    var start by remember { mutableIntStateOf(index) }
    var live by remember { mutableIntStateOf(index) }
    var shown by remember { mutableStateOf(false) }
    val currentScale by rememberUpdatedState(scale)
    val apply by rememberUpdatedState(onScale)
    LaunchedEffect(hookRuler) {
        if (!hookRuler) return@LaunchedEffect
        start = TextScale.index(currentScale)
        live = start
        shown = true
    }
    val description = stringResource(R.string.text_scale)
    // propagateMinConstraints: where a layout gives Aa a size of its own (a phone's row 1, Task 11), the
    // button fills it as its neighbours do; in a bar's row it keeps its own width.
    Box(modifier, propagateMinConstraints = true) {
        // Every bar button's look; its touches and what TalkBack reads are the overlay's.
        Box(Modifier.clearAndSetSemantics {}, propagateMinConstraints = true) {
            BarButton(stringResource(R.string.text_scale_button, TextScale.label(scale)), open = shown, onClick = {})
        }
        Box(
            Modifier.matchParentSize()
                .semantics {
                    contentDescription = description
                    stateDescription = TextScale.label(scale)
                    progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..last.toFloat(), steps = last - 1)
                    setProgress { target ->
                        val i = target.roundToInt().coerceIn(0, last)
                        if (i != index) apply(TextScale.DETENTS[i])
                        true
                    }
                }
                .pointerInput(stepPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        start = TextScale.index(currentScale)
                        live = start
                        shown = true
                        var lifted = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    lifted = true
                                    break
                                }
                                val next = TextScale.detent(start, change.position.x - down.position.x, stepPx)
                                if (next != live) {
                                    live = next
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                change.consume()
                            }
                        } finally {
                            // Cancelled (the bar went away mid-drag): closed, nothing applied.
                            shown = false
                            if (lifted && live != start) apply(TextScale.DETENTS[live])
                        }
                    }
                },
        )
        if (shown) Ruler(start, live, onTap = { shown = false })
    }
}

/**
 * The ruler over the button: the five detents' ticks and labels, the one the finger is on lit, with
 * the thumb on its tick. It sits so the detent the press began on is under the finger, so a drag of a
 * step puts the thumb on the next tick, under the finger again. A drag never touches it (a gesture
 * stays with the window it began in); a tap closes one the hook opened.
 */
@Composable
private fun Ruler(start: Int, live: Int, onTap: () -> Unit) {
    val last = TextScale.DETENTS.size - 1
    val shift = with(LocalDensity.current) { (STEP * (last / 2 - start)).roundToPx() }
    Popup(alignment = Alignment.Center, offset = IntOffset(shift, 0), properties = PopupProperties(focusable = false)) {
        Box(
            Modifier.size(STEP * last + RULER_INSET * 2, RULER_HEIGHT).clip(RoundedCornerShape(16.dp)).background(RULER)
                .pointerInput(Unit) { detectTapGestures { onTap() } },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val step = STEP.toPx()
                val inset = RULER_INSET.toPx()
                val y = TRACK_Y.toPx()
                drawLine(LABEL.copy(alpha = 0.35f), Offset(inset, y), Offset(inset + step * last, y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                for (i in 0..last) {
                    val x = inset + step * i
                    drawLine(LABEL.copy(alpha = 0.6f), Offset(x, y - 4.5.dp.toPx()), Offset(x, y + 4.5.dp.toPx()), strokeWidth = 2.dp.toPx())
                }
                drawCircle(THUMB, radius = 9.dp.toPx(), center = Offset(inset + step * live, y))
            }
            for (i in 0..last) {
                Text(
                    TextScale.label(TextScale.DETENTS[i]).removeSuffix("×"),
                    Modifier.offset(x = RULER_INSET + STEP * i - STEP / 2, y = LABEL_TOP).width(STEP),
                    color = if (i == live) TEXT else LABEL,
                    fontSize = 10.sp,
                    fontWeight = if (i == live) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
