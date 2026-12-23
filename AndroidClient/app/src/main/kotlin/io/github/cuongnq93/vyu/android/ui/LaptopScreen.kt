package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.deck.Deck
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout

/** The panels' width, their gap to the picture's edges and to the fold (layout.md "Nửa trên"). */
private const val PANEL_WIDTH_DP = 360f
private const val PANEL_GAP_DP = 12f
private const val SCREEN_GAP_DP = 16f

/**
 * The laptop posture (design/android/layout.md "Laptop"): above, the picture, 16:10 on the fold's
 * band with what is left over above it (the camera's cutout), touched directly; below, the deck
 * ([Deck]). The panels hang over the top half only: Settings at the right edge, the drawer from the
 * Apps button's centre. The picture's SurfaceView is StreamScreen's, fitted into the pane reported
 * through [StreamControls.onPane]; its size is the viewport sent to the Mac (704 × 440 dp at Fold8).
 * The deck rises from the fold when this arrangement appears.
 */
@Composable
internal fun LaptopScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls, layout: StreamLayout.Laptop) {
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val width = maxWidth.value
        val height = maxHeight.value
        val split = StreamLayout.split(layout, height)
        val cutoutTop = with(density) { WindowInsets.displayCutout.getTop(density).toDp().value }
        val pane = remember(width, split.pictureBottomDp, cutoutTop) {
            val full = StreamLayout.laptopPane(width, split.pictureBottomDp)
            if (full.top >= cutoutTop || cutoutTop >= split.pictureBottomDp) {
                full
            } else {
                // The cutout cuts into the picture: what is below it is the picture's room.
                val room = StreamLayout.laptopPane(width, split.pictureBottomDp - cutoutTop)
                LayoutRect(room.left, room.top + cutoutTop, room.width, room.height)
            }
        }
        val closePanel = { controls.openPanel(null) }
        Picture(stream, client, decoder, controls.onPane, Modifier.at(pane), touch = controls.touchPicture, linkLine = controls.linkLine)

        val panelWidth = minOf(PANEL_WIDTH_DP, width - 2 * SCREEN_GAP_DP)
        val panelMax = (split.pictureBottomDp - 2 * PANEL_GAP_DP).coerceAtLeast(0f)
        val sized = Modifier.width(panelWidth.dp).heightIn(max = panelMax.dp)
        if (controls.panel != null) PanelScrim(Modifier.at(LayoutRect(0f, 0f, width, split.pictureBottomDp)), closePanel)
        PanelHost(controls.panel) { p, presence ->
            when (p) {
                Panel.SETTINGS -> SettingsPanel(
                    stream, client, controls.prefs, onClose = closePanel,
                    sized.absoluteOffset((width - panelWidth - PANEL_GAP_DP).dp, PANEL_GAP_DP.dp).panelPresence(presence, side = 1f),
                )
                Panel.APPS -> {
                    val centre = (controls.appsCenterPx - origin.x) / density.density
                    val left = (if (centre.isNaN()) width - panelWidth - PANEL_GAP_DP else centre - panelWidth / 2)
                        .coerceIn(SCREEN_GAP_DP, width - panelWidth - SCREEN_GAP_DP)
                    AppDrawer(
                        stream, client, controls.drawerQuery, controls.setDrawerQuery, controls.drawerDeckTyping, onClose = closePanel, sized.absoluteOffset(left.dp, PANEL_GAP_DP.dp).panelPresence(presence))
                }
            }
        }

        // The band between the halves holds nothing; the deck's region starts at the band's bottom.
        val deckHeight = height - split.deckTopDp
        Deck(
            remember(width, deckHeight) { DeckGeometry(width, deckHeight) }, stream, client, controls,
            Modifier.at(LayoutRect(0f, split.deckTopDp, width, deckHeight)), rise = true,
        )
    }
}
