package app.sill.android.ui

import android.app.Activity
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import app.sill.android.TestHooks
import app.sill.android.input.KeyboardSink
import app.sill.android.input.TouchSender
import app.sill.android.input.macTouch
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.android.video.HevcDecoder
import app.sill.protocol.video.FrameMapping
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val BAR = Color(0xFF141414)
private val TILE = Color(0xFF2A2A2A)

/** How long after the session's window list the `sillOpen` hook opens what it names. */
private const val OPEN_HOOK_DELAY_MS = 1_500L

/** Which panel hangs over the picture: one at a time. */
enum class Panel { SETTINGS, APPS }

/**
 * The stream screen (spec §11, still plan 2's one layout): the bar, then the picture fitted into the
 * rest, with the panel that is open hanging over it. Back closes an open panel, else disconnects.
 * [hooks]: Sill check's launch extras (sillOpen); empty in every other build.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, hooks: TestHooks) {
    Immersive()
    BackHandler(onBack = client::disconnect)
    var keyboard by remember { mutableStateOf<KeyboardSink?>(null) }
    val keyboardShown = WindowInsets.isImeVisible
    var panel by remember { mutableStateOf<Panel?>(null) }
    // A panel takes the keyboard down while it is open, and puts back one it took (iOS's Settings panel).
    var keyboardBeforePanel by remember { mutableStateOf(false) }
    // TEST ONLY (sillOpen): what the hook opened that a control opens by itself: the first window's lights, the Aa ruler.
    var hookOpened by remember { mutableStateOf<String?>(null) }
    fun openPanel(p: Panel?) {
        if (p == panel) return
        if (panel == null) {
            keyboardBeforePanel = keyboardShown
            if (keyboardShown) keyboard?.hideKeyboard()
        } else if (p == null && keyboardBeforePanel) {
            keyboardBeforePanel = false
            keyboard?.showKeyboard()
        }
        panel = p
    }
    // Composed after the one above, so it goes first while a panel is open.
    BackHandler(enabled = panel != null) { openPanel(null) }
    // The Apps drawer's search field may take the focus from the keyboard's sink while the drawer is open;
    // once it closes, the sink takes it back, so a hardware keyboard reaches the Mac again.
    LaunchedEffect(keyboard, panel) {
        val sink = keyboard ?: return@LaunchedEffect
        sink.takesFocusBack = { panel != Panel.APPS }
        if (panel != Panel.APPS && !sink.hasFocus()) sink.requestFocus()
    }
    OpenHook(hooks.open, stream) { what ->
        when (what) {
            "settings" -> openPanel(Panel.SETTINGS)
            "apps" -> openPanel(Panel.APPS)
            "lights", "aa" -> { hookOpened = what }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize()) {
            StreamBar(
                stream, client, hookLights = hookOpened == "lights",
                leading = {
                    BarButton(stringResource(R.string.apps), open = panel == Panel.APPS) {
                        openPanel(if (panel == Panel.APPS) null else Panel.APPS)
                    }
                },
            ) {
                TextScaleButton(stream.scale, client::setScale, hookRuler = hookOpened == "aa")
                BarButton(stringResource(if (keyboardShown) R.string.keyboard_hide else R.string.keyboard), open = keyboardShown) {
                    if (keyboardShown) keyboard?.hideKeyboard() else keyboard?.showKeyboard()
                }
                BarButton(stringResource(R.string.settings), open = panel == Panel.SETTINGS) {
                    openPanel(if (panel == Panel.SETTINGS) null else Panel.SETTINGS)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Picture(stream, client, decoder, Modifier.fillMaxSize())
                DecoderNotice(decoder, stream, client, Modifier.align(Alignment.Center))
                if (panel != null) PanelScrim { openPanel(null) }
                if (panel == Panel.SETTINGS) {
                    SettingsPanel(
                        stream, client, onClose = { openPanel(null) },
                        modifier = Modifier.align(Alignment.TopEnd).width(360.dp).fillMaxHeight(),
                    )
                }
                if (panel == Panel.APPS) {
                    AppDrawer(
                        stream, client, onClose = { openPanel(null) },
                        modifier = Modifier.align(Alignment.TopStart).width(380.dp).fillMaxHeight(),
                    )
                }
            }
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
        // The pointer over the picture and its touch layer, taking no touch itself.
        PointerSprite(client, touchRect, Modifier.matchParentSize())
        stream.reconnectLine?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center)) }
        stream.reconnectLine?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center)) }
    }
}

/**
 * TEST ONLY (Sill check's `sillOpen`, TestHooks): [apply] with [open], once per stream screen,
 * [OPEN_HOOK_DELAY_MS] after the session's window list is in (the stream screen shows from the first
 * one; a screen that comes up under a reconnect's line waits for its session), so a photograph finds
 * what it opens. Nothing without the extra.
 */
@Composable
internal fun OpenHook(open: String?, stream: StreamUi, apply: (String) -> Unit) {
    val current by rememberUpdatedState(stream)
    val act by rememberUpdatedState(apply)
    LaunchedEffect(Unit) {
        val what = open ?: return@LaunchedEffect
        snapshotFlow { current.reconnectLine == null }.first { it }
        delay(OPEN_HOOK_DELAY_MS)
        Log.i(TAG, "hook: open $what")
        act(what)
    }
}

/**
 * Under an open panel, over the picture (iOS's clear catcher): a tap closes the panel, and no touch
 * under it reaches the Mac. The bar stays live above it.
 */
@Composable
internal fun PanelScrim(onClose: () -> Unit) {
    val close by rememberUpdatedState(onClose)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })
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

/**
 * The bar over the picture: [leading] buttons, the Desktop and the Mac's windows to pick from
 * (WindowStrip; [hookLights] is its TEST ONLY hook), then [extra] buttons. Disconnect is in the
 * Settings panel's foot.
 */
@Composable
internal fun StreamBar(
    stream: StreamUi,
    client: StreamClient,
    hookLights: Boolean = false,
    leading: @Composable RowScope.() -> Unit = {},
    extra: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().background(BAR)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        WindowStrip(stream, client, Modifier.weight(1f), hookLights = hookLights)
        extra()
    }
}

/**
 * A button of the stream screen's bar (Apps, Aa, Keyboard, Desktop, Settings): its label in a pill of
 * the bar's look, lit while what it opens shows, at least 48 dp tall. [onClick] comes last, so a call
 * can pass it as a trailing lambda.
 */
@Composable
internal fun BarButton(label: String, open: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (open) MaterialTheme.colorScheme.primary else TILE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, color = if (open) MaterialTheme.colorScheme.onPrimary else Color.White,
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
