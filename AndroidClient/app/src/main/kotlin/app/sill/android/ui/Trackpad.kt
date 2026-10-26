package app.sill.android.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.sp
import app.sill.android.R
import app.sill.android.TAG
import app.sill.android.input.TrackpadSender
import app.sill.android.input.trackpadTouch
import app.sill.android.session.StreamClient
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// iOSClient/StreamScreen.swift's Palette: the trackpad's well, and muted text.
private val WELL = Color(0xFF101215)
private val WELL_HINT = Color(0xFFA4ABB5)

/**
 * The relative trackpad (iOSClient/TrackpadView.swift's Trackpad): the well, its dot grid, the hint,
 * and the touch surface. One finger moves the Mac's pointer from wherever it is, a tap clicks, a press
 * held still then moved drags, two fingers tap to right-click and slide to scroll. [verticalSpanPx]:
 * what vertical motion is measured against (null: the pad's height; TrackpadSender). [latched]: the key
 * row's modifiers, pressed around a click or a drag, which then calls [onLatchSpent].
 */
@Composable
fun Trackpad(
    client: StreamClient,
    verticalSpanPx: Float?,
    latched: Long,
    onLatchSpent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sender = remember(client) {
        TrackpadSender(client::sendInput, client::setOwnPointer, client::padAnchor, density.density) { view.performHapticFeedback(it) }
    }
    SideEffect {
        sender.verticalSpanPx = verticalSpanPx
        sender.latched = latched
        sender.onLatchSpent = onLatchSpent
    }
    var coastJob by remember { mutableStateOf<Job?>(null) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val label = stringResource(R.string.trackpad)
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .background(WELL)
            .drawBehind {
                // 1 dp dots on an 18 dp grid: the texture that says this is the surface to drag on.
                val step = 18.dp.toPx()
                val radius = 1.dp.toPx()
                val dot = Color.White.copy(alpha = 0.07f)
                var y = step / 2
                while (y < this.size.height) {
                    var x = step / 2
                    while (x < this.size.width) {
                        drawCircle(dot, radius, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .onSizeChanged {
                size = it
                sender.width = it.width.toFloat()
                sender.height = it.height.toFloat()
            }
            .onGloballyPositioned { origin = it.positionInWindow() }
            .semantics { contentDescription = label }
            .trackpadTouch(sender) {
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
            },
    ) {
        Text(
            stringResource(R.string.trackpad_hint),
            color = WELL_HINT,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(18.dp).clearAndSetSemantics {},
        )
    }
    if (size.width > 0 && size.height > 0) {
        // Where the pad is on screen, for tools/device-check.sh's swipes (as the picture logs its own).
        LaunchedEffect(size, origin) {
            Log.i(TAG, "trackpad: on screen at ${origin.x.roundToInt()},${origin.y.roundToInt()} ${size.width}x${size.height} px")
        }
    }
}
