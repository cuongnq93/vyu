package io.github.cuongnq93.vyu.android.ui.deck

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.cuongnq93.vyu.android.BuildConfig
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.Glyph
import io.github.cuongnq93.vyu.android.ui.Panel
import io.github.cuongnq93.vyu.android.ui.theme.DeckType
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.deckText
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import io.github.cuongnq93.vyu.protocol.input.TextScale
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.WindowCommand
import io.github.cuongnq93.vyu.protocol.model.WindowInfo
import io.github.cuongnq93.vyu.protocol.policy.WindowOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the Vyu bar's parts do. The bar draws and reports; the screen decides (Task 11). */
class VyuBarActions(
    val onEsc: () -> Unit,
    val onDesktop: () -> Unit,
    val onWindow: (Long) -> Unit,
    val onWindowCommand: (Long, WindowCommand.Action) -> Unit,
    val onReorder: (List<Long>) -> Unit,
    val onApps: () -> Unit,
    val onScale: (Double) -> Unit,
    /** Null where the arrangement has no Keyboard button. */
    val onKeyboard: (() -> Unit)?,
    val onSettings: () -> Unit,
    val onFunctionKey: (Int) -> Unit,
) {
    companion object {
        /** Does nothing: the gallery's. */
        val None = VyuBarActions({}, {}, {}, { _, _ -> }, {}, {}, {}, null, {}, {})
    }
}

private val ButtonShape = RoundedCornerShape(8.dp)

/** The bar's height, and so every item's touch height; the faces inside are 32 dp. */
private val BAR_HEIGHT = 40.dp

/** A stacked button's room inside its 1 dp border, each side: the glyph and the word are centred in what is left. */
private val STACKED_PADDING = 4.dp

/** How far [stackedLabelScale] shrinks the labels at most; a word still too wide past it is clipped. */
private const val MIN_LABEL_SCALE = 0.6f

/**
 * One scale for every label of a row of stacked buttons (the cover's row 1), at most 1: the widest
 * of [labels], drawn in key-fn type, fits a [cellWidth] cell. So a word longer in another language
 * ("Màn hình nền") shrinks the whole row alike, never cut and never one label smaller than the rest
 * (design/android/README.md, "Chừa chỗ cho tiếng Việt"). English fits, and keeps its size.
 */
@Composable
fun stackedLabelScale(labels: List<String>, cellWidth: Dp): Float {
    val measurer = rememberTextMeasurer()
    val style = deckText(DeckType.keyFn)
    val density = LocalDensity.current
    return remember(labels, cellWidth, style, density) {
        val room = with(density) { (cellWidth - STACKED_PADDING * 2 - 2.dp).toPx() }
        val widest = labels.maxOfOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width } ?: 0
        if (widest <= room) 1f else (room / widest).coerceAtLeast(MIN_LABEL_SCALE)
    }
}

/** Key-fn type at [scale] (the labels a row of stacked buttons shares, [stackedLabelScale]). */
@Composable
private fun labelStyle(scale: Float): TextStyle {
    val style = deckText(DeckType.keyFn)
    return if (scale >= 1f) style else style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale)
}

/**
 * One button of the Vyu bar (design/android/components/VyuBar.md; preview.css .sl-bitem): 32 dp
 * tall, at least 48 wide unless [modifier] fixes a width, a glyph and/or a word. [open]: the thing
 * it opens is showing. [dim]: faded and untouchable while Aa is open. [horizontalPadding]: 8 dp;
 * the F-key row, which divides what is left, takes none. [stacked]: the label under the glyph, the
 * face filling the height [modifier] gives it (the cover's row 1, whose cells are 50 dp tall), with
 * [STACKED_PADDING] beside them. [labelScale]: the label's type at that scale (a row's
 * [stackedLabelScale]).
 */
@Composable
fun DeckBarButton(
    @DrawableRes glyph: Int?,
    label: String?,
    contentDescription: String,
    open: Boolean = false,
    dim: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 8.dp,
    stacked: Boolean = false,
    labelScale: Float = 1f,
) {
    val view = LocalView.current
    BarButtonFace(
        glyph, label, open, dim, horizontalPadding, stacked, labelScale,
        modifier.semantics { this.contentDescription = contentDescription; role = Role.Button }
            .then(if (dim) Modifier else Modifier.clickable(role = Role.Button) { view.haptic(Haptic.KEY); onClick() }),
    )
}

