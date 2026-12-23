package io.github.cuongnq93.vyu.android.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.deck.AaButton
import io.github.cuongnq93.vyu.android.ui.deck.AaStops
import io.github.cuongnq93.vyu.android.ui.deck.DeckBarButton
import io.github.cuongnq93.vyu.android.ui.deck.ThumbnailStrip
import io.github.cuongnq93.vyu.android.ui.deck.TouchBlock
import io.github.cuongnq93.vyu.android.ui.deck.rememberAaState
import io.github.cuongnq93.vyu.android.ui.deck.rememberControlsFade
import io.github.cuongnq93.vyu.android.ui.deck.whileOffline
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.model.StreamSource

private val BAR_HEIGHT = 48.dp
private val DRAWER_WIDTH = 360.dp

/**
 * The cover display on its side (design/android/layout.md "Màn ngoài", Postures.md "Màn ngoài
 * ngang"): a compact bar on `deck-bar`, 48 dp tall and clear of the camera's cutout, one row with
 * 8 dp between Desktop, the windows (45 × 28 thumbnails; Aa's stops take their place while Aa is
 * open), Apps, Aa, Keyboard (the system's) and Settings; the picture takes the rest and is touched
 * directly. The drawer hangs from the bar's start, over the picture, and the bar stays live while it is
 * open; Settings is a bottom sheet, modal: it blocks the bar, and a tap outside it dismisses it. [fadeInControls]: this arrangement follows another
 * in the session (a turn), so the bar fades in.
 */
@Composable
internal fun LandscapeLayout(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls, fadeInControls: Boolean) {
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val offline = stream.reconnectLine != null
    val aa = rememberAaState(stream.scale, controls.hookRuler)
    val actions = controls.barActions
    val dim = aa.open
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().then(rememberControlsFade(fadeInControls)).background(deck.deckBar)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .height(BAR_HEIGHT),
        ) {
            Row(
                Modifier.fillMaxSize().whileOffline(offline).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                DeckBarButton(
                    R.drawable.glyph_desktop, null, stringResource(R.string.desktop),
                    open = stream.active == StreamSource.Desktop, dim = dim, onClick = actions.onDesktop,
                )
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    val spec = vyuTween<Float>(VyuMotion.AA, VyuMotion.Emphasized, reduce)
                    androidx.compose.animation.AnimatedVisibility(!aa.open, enter = fadeIn(spec), exit = fadeOut(spec)) {
                        ThumbnailStrip(stream, controls.windowOrder, actions, lightsBelow = true, hookLights = controls.hookLights, modifier = Modifier.fillMaxWidth())
                    }
                    androidx.compose.animation.AnimatedVisibility(aa.open, enter = fadeIn(spec), exit = fadeOut(spec)) { AaStops(aa) }
                }
                DeckBarButton(
                    R.drawable.ms_apps, null, stringResource(R.string.apps),
                    open = controls.panel == Panel.APPS, dim = dim, onClick = actions.onApps,
                )
                AaButton(stream.scale, aa, actions.onScale)
                DeckBarButton(
                    if (controls.keyboardShown) R.drawable.ms_keyboard_hide else R.drawable.ms_keyboard, null,
                    stringResource(if (controls.keyboardShown) R.string.key_keyboard_hide else R.string.key_keyboard_show),
                    open = controls.keyboardShown, dim = dim, onClick = controls.toggleKeyboard,
                )
                DeckBarButton(
                    R.drawable.ms_settings, null, stringResource(R.string.settings),
                    open = controls.panel == Panel.SETTINGS, dim = dim, onClick = actions.onSettings,
                )
            }
            // Nothing in the bar is touchable while there is no session.
            if (offline) TouchBlock(Modifier.fillMaxSize())
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Picture(stream, client, decoder, controls.onPane, Modifier.fillMaxSize(), linkLine = controls.linkLine)
            // The drawer has a clear scrim of its own; Settings is a modal sheet, with its scrim and its own dismissal.
            if (controls.panel == Panel.APPS) PanelScrim(Modifier.matchParentSize()) { controls.openPanel(null) }
            PanelHost(controls.panel.takeIf { it == Panel.APPS }) { _, presence ->
                AppDrawer(
                    stream, client, controls.drawerQuery, controls.setDrawerQuery, controls.drawerDeckTyping, onClose = { controls.openPanel(null) },
                    Modifier.align(Alignment.TopStart).width(DRAWER_WIDTH).fillMaxHeight().panelPresence(presence, side = -1f),
                )
            }
            if (controls.panel == Panel.SETTINGS) SettingsSheet(stream, client, controls.prefs, onClose = { controls.openPanel(null) })
        }
    }
}
