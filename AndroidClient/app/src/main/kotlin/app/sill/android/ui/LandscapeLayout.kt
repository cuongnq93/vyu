package app.sill.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.android.video.HevcDecoder

private val BAR = Color(0xFF141414)
private val DRAWER_WIDTH = 380.dp
private val PANEL_WIDTH = 360.dp

/**
 * A screen not taller than wide (spec §11): the bar over the picture, which takes the rest and is
 * touched directly. [compact]: a phone on its side, whose bar keeps plan 2's tight padding; an inner
 * display gets a roomier one. The drawer hangs from the bar's start and the Settings panel from its
 * end, over the picture; the bar stays live while they are open.
 */
@Composable
internal fun LandscapeLayout(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, compact: Boolean, controls: StreamControls) {
    Column(Modifier.fillMaxSize()) {
        StreamBar(
            compact,
            leading = {
                BarButton(stringResource(R.string.apps), open = controls.panel == Panel.APPS, onClick = { controls.toggle(Panel.APPS) })
                WindowStrip(stream, client, Modifier.weight(1f), hookLights = controls.hookLights)
            },
            trailing = {
                TextScaleButton(stream.scale, client::setScale, hookRuler = controls.hookRuler)
                BarButton(
                    stringResource(if (controls.keyboardShown) R.string.keyboard_hide else R.string.keyboard),
                    open = controls.keyboardShown, onClick = controls.toggleKeyboard,
                )
                BarButton(stringResource(R.string.settings), open = controls.panel == Panel.SETTINGS, onClick = { controls.toggle(Panel.SETTINGS) })
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Picture(stream, client, decoder, Modifier.fillMaxSize())
            if (controls.panel != null) PanelScrim(Modifier.matchParentSize()) { controls.openPanel(null) }
            when (controls.panel) {
                Panel.APPS -> AppDrawer(
                    stream, client, onClose = { controls.openPanel(null) },
                    Modifier.align(Alignment.TopStart).width(DRAWER_WIDTH).fillMaxHeight(),
                )
                Panel.SETTINGS -> SettingsPanel(
                    stream, client, onClose = { controls.openPanel(null) },
                    Modifier.align(Alignment.TopEnd).width(PANEL_WIDTH).fillMaxHeight(),
                )
                null -> Unit
            }
        }
    }
}

/** The bar: [leading] (Apps, the window strip) then [trailing] (Aa, Keyboard, Settings), 8 dp apart, clear of the cutout. */
@Composable
internal fun StreamBar(compact: Boolean, leading: @Composable RowScope.() -> Unit, trailing: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(BAR)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = if (compact) 6.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        trailing()
    }
}
