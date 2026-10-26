package app.sill.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.unit.min
import app.sill.android.R
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.android.video.HevcDecoder
import app.sill.protocol.layout.StreamLayout
import app.sill.protocol.model.StreamSource

// iOS's regular portrait metrics (PortraitMetrics.regular): the picture pane's inset, the controls' padding and gaps.
private val PANE_INSET = 8.dp
private val SIDE = 14.dp
private val TOP = 12.dp
private val BOTTOM = 22.dp
private val ROW_GAP = 10.dp
private val DRAWER_WIDTH = 380.dp
private val PANEL_WIDTH = 360.dp

/** An inner display held upright (spec §11): the split at the middle. */
@Composable
internal fun HalvesScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls) {
    SplitScreen(stream, client, decoder, controls, StreamLayout.Halves)
}

/** Half open with the hinge across (spec §11): the split at the hinge, nothing drawn or touched on its band. */
@Composable
internal fun TabletopScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls, layout: StreamLayout.Tabletop) {
    SplitScreen(stream, client, decoder, controls, layout)
}

/**
 * The split arrangements (iOS's portrait halves): above, the picture, touched directly as in
 * landscape; below, the machine you drive it with, as a folded laptop's bottom half carries it: the
 * bar (Apps, the window strip, Aa, Desktop, Settings), the key row (whose last cap is the keyboard,
 * so the bar has no Keyboard button; the full one, or the compact one on a screen narrower than 600
 * dp) and the trackpad. The drawer and the Settings panel
 * hang under the bar, over the keys and the trackpad; the bar stays live while they are open, and a
 * tap on the picture or under the bar closes them and never reaches the Mac.
 */
@Composable
private fun SplitScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls, layout: StreamLayout) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = StreamLayout.split(layout, maxHeight.value) ?: return@BoxWithConstraints
        val room = maxWidth - SIDE * 2
        // A flip-style inner display is narrower than 600 dp: the full row's eleven caps would cut their words.
        val keys = if (maxWidth.value < StreamLayout.PHONE_MAX_WIDTH) KeyRowSet.COMPACT else KeyRowSet.FULL
        val closePanel = { controls.openPanel(null) }
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().height(split.pictureBottomDp.dp)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(PANE_INSET),
            ) {
                Picture(stream, client, decoder, controls.onPane, Modifier.fillMaxSize())
                if (controls.panel != null) PanelScrim(Modifier.matchParentSize(), closePanel)
            }
            // The hinge's band (none in Halves): nothing is drawn or touched on it.
            Spacer(Modifier.height((split.controlsTopDp - split.pictureBottomDp).dp))
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(start = SIDE, end = SIDE, top = TOP, bottom = BOTTOM),
                verticalArrangement = Arrangement.spacedBy(ROW_GAP),
            ) {
                SplitBar(stream, client, controls)
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
                        KeyRow(
                            set = keys, latched = controls.latched, onLatched = controls.setLatched,
                            keyboardShown = controls.keyboardShown, onKeyboard = controls.toggleKeyboard,
                            send = client::sendInput, modifier = Modifier.fillMaxWidth(),
                        )
                        Trackpad(
                            client, verticalSpanPx = null, latched = controls.latched,
                            onLatchSpent = { controls.setLatched(0L) }, modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                    }
                    if (controls.panel != null) PanelScrim(Modifier.matchParentSize(), closePanel)
                    when (controls.panel) {
                        Panel.APPS -> AppDrawer(
                            stream, client, onClose = closePanel,
                            Modifier.align(Alignment.TopStart).width(min(DRAWER_WIDTH, room)).fillMaxHeight(),
                        )
                        Panel.SETTINGS -> SettingsPanel(
                            stream, client, onClose = closePanel,
                            Modifier.align(Alignment.TopEnd).width(min(PANEL_WIDTH, room)).fillMaxHeight(),
                        )
                        null -> Unit
                    }
                }
            }
        }
    }
}

/** The split's bar (iOS's portrait window bar): Apps, the window strip, Aa, Desktop, Settings. */
@Composable
private fun SplitBar(stream: StreamUi, client: StreamClient, controls: StreamControls) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BarButton(stringResource(R.string.apps), open = controls.panel == Panel.APPS, onClick = { controls.toggle(Panel.APPS) })
        WindowStrip(stream, client, Modifier.weight(1f), hookLights = controls.hookLights)
        TextScaleButton(stream.scale, client::setScale, hookRuler = controls.hookRuler)
        BarButton(stringResource(R.string.desktop), open = stream.active == StreamSource.Desktop, onClick = { client.select(StreamSource.Desktop) })
        BarButton(stringResource(R.string.settings), open = controls.panel == Panel.SETTINGS, onClick = { controls.toggle(Panel.SETTINGS) })
    }
}