/** The look of a bar button, with no touch handling or semantics of its own. */
@Composable
private fun BarButtonFace(
    @DrawableRes glyph: Int?,
    label: String?,
    open: Boolean,
    dim: Boolean,
    horizontalPadding: Dp,
    stacked: Boolean,
    labelScale: Float,
    modifier: Modifier,
) {
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val alpha by animateFloatAsState(if (dim) 0.38f else 1f, vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce), label = "dim")
    val ink = if (open) deck.onDeckModLatched else deck.deckKeyLabel
    val face = if (open) deck.deckModLatched else deck.deckKey
    val edge = if (open) deck.deckModLatched else deck.deckKeyEdge
    if (stacked) {
        Column(
            Modifier.then(modifier).alpha(alpha).background(face, ButtonShape).border(1.dp, edge, ButtonShape).padding(horizontal = STACKED_PADDING),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (glyph != null) Glyph(glyph, ink, 20.dp)
            if (label != null) Text(label, color = ink, style = labelStyle(labelScale), maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
        }
        return
    }
    Row(
        Modifier.then(modifier).alpha(alpha).height(BAR_HEIGHT).widthIn(min = 48.dp)
            // The touch area spans the whole 40 dp bar; the painted face is the design's 32 dp, centred in it.
            .padding(vertical = 4.dp)
            .background(face, ButtonShape)
            .border(1.dp, edge, ButtonShape)
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) Glyph(glyph, ink, 20.dp)
        if (label != null) Text(label, color = ink, style = deckText(DeckType.keyFn), maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
}

@Composable
fun EscKey(onClick: () -> Unit, dim: Boolean = false) {
    DeckBarButton(null, stringResource(R.string.bar_esc), stringResource(R.string.bar_esc_description), dim = dim, onClick = onClick, modifier = Modifier.size(42.dp, BAR_HEIGHT), horizontalPadding = 0.dp)
}

/** The windows of this Mac in this device's [order]; the Desktop is the bar's own button. */
@Composable
fun ThumbnailStrip(
    stream: StreamUi,
    order: List<Long>,
    actions: VyuBarActions,
    lightsBelow: Boolean,
    hookLights: Boolean,
    modifier: Modifier,
    thumbHeight: Dp = 28.dp,
) {
    val windows = WindowOrder.arrange(stream.windows, order)
    val ids = windows.map { it.id }
    val width = thumbHeight * 1.6f
    val stepPx = with(LocalDensity.current) { (width + 8.dp).toPx() }
    var lightsFor by remember { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState()
    // A window that went takes its lights with it.
    LaunchedEffect(ids) { if (lightsFor !in ids) lightsFor = null }
    LaunchedEffect(hookLights) {
        if (!hookLights) return@LaunchedEffect
        val first = windows.firstOrNull() ?: return@LaunchedEffect
        list.scrollToItem(0)
        lightsFor = first.id
    }
    // The strip is as tall as a tile plus the room its ring and underline take, so neither is clipped.
    LazyRow(
        modifier.requiredHeight(thumbHeight + 14.dp), state = list,
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
    ) {
        itemsIndexed(windows, key = { _, w -> w.id }) { index, w ->
            WindowThumbnail(
                w, stream.thumbnails[w.id], stream.icons[w.bundleID], thumbHeight,
                active = stream.active == StreamSource.Window(w.id),
                lightsShown = lightsFor == w.id, lightsBelow = lightsBelow, stepPx = stepPx,
                onSelect = { actions.onWindow(w.id) },
                onHold = { lightsFor = w.id },
                onLight = { action -> lightsFor = null; actions.onWindowCommand(w.id, action) },
                onDismiss = { lightsFor = null },
                onDrop = { delta -> if (delta != 0) actions.onReorder(WindowOrder.moved(ids, index, index + delta)) },
            )
        }
    }
}

@Composable
private fun WindowThumbnail(
    window: WindowInfo,
    image: ImageBitmap?,
    icon: ImageBitmap?,
    height: Dp,
    active: Boolean,
    lightsShown: Boolean,
    lightsBelow: Boolean,
    stepPx: Float,
    onSelect: () -> Unit,
    onHold: () -> Unit,
    onLight: (WindowCommand.Action) -> Unit,
    onDismiss: () -> Unit,
    onDrop: (Int) -> Unit,
) {
    val deck = LocalDeckColors.current
    val view = LocalView.current
    val reduce = rememberReduceMotion()
    val k = height.value / 28f
    val shape = RoundedCornerShape(4.dp * k)
    val longPressMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val currentHold by rememberUpdatedState(onHold)
    val currentDrop by rememberUpdatedState(onDrop)
    val currentDismiss by rememberUpdatedState(onDismiss)
    var lifted by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val lift by animateFloatAsState(if (lifted) 1f else 0f, vyuTween(VyuMotion.THUMB_LIFT, VyuMotion.Emphasized, reduce), label = "lift")
    val description = stringResource(R.string.thumb_description, window.appName, window.title)
    val viewing = stringResource(R.string.thumb_viewing)
    val actionLabel = stringResource(R.string.window_actions)
    // The touch area spans the bar's 40 dp; the tile is drawn centred in it, and only the tile moves.
    Box(
        Modifier.size(height * 1.6f, height + 12.dp)
            .semantics {
                contentDescription = description
                if (active) stateDescription = viewing
                role = Role.Button
                onLongClick(actionLabel) { onHold(); true }
            }
            .clickable(onClick = onSelect)
            .pointerInput(longPressMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pressed = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    // Held: the three buttons show. Still holding and moving past the touch slop lifts it instead.
                    view.haptic(Haptic.LONG_PRESS)
                    currentHold()
                    pressed.consume()
                    var dragging = false
                    var released = false
                    var travelled = 0f
                    val slop = viewConfiguration.touchSlop
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                released = true
                                break
                            }
                            travelled += change.positionChange().x
                            if (!dragging && abs(travelled) > slop) {
                                dragging = true
                                lifted = true
                                currentDismiss()
                                view.haptic(Haptic.DRAG)
                            }
                            if (dragging) dragX = travelled
                            change.consume()
                        }
                    } finally {
                        // Only a release drops it; a cancel puts the tile back where it was.
                        val delta = if (dragging && released) (dragX / stepPx).roundToInt() else 0
                        if (dragging) {
                            dragX = 0f
                            lifted = false
                        }
                        if (delta != 0) currentDrop(delta)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
    Box(
        Modifier.size(height * 1.6f, height)
            .graphicsLayer {
                translationX = dragX
                translationY = -4.dp.toPx() * lift
                val s = 1f + 0.06f * lift
                scaleX = s
                scaleY = s
            }
            .then(if (lifted) Modifier.shadow(6.dp, shape) else Modifier),
    ) {
        Box(
            Modifier.matchParentSize()
                .drawBehind {
                    if (active) {
                        val r = 4.dp.toPx() * k
                        drawRoundRect(deck.deckBar, Offset(-0.5.dp.toPx(), -0.5.dp.toPx()), Size(size.width + 1.dp.toPx(), size.height + 1.dp.toPx()), CornerRadius(r + 0.5.dp.toPx()), Stroke(1.dp.toPx()))
                        drawRoundRect(deck.thumbActive, Offset(-2.dp.toPx(), -2.dp.toPx()), Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()), CornerRadius(r + 2.dp.toPx()), Stroke(2.dp.toPx()))
                        drawRoundRect(
                            deck.thumbActive, Offset(12.dp.toPx(), size.height + 4.dp.toPx()), Size(size.width - 24.dp.toPx(), 2.dp.toPx()), CornerRadius(1.dp.toPx()),
                        )
                    }
                }
                .clip(shape).background(deck.deckKeyPressed),
        ) {
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        if (icon != null) {
            Image(
                icon, null,
                Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(14.dp * k)
                    .border(1.5.dp, deck.deckBar, RoundedCornerShape(4.dp)).clip(RoundedCornerShape(4.dp)),
            )
        }
        if (lightsShown) {
            Popup(popupPositionProvider(lightsBelow), onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
                val shown = remember { Animatable(0f) }
                LaunchedEffect(Unit) { shown.animateTo(1f, vyuTween(VyuMotion.THUMB_LIFT, VyuMotion.Emphasized, reduce)) }
                Box(Modifier.graphicsLayer { alpha = shown.value; val s = 0.92f + 0.08f * shown.value; scaleX = s; scaleY = s }) {
                    WindowLights(onLight)
                }
            }
        }
    }
    }
}

/** The lights hang 4 dp above the thumbnail, centred on it (below it where [below]: the cover's strip is at the top). */
private fun popupPositionProvider(below: Boolean) = object : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val gap = 12
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val aboveY = anchorBounds.top - popupContentSize.height - gap
        val belowY = anchorBounds.bottom + gap
        val y = if (below || aboveY < 0) belowY else aboveY
        return IntOffset(x, y)
    }
}

