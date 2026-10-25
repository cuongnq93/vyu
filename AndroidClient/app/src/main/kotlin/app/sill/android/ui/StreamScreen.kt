package app.sill.android.ui

import android.app.Activity
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sill.android.R
import app.sill.android.TAG
import app.sill.android.input.KeyboardSink
import app.sill.android.input.TouchSender
import app.sill.android.input.macTouch
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.android.video.HevcDecoder
import app.sill.protocol.model.StreamSource
import app.sill.protocol.video.FrameMapping
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val BAR = Color(0xFF141414)
private val TILE = Color(0xFF2A2A2A)

/** The stream screen (spec §11, plan 2's one layout): the bar, then the picture fitted into the rest. Back disconnects. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder) {
    Immersive()
    BackHandler(onBack = client::disconnect)
    var keyboard by remember { mutableStateOf<KeyboardSink?>(null) }
    val keyboardShown = WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            StreamBar(stream, client) {
                TextButton(onClick = { if (keyboardShown) keyboard?.hideKeyboard() else keyboard?.showKeyboard() }) {
                    Text(stringResource(if (keyboardShown) R.string.keyboard_hide else R.string.keyboard), color = Color.White)
                }
            }
            Picture(stream, client, decoder, Modifier.weight(1f).fillMaxWidth())
        }
        // The keyboard's sink: 1 dp, focused from the start, so a hardware keyboard reaches the Mac with or without the soft one.
        AndroidView(
            factory = { context -> KeyboardSink(context, client::sendInput).also { sink -> keyboard = sink; sink.post { sink.requestFocus() } } },
            modifier = Modifier.size(1.dp),
        )
    }
}

/** The picture fitted into its panel; the panel's size, in dp, is the session's viewport. */
@Composable
private fun Picture(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, modifier: Modifier) {
    val density = LocalDensity.current
    val videoSize by decoder.size.collectAsStateWithLifecycle()
    var panel by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sender = remember(client) {
        TouchSender(client::sendInput, density.density) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    }
    var coastJob by remember { mutableStateOf<Job?>(null) }
    Box(
        modifier
            .onSizeChanged { size ->
                panel = size
                client.viewport(size.width / density.density.toDouble(), size.height / density.density.toDouble())
            }
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        if (panel.width > 0 && panel.height > 0) {
            val v = videoSize
            val fitted = v?.let { FrameMapping.fit(panel.width.toFloat(), panel.height.toFloat(), it.width, it.height) }
            // Before the size is known the Surface fills the panel, so the decoder has it when the first keyframe comes.
            val rect = fitted ?: FrameMapping.Rect(0f, 0f, panel.width.toFloat(), panel.height.toFloat())
            VideoSurface(
                decoder,
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() }),
            )
            if (fitted != null) {
                LaunchedEffect(fitted, origin) {
                    Log.i(
                        TAG,
                        "stream: picture on screen at ${(origin.x + fitted.left).roundToInt()},${(origin.y + fitted.top).roundToInt()} " +
                            "${fitted.width.roundToInt()}x${fitted.height.roundToInt()} px",
                    )
                }
            }
        }
        val touchRect = videoSize?.let { FrameMapping.fit(panel.width.toFloat(), panel.height.toFloat(), it.width, it.height) }
        SideEffect { sender.rect = touchRect }
        Box(
            Modifier.matchParentSize().macTouch(sender) {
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
        )
        stream.reconnectLine?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center)) }
    }
}

/** The system bars hide while the picture shows; a swipe from the edge brings them back for a moment. */
@Composable
private fun Immersive() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** The bar over the picture: the Desktop and the Mac's windows to pick from, [extra] buttons, then Disconnect. */
@Composable
internal fun StreamBar(stream: StreamUi, client: StreamClient, extra: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(BAR)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "desktop") {
                SourceTile(stringResource(R.string.desktop), null, stream.active == StreamSource.Desktop) { client.select(StreamSource.Desktop) }
            }
            items(stream.windows, key = { it.id }) { w ->
                SourceTile(w.appName, stream.thumbnails[w.id], stream.active == StreamSource.Window(w.id)) { client.select(StreamSource.Window(w.id)) }
            }
        }
        extra()
        TextButton(onClick = client::disconnect) { Text(stringResource(R.string.disconnect), color = Color.White) }
    }
}

@Composable
private fun SourceTile(title: String, image: ImageBitmap?, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.width(96.dp).clip(shape)
            .border(2.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(48.dp).background(TILE, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Text(
            title, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
