package io.github.cuongnq93.vyu.android.ui

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.deck.AaButton
import io.github.cuongnq93.vyu.android.ui.deck.AaStops
import io.github.cuongnq93.vyu.android.ui.deck.DeckBarButton
import io.github.cuongnq93.vyu.android.ui.deck.ThumbnailStrip
import io.github.cuongnq93.vyu.android.ui.deck.TouchBlock
import io.github.cuongnq93.vyu.android.ui.deck.rememberAaState
import io.github.cuongnq93.vyu.android.ui.deck.rememberControlsFade
import io.github.cuongnq93.vyu.android.ui.deck.stackedLabelScale
import io.github.cuongnq93.vyu.android.ui.deck.whileOffline
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.PhonePortraitLayout
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import kotlin.math.roundToInt

/** How far above row 1's band the deck's surface starts (Postures.md: `layout.row1.top − 12`). */
private const val SURFACE_ABOVE_DP = 12f

/**
 * A phone held upright (spec §11, iOS's phone arrangement) in the deck's look: every rectangle is
 * PhonePortraitLayout's, from this screen's size alone (the window less its top inset), so nothing
 * moves when the streamed window changes shape or the soft keyboard comes up: it covers the
 * trackpad, and row 1's Keyboard button stays above it. The picture in a fixed 16:10 pane at the
 * top, black and touched directly as in landscape; under it, from [SURFACE_ABOVE_DP] above row 1 to
 * the bottom, the deck's surface with row 1 (Apps, Aa, Keyboard, Desktop, Settings: [DeckBarButton]s,
 * the label under the glyph), the window strip (44 dp thumbnails; the three window buttons show below
 * it; Aa's stops take its place while Aa is open), six keys ([KeyRow]) and the glass trackpad. The
 * drawer hangs under row 1 and spans it; row 1 stays live while it is open, as the landscape bar does,
 * the strip steps aside, and a tap anywhere else closes it and never reaches the Mac. Settings is a
 * bottom sheet instead, modal: it blocks everything under it, and a tap outside it dismisses it. [fadeInControls]: this arrangement follows another in the session, so its controls fade in.
 */