/** Aa's state, shared by its button (the gesture) and its stops (what the bar shows in place of the thumbnails). */
@Stable
class AaState {
    var open by mutableStateOf(false)
    var start by mutableIntStateOf(0)
    var live by mutableIntStateOf(0)

    /** Each stop's centre x in window coordinates, written by [AaStops]; NaN until laid out. */
    val centers = FloatArray(TextScale.DETENTS.size) { Float.NaN }
    internal var logged = ""
}

/** [hookRuler]: TEST ONLY (vyuOpen aa), the stops are open from the start and stay. */
@Composable
fun rememberAaState(scale: Double?, hookRuler: Boolean): AaState {
    val state = remember { AaState() }
    val current by rememberUpdatedState(scale)
    LaunchedEffect(hookRuler) {
        if (!hookRuler) return@LaunchedEffect
        state.start = TextScale.index(current)
        state.live = state.start
        state.open = true
    }
    return state
}

/**
 * The Aa button: a press opens [state] (the bar then shows [AaStops]); the finger, still on this
 * button, moves between the stops by its travel from the press (a stop's spacing to a detent); the lift applies it once (every change makes the Mac resize
 * the window and restart the stream), and a press that moved nowhere changes nothing. [stacked] and
 * [labelScale]: as [DeckBarButton]'s.
 */
