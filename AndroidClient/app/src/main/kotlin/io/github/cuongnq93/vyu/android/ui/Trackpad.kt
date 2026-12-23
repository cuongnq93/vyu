package io.github.cuongnq93.vyu.android.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.input.TrackpadSender
import io.github.cuongnq93.vyu.android.input.trackpadTouch
import io.github.cuongnq93.vyu.android.session.StreamClient
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The glass trackpad (design/android/components/Trackpad.md; preview.css .sl-trackpad): `deck-trackpad`,
 * a 1 dp inner edge, 12 dp corners, no text but the first uses' hint ([hint]: one finger to move, tap
 * to click, two fingers to scroll; it stays [VyuMotion.HINT] ms, fades in [VyuMotion.HINT_FADE] and
 * calls [onHintShown] once: the screen decides when to show it). One finger moves the Mac's pointer from
 * wherever it is, a tap clicks, a press held still then moved drags, two fingers tap to right-click and
 * slide to scroll. [verticalSpanPx]: what vertical motion is measured against (null: the pad's height;
 * TrackpadSender). [latched]: the modifiers in force (latched, locked, held on the deck), pressed
 * around a click or a drag, which then calls [onLatchSpent]. [enabled] false: dimmed and deaf. [speed]: the pointer's travel multiplier (PointerSpeed).
 */
@Composable
fun Trackpad(
    client: StreamClient,
    verticalSpanPx: Float?,
    latched: () -> Long,
    onLatchSpent: () -> Unit,
    modifier: Modifier = Modifier,
    hint: Boolean = false,
    onHintShown: () -> Unit = {},
    enabled: Boolean = true,
    speed: Float = 1f,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val sender = remember(client) {
        TrackpadSender(client::sendInput, client::setOwnPointer, client::padAnchor, density.density) { view.haptic(it) }
    }
    SideEffect {
        sender.verticalSpanPx = verticalSpanPx
        sender.latched = latched
        sender.speed = speed
        sender.onLatchSpent = onLatchSpent
    }
    var coastJob by remember { mutableStateOf<Job?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val hintAlpha = remember { Animatable(if (hint) 1f else 0f) }
    val shown by rememberUpdatedState(onHintShown)
    LaunchedEffect(hint) {
        if (!hint) {
            hintAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        hintAlpha.snapTo(1f)
        shown()
        delay(VyuMotion.HINT.toLong())
        hintAlpha.animateTo(0f, vyuTween(VyuMotion.HINT_FADE, LinearEasing, reduce))
    }
    val label = stringResource(R.string.trackpad)
    val hintText = stringResource(R.string.trackpad_hint)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .background(deck.deckTrackpad)
            .border(1.dp, deck.deckTrackpadEdge, shape)
            .onSizeChanged {
                size = it
                sender.width = it.width.toFloat()
                sender.height = it.height.toFloat()
            }
            .onGloballyPositioned { origin = it.positionInWindow() }
            .semantics {
                contentDescription = label
                if (enabled) stateDescription = hintText else disabled()
            }
            .then(if (enabled) Modifier.trackpadTouch(sender) {
                if (coastJob?.isActive != true) {
                    coastJob = scope.launch {
                        var last = withFrameNanos { it }
                        while (true) {
                            val now = withFrameNanos { it }
                            if (!sender.step((now - last) / 1e9)) break
                            last = now
                        }
                    }
                }
            } else Modifier.pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }),
        contentAlignment = Alignment.Center,
    ) {
        if (hintAlpha.value > 0f) {
            Text(
                hintText,
                color = deck.deckKeyLabelMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 240.dp).alpha(hintAlpha.value).clearAndSetSemantics {},
            )
        }
    }
    if (size.width > 0 && size.height > 0) {
        // Where the pad is on screen, for tools/device-check.sh's swipes (as the picture logs its own).
        LaunchedEffect(size, origin) {
            Log.i(TAG, "trackpad: on screen at ${origin.x.roundToInt()},${origin.y.roundToInt()} ${size.width}x${size.height} px")
        }
    }
}