@Composable
internal fun PhonePortraitScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls, fadeInControls: Boolean) {
    val density = LocalDensity.current.density
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val offline = stream.reconnectLine != null
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .onGloballyPositioned { origin = it.positionInWindow() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val layout = remember(maxWidth, maxHeight) { PhonePortraitLayout(maxWidth.value, maxHeight.value) }
        LaunchedEffect(layout, origin) { logPhone(layout, origin, density) }
        val aa = rememberAaState(stream.scale, controls.hookRuler)
        val actions = controls.barActions
        val dim = aa.open

        // In reading order, which is also top to bottom: the picture, then the deck's parts.
        Picture(stream, client, decoder, controls.onPane, Modifier.at(layout.picture), linkLine = controls.linkLine)

        // The controls, over the black below the picture; they fade in after a fold or a turn, the picture never does.
        Box(Modifier.fillMaxSize().then(rememberControlsFade(fadeInControls)), contentAlignment = AbsoluteAlignment.TopLeft) {
            // The deck's surface, first so the parts sit over it; a touch on it stops here.
            val surfaceTop = layout.row1.top - SURFACE_ABOVE_DP
            Box(
                Modifier.at(LayoutRect(0f, surfaceTop, layout.width, layout.height - surfaceTop)).background(deck.deckSurface)
                    .pointerInput(Unit) {
                        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                    },
            )
            // Row 1, the strip and the keys, from row 1's top to the keys' bottom, dimmed and deaf with no session.
            val group = LayoutRect(0f, layout.row1.top, layout.width, layout.keys.bottom - layout.row1.top)
            fun rel(r: LayoutRect) = Modifier.absoluteOffset(r.left.dp, (r.top - group.top).dp).size(r.width.dp, r.height.dp)
            Box(Modifier.at(group), contentAlignment = AbsoluteAlignment.TopLeft) {
                Box(Modifier.fillMaxSize().whileOffline(offline), contentAlignment = AbsoluteAlignment.TopLeft) {
                    fun button(which: PhonePortraitLayout.Button) = rel(layout.buttons[which.ordinal])
                    val apps = stringResource(R.string.apps)
                    val keyboard = stringResource(R.string.keyboard)
                    val desktop = stringResource(R.string.desktop)
                    val settings = stringResource(R.string.settings)
                    // One size for the row's words: the widest fits its cell (Vietnamese's "Màn hình nền" would be cut).
                    val labelScale = stackedLabelScale(listOf(apps, keyboard, desktop, settings), layout.buttons[0].width.dp)
                    DeckBarButton(
                        R.drawable.ms_apps, apps, apps, open = controls.panel == Panel.APPS, dim = dim,
                        onClick = actions.onApps, modifier = button(PhonePortraitLayout.Button.APPS), stacked = true, labelScale = labelScale,
                    )
                    AaButton(stream.scale, aa, actions.onScale, button(PhonePortraitLayout.Button.TEXT_SIZE), stacked = true, labelScale = labelScale)
                    DeckBarButton(
                        if (controls.keyboardShown) R.drawable.ms_keyboard_hide else R.drawable.ms_keyboard,
                        keyboard,
                        stringResource(if (controls.keyboardShown) R.string.key_keyboard_hide else R.string.key_keyboard_show),
                        open = controls.keyboardShown, dim = dim, onClick = controls.toggleKeyboard,
                        modifier = button(PhonePortraitLayout.Button.KEYBOARD), stacked = true, labelScale = labelScale,
                    )
                    DeckBarButton(
                        R.drawable.glyph_desktop, desktop, desktop,
                        open = stream.active == StreamSource.Desktop, dim = dim, onClick = actions.onDesktop,
                        modifier = button(PhonePortraitLayout.Button.DESKTOP), stacked = true, labelScale = labelScale,
                    )
                    DeckBarButton(
                        R.drawable.ms_settings, settings, settings,
                        open = controls.panel == Panel.SETTINGS, dim = dim, onClick = actions.onSettings,
                        modifier = button(PhonePortraitLayout.Button.SETTINGS), stacked = true, labelScale = labelScale,
                    )
                    // The drawer and the panel cover the strip but for its ends: it goes while either is open.
                    if (controls.panel == null) {
                        Box(rel(layout.strip), contentAlignment = Alignment.Center) {
                            val spec = vyuTween<Float>(VyuMotion.AA, VyuMotion.Emphasized, reduce)
                            // 4 dp more than the strip's own padding: the first thumbnail lines up with Apps and esc.
                            AnimatedVisibility(!aa.open, enter = fadeIn(spec), exit = fadeOut(spec)) {
                                ThumbnailStrip(
                                    stream, controls.windowOrder, actions, lightsBelow = true, hookLights = controls.hookLights,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), thumbHeight = 44.dp,
                                )
                            }
                            AnimatedVisibility(aa.open, enter = fadeIn(spec), exit = fadeOut(spec)) {
                                AaStops(aa, Modifier.padding(horizontal = 8.dp))
                            }
                        }
                    }
                    KeyRow(
                        row = layout.keys, caps = layout.caps, modifiers = controls.modifiers, onModifiers = controls.setModifiers,
                        send = client::sendInput, enabled = !offline, modifier = rel(layout.keys),
                        typingHaptics = controls.hapticsTyping,
                    )
                }
                if (offline) TouchBlock(Modifier.fillMaxSize())
            }
            Trackpad(
                client, verticalSpanPx = layout.trackpadSpan * density, latched = { controls.deck.chordModifiers() },
                onLatchSpent = controls.spendModifiers, modifier = Modifier.at(layout.trackpad),
                hint = controls.trackpadHint, onHintShown = controls.onTrackpadHintShown, enabled = !offline,
                speed = controls.pointerSpeed,
            )
        }
        // The drawer has clear scrims of its own; Settings is a modal sheet, with its scrim and its own dismissal.
        if (controls.panel == Panel.APPS) {
            for (r in layout.dim) PanelScrim(Modifier.at(r)) { controls.openPanel(null) }
        }
        PanelHost(controls.panel.takeIf { it == Panel.APPS }) { _, presence ->
            AppDrawer(
                stream, client, controls.drawerQuery, controls.setDrawerQuery, controls.drawerDeckTyping, onClose = { controls.openPanel(null) }, Modifier.at(layout.panel).panelPresence(presence))
        }
        if (controls.panel == Panel.SETTINGS) SettingsSheet(stream, client, controls.prefs, onClose = { controls.openPanel(null) })
    }
}

/** The arrangement's targets in screen pixels, for the device checks (tools/device-check.sh taps the caps and strokes the trackpad by them). */
private fun logPhone(layout: PhonePortraitLayout, origin: Offset, density: Float) {
    fun x(dp: Float) = (origin.x + dp * density).roundToInt()
    fun y(dp: Float) = (origin.y + dp * density).roundToInt()
    fun centre(r: LayoutRect) = "${x(r.left + r.width / 2)},${y(r.top + r.height / 2)}"
    val t = layout.trackpad
    Log.i(
        TAG,
        "phone: ${layout.width.roundToInt()}×${layout.height.roundToInt()} dp, " +
            "the picture ${layout.picture.width.roundToInt()}×${layout.picture.height.roundToInt()} dp",
    )
    Log.i(TAG, "phone: buttons at ${layout.buttons.joinToString(" ") { centre(it) }} px")
    Log.i(TAG, "phone: caps at ${layout.caps.joinToString(" ") { centre(it) }} px")
    Log.i(TAG, "phone: trackpad at ${x(t.left)},${y(t.top)} ${(t.width * density).roundToInt()}x${(t.height * density).roundToInt()} px")
}

/** This element at [r], in a box with AbsoluteAlignment.TopLeft: never mirrored, as the Mac's controls keep their places. */
internal fun Modifier.at(r: LayoutRect): Modifier = absoluteOffset(r.left.dp, r.top.dp).size(r.width.dp, r.height.dp)