@Composable
fun AaButton(scale: Double?, state: AaState, onScale: (Double) -> Unit, modifier: Modifier = Modifier, stacked: Boolean = false, labelScale: Float = 1f) {
    val view = LocalView.current
    val last = TextScale.DETENTS.size - 1
    val index = TextScale.index(scale)
    val currentScale by rememberUpdatedState(scale)
    val apply by rememberUpdatedState(onScale)
    val fallbackStepPx = with(LocalDensity.current) { 48.dp.toPx() }
    val description = stringResource(R.string.text_scale)
    Box(modifier, propagateMinConstraints = true) {
        Box(Modifier.clearAndSetSemantics {}, propagateMinConstraints = true) {
            BarButtonFace(R.drawable.glyph_aa, TextScale.label(scale), state.open, false, 8.dp, stacked, labelScale, Modifier.then(if (stacked) Modifier.fillMaxSize() else Modifier))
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
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        state.start = TextScale.index(currentScale)
                        state.live = state.start
                        state.open = true
                        view.haptic(Haptic.KEY)
                        var lifted = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    lifted = true
                                    break
                                }
                                // Travel from where the press began, a stop's spacing to a detent as the old ruler had it:
                                // a tap that jitters changes nothing.
                                val c = state.centers
                                val step = if (c.any { it.isNaN() }) fallbackStepPx else abs(c[1] - c[0]).coerceAtLeast(1f)
                                val next = TextScale.detent(state.start, change.position.x - down.position.x, step)
                                if (next != state.live) {
                                    state.live = next
                                    view.haptic(Haptic.DETENT)
                                }
                                change.consume()
                            }
                        } finally {
                            // Cancelled (the bar went away mid-drag): closed, nothing applied.
                            state.open = false
                            if (lifted && state.live != state.start) apply(TextScale.DETENTS[state.live])
                        }
                    }
                },
        )
    }
}

