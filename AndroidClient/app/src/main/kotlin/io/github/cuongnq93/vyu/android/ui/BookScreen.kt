package io.github.cuongnq93.vyu.android.ui

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.deck.AaButton
import io.github.cuongnq93.vyu.android.ui.deck.AaStops
import io.github.cuongnq93.vyu.android.ui.deck.DeckBarButton
import io.github.cuongnq93.vyu.android.ui.deck.EscKey
import io.github.cuongnq93.vyu.android.ui.deck.FunctionRow
import io.github.cuongnq93.vyu.android.ui.deck.MacKeyboardView
import io.github.cuongnq93.vyu.android.ui.deck.ThumbnailStrip
import io.github.cuongnq93.vyu.android.ui.deck.keyRects
import io.github.cuongnq93.vyu.android.ui.deck.rememberAaState
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.layout.BookLayout
import io.github.cuongnq93.vyu.protocol.layout.KeyPlacement
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The panels' width and gaps (layout.md "Book"), as in the laptop's top half. */
private const val PANEL_WIDTH_DP = 360f
private const val PANEL_GAP_DP = 12f
private const val SCREEN_GAP_DP = 16f

/** How far the bar and the keyboard come from when they appear. */
private const val RISE_DP = 24f

/**
 * The book posture (design/android/layout.md "Book", components/Postures.md): the Vyu bar across the
 * top in two groups clear of the fold, the picture 16:10 under it touched directly, and on demand the
 * Mac keyboard anchored at the bottom over the picture, split at the fold. Every region is
 * [BookLayout]'s. The SurfaceView stays StreamScreen's: the keyboard, the panels and the hint draw over
 * the pane without changing it, so the viewport sent to the Mac does not.
 */
@Composable
internal fun BookScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls, layout: StreamLayout.Book) {
    val density = LocalDensity.current
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val offline = stream.reconnectLine != null
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val width = maxWidth.value
        val height = maxHeight.value
        val book = remember(width, height, layout.band) { BookLayout(width, height, layout.band) }
        val cutoutTop = with(density) { WindowInsets.displayCutout.getTop(density).toDp().value }
        val closePanel = { controls.openPanel(null) }
        val keyboardUp = controls.macKeyboardShown

        Picture(stream, client, decoder, controls.onPane, Modifier.at(book.pane), linkLine = controls.linkLine)

        // The first uses' hint, on the left page of the black under the picture (the keyboard, when up, covers it).
        val hint = book.hint
        if (hint != null && controls.bookHint) BookHint(hint, controls.onBookHintShown, reduce)

        // The bar comes down from RISE_DP and fades in when the posture appears (laptop to book).
        val rise = remember { Animatable(if (reduce) 1f else 0f) }
        LaunchedEffect(reduce) {
            if (reduce) rise.snapTo(1f) else rise.animateTo(1f, vyuTween(VyuMotion.POSTURE, VyuMotion.Emphasized, false))
        }
        Box(
            Modifier.at(book.bar)
                .graphicsLayer {
                    translationY = -RISE_DP * density.density * (1f - rise.value)
                    alpha = rise.value
                },
        ) {
            BookBar(stream, controls, book, cutoutTop, offline)
        }

        val room = LayoutRect(0f, book.pane.top, width, book.pane.height)
        if (controls.panel != null) PanelScrim(Modifier.at(room), closePanel)
        val top = book.bar.bottom + PANEL_GAP_DP
        val panelMax = (room.bottom - PANEL_GAP_DP - top).coerceAtLeast(0f)
        // With a fold a panel keeps to the right page: its left edge at least FOLD_CLEAR past the band,
        // its right edge a panel gap from the screen's, narrowed to fit. Without one, as the laptop's.
        val rightLimit = width - PANEL_GAP_DP
        val pageLeft = layout.band?.let { it.endInclusive + StreamLayout.FOLD_CLEAR }
        val minLeft = pageLeft ?: SCREEN_GAP_DP
        val panelWidth = minOf(PANEL_WIDTH_DP, if (pageLeft != null) rightLimit - pageLeft else width - 2 * SCREEN_GAP_DP).coerceAtLeast(0f)
        val sized = Modifier.width(panelWidth.dp).heightIn(max = panelMax.dp)
        PanelHost(controls.panel) { p, presence ->
            when (p) {
                Panel.SETTINGS -> SettingsPanel(
                    stream, client, controls.prefs, onClose = closePanel,
                    sized.absoluteOffset((rightLimit - panelWidth).dp, top.dp).panelPresence(presence, side = 1f),
                )
                Panel.APPS -> {
                    val centre = (controls.appsCenterPx - origin.x) / density.density
                    val left = (if (centre.isNaN()) rightLimit - panelWidth else centre - panelWidth / 2)
                        .coerceIn(minLeft, (rightLimit - panelWidth).coerceAtLeast(minLeft))
                    AppDrawer(
                        stream, client, controls.drawerQuery, controls.setDrawerQuery, controls.drawerDeckTyping, onClose = closePanel, sized.absoluteOffset(left.dp, top.dp).panelPresence(presence))
                }
            }
        }

        // The Mac keyboard: a deck-surface strip at the bottom over the picture (the viewport does not change).
        val local = remember(book) {
            val keyboardTop = book.keyboard.top
            book.placements.map { row -> row.map { KeyPlacement(it.slot, LayoutRect(it.rect.left, it.rect.top - keyboardTop, it.rect.width, it.rect.height)) } }
        }
        val riseIn = with(density) { RISE_DP.dp.roundToPx() }
        AnimatedVisibility(
            keyboardUp,
            modifier = Modifier.at(book.keyboard),
            enter = slideInVertically(vyuTween(VyuMotion.PANEL_IN, VyuMotion.EmphasizedDecelerate, reduce)) { riseIn } +
                fadeIn(vyuTween(VyuMotion.PANEL_IN, VyuMotion.EmphasizedDecelerate, reduce)),
            exit = slideOutVertically(vyuTween(VyuMotion.PANEL_OUT, VyuMotion.EmphasizedAccelerate, reduce)) { riseIn } +
                fadeOut(vyuTween(VyuMotion.PANEL_OUT, VyuMotion.EmphasizedAccelerate, reduce)),
        ) {
            Box(
                Modifier.fillMaxSize().background(deck.deckSurface).pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                },
            ) {
                MacKeyboardView(local, controls.deck, controls.modifiers, controls.capsOn, enabled = !offline && keyboardUp, Modifier.fillMaxSize())
            }
        }
        if (keyboardUp) {
            LaunchedEffect(book, origin) {
                if (origin.isUnspecified) return@LaunchedEffect
                val d = density.density
                fun x(dp: Float) = (origin.x + dp * d).roundToInt()
                fun y(dp: Float) = (origin.y + (book.keyboard.top + dp) * d).roundToInt()
                Log.i(TAG, "deck: keys " + keyRects(local).joinToString(" ") { (id, r) -> "$id@${x(r.left + r.width / 2)},${y(r.top + r.height / 2)}" })
            }
        }
    }
}

/**
 * The bar's two groups on `deck-bar`: esc (only while the keyboard is up: its five rows have none),
 * Desktop and the windows on the left page; Apps, Aa, Keyboard and Settings on the right, or at the
 * end of the left group without a fold. Each group starts or ends at the fold's clear edge.
 */
@Composable
private fun BookBar(stream: StreamUi, controls: StreamControls, book: BookLayout, cutoutTop: Float, offline: Boolean) {
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val aa = rememberAaState(stream.scale, controls.hookRuler)
    val actions = controls.barActions
    val dim = aa.open
    val keyboardUp = controls.macKeyboardShown
    // Buttons are 40 dp in a 56 dp bar: a cutout that reaches into the bar moves them down within it.
    val shift = (cutoutTop - (book.bar.height - 40f) / 2).coerceIn(0f, (book.bar.height - 40f) / 2)

    @Composable
    fun trailing() {
        DeckBarButton(
            R.drawable.ms_apps, null, stringResource(R.string.apps), open = controls.panel == Panel.APPS, dim = dim, onClick = actions.onApps,
            modifier = Modifier.onGloballyPositioned { controls.setAppsCenterPx(it.positionInWindow().x + it.size.width / 2f) },
        )
        AaButton(stream.scale, aa, actions.onScale)
        DeckBarButton(
            R.drawable.ms_keyboard, null,
            stringResource(if (keyboardUp) R.string.key_keyboard_hide else R.string.key_keyboard_show),
            open = keyboardUp, dim = dim, onClick = controls.toggleMacKeyboard,
        )
        DeckBarButton(R.drawable.ms_settings, null, stringResource(R.string.settings), open = controls.panel == Panel.SETTINGS, dim = dim, onClick = actions.onSettings)
    }

    Box(Modifier.fillMaxSize().background(deck.deckBar)) {
        Box(
            Modifier.fillMaxSize().alpha(if (offline) 0.38f else 1f)
                .then(if (offline) Modifier.clearAndSetSemantics { disabled() } else Modifier),
        ) {
            Row(
                Modifier.at(book.leftGroup).padding(top = shift.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (keyboardUp) EscKey(actions.onEsc, dim = dim)
                if (controls.fnHeld) {
                    FunctionRow(actions.onFunctionKey, Modifier.weight(1f))
                } else {
                    DeckBarButton(
                        R.drawable.glyph_desktop, null, stringResource(R.string.desktop),
                        open = stream.active == StreamSource.Desktop, dim = dim, onClick = actions.onDesktop,
                    )
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(!aa.open, enter = fadeIn(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce)), exit = fadeOut(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce))) {
                            ThumbnailStrip(stream, controls.windowOrder, actions, lightsBelow = true, hookLights = controls.hookLights, modifier = Modifier.fillMaxWidth())
                        }
                        androidx.compose.animation.AnimatedVisibility(aa.open, enter = fadeIn(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce)), exit = fadeOut(vyuTween(VyuMotion.AA, VyuMotion.Emphasized, reduce))) {
                            AaStops(aa)
                        }
                    }
                }
                if (book.rightGroup == null) trailing()
            }
            book.rightGroup?.let { right ->
                Row(
                    Modifier.at(right).padding(top = shift.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
                ) { trailing() }
            }
        }
        if (offline) {
            // Nothing in the bar is touchable while there is no session.
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                },
            )
        }
    }
}

/** The first-run hint: it stays [VyuMotion.HINT] ms, fades in [VyuMotion.HINT_FADE], and counts once. */
@Composable
private fun BookHint(rect: LayoutRect, onShown: () -> Unit, reduce: Boolean) {
    val deck = LocalDeckColors.current
    val alpha = remember { Animatable(1f) }
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(Unit) {
        shown()
        delay(VyuMotion.HINT.toLong())
        alpha.animateTo(0f, vyuTween(VyuMotion.HINT_FADE, LinearEasing, reduce))
    }
    if (alpha.value > 0f) {
        Box(Modifier.at(rect).alpha(alpha.value).clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
            Text(stringResource(R.string.book_hint), color = deck.onStreamMuted, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        }
    }
}