/** The five stops in a 32 dp pill (preview.css .sl-aa), where the bar puts its thumbnails while Aa is open. */
@Composable
fun AaStops(state: AaState, modifier: Modifier = Modifier) {
    val deck = LocalDeckColors.current
    val pill = RoundedCornerShape(50)
    Row(
        modifier.height(32.dp).fillMaxWidth().clip(pill).background(deck.deckKey).border(1.dp, deck.deckKeyEdge, pill).padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in TextScale.DETENTS.indices) {
            val on = i == state.live
            Box(
                Modifier.widthIn(min = 44.dp).height(24.dp)
                    .onGloballyPositioned {
                        state.centers[i] = it.positionInWindow().x + it.size.width / 2f
                        // For the tools that slide on Aa (tools/device-check.sh): where the stops are, once all are placed.
                        if (BuildConfig.TEST_HOOKS && i == TextScale.DETENTS.size - 1 && state.centers.none { c -> c.isNaN() }) {
                            val line = "aa: stops at " + state.centers.joinToString(" ") { c -> c.roundToInt().toString() } + " px"
                            if (line != state.logged) {
                                state.logged = line
                                Log.i(TAG, line)
                            }
                        }
                    }
                    .background(if (on) deck.deckModLatched else androidx.compose.ui.graphics.Color.Transparent, pill),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    TextScale.label(TextScale.DETENTS[i]), maxLines = 1, softWrap = false,
                    color = if (on) deck.onDeckModLatched else deck.deckKeyLabelMuted, style = deckText(DeckType.keyFn),
                )
            }
        }
    }
}

/** F1 to F12 in what is left of the bar while fn is held. */
@Composable
fun FunctionRow(onKey: (Int) -> Unit, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (n in 1..12) {
            DeckBarButton(
                null, stringResource(R.string.bar_function_key, n), stringResource(R.string.bar_function_description, n),
                onClick = { onKey(n) }, modifier = Modifier.weight(1f), horizontalPadding = 0.dp,
            )
        }
    }
}

/**
 * The laptop arrangement's bar (design/android/components/VyuBar.md; preview.css .sl-bar): esc,
 * Desktop, the windows (Aa's stops while it is open), Apps, Aa, Settings; F1 to F12 after esc while
 * fn is held. Faded and untouchable while the session is being made again.
 */
@Composable
fun VyuBar(
    stream: StreamUi,
    order: List<Long>,
    panel: Panel?,
    fnHeld: Boolean,
    actions: VyuBarActions,
    hookLights: Boolean,
    hookRuler: Boolean,
    modifier: Modifier = Modifier,
    /** The Apps button's centre in the window's pixels, for the arrangement that hangs the drawer from it. */
    onAppsCenter: (Float) -> Unit = {},
) {
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val aa = rememberAaState(stream.scale, hookRuler)
    val offline = stream.reconnectLine != null
    val dim = aa.open
    Box(modifier.height(40.dp).fillMaxWidth()) {
        Row(
            Modifier.fillMaxSize().alpha(if (offline) 0.38f else 1f)
                // No session: TalkBack and switch access see a disabled bar, with no action to run.
                .then(if (offline) Modifier.clearAndSetSemantics { disabled() } else Modifier)
                .background(deck.deckBar, RoundedCornerShape(8.dp)).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            EscKey(actions.onEsc, dim = dim)
            if (fnHeld) {
                FunctionRow(actions.onFunctionKey, Modifier.weight(1f))
            } else {
                DeckBarButton(
                    R.drawable.glyph_desktop, null, stringResource(R.string.desktop),
                    open = stream.active == StreamSource.Desktop, dim = dim, onClick = actions.onDesktop,
                )
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(!aa.open, enter = fadeIn(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce)), exit = fadeOut(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce))) {
                        ThumbnailStrip(stream, order, actions, lightsBelow = false, hookLights = hookLights, modifier = Modifier.fillMaxWidth())
                    }
                    androidx.compose.animation.AnimatedVisibility(aa.open, enter = fadeIn(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce)), exit = fadeOut(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce))) {
                        AaStops(aa)
                    }
                }
                DeckBarButton(
                    R.drawable.ms_apps, null, stringResource(R.string.apps), open = panel == Panel.APPS, dim = dim, onClick = actions.onApps,
                    modifier = Modifier.onGloballyPositioned { onAppsCenter(it.positionInWindow().x + it.size.width / 2f) },
                )
                AaButton(stream.scale, aa, actions.onScale)
                DeckBarButton(R.drawable.ms_settings, null, stringResource(R.string.settings), open = panel == Panel.SETTINGS, dim = dim, onClick = actions.onSettings)
            }
        }
        if (offline) {
            // Nothing in the bar is touchable while there is no session.
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            })
        }
    }
}
