package app.sill.android.ui

import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.TAG
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.android.video.HevcDecoder
import app.sill.protocol.layout.LayoutRect
import app.sill.protocol.layout.PhonePortraitLayout
import app.sill.protocol.model.StreamSource
import kotlin.math.roundToInt

/**
 * A phone held upright (spec §11, iOS's phone arrangement): every rectangle is
 * PhonePortraitLayout's, from this screen's size alone (the window less its top inset), so nothing
 * moves when the streamed window changes shape or the soft keyboard comes up: it covers the
 * trackpad, and row 1's Keyboard button stays above it. The picture in a fixed 16:10 pane at the
 * top, touched directly as in landscape; row 1 (Apps, Aa, Keyboard, Desktop, Settings); the window
 * strip; six keys; the trackpad. The drawer and the Settings panel hang under row 1 and span it; row
 * 1 stays live while they are open, as the landscape bar does, the strip steps aside, and a tap
 * anywhere else closes them and never reaches the Mac.
 */
@Composable
internal fun PhonePortraitScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, controls: StreamControls) {
    val density = LocalDensity.current.density
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .onGloballyPositioned { origin = it.positionInWindow() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        val layout = remember(maxWidth, maxHeight) { PhonePortraitLayout(maxWidth.value, maxHeight.value) }
        LaunchedEffect(layout, origin) { logPhone(layout, origin, density) }
        fun button(which: PhonePortraitLayout.Button) = Modifier.at(layout.buttons[which.ordinal])

        // In reading order, which is also top to bottom: the picture, row 1, the strip, the keys, the trackpad.
        Picture(stream, client, decoder, controls.onPane, Modifier.at(layout.picture))
        BarButton(
            stringResource(R.string.apps), open = controls.panel == Panel.APPS, onClick = { controls.toggle(Panel.APPS) },
            modifier = button(PhonePortraitLayout.Button.APPS),
        )
        TextScaleButton(
            stream.scale, client::setScale, button(PhonePortraitLayout.Button.TEXT_SIZE),
            hookRuler = controls.hookRuler,
        )
        BarButton(
            stringResource(R.string.keyboard), open = controls.keyboardShown, onClick = controls.toggleKeyboard,
            modifier = button(PhonePortraitLayout.Button.KEYBOARD),
        )
        BarButton(
            stringResource(R.string.desktop), open = stream.active == StreamSource.Desktop, onClick = { client.select(StreamSource.Desktop) },
            modifier = button(PhonePortraitLayout.Button.DESKTOP),
        )
        BarButton(
            stringResource(R.string.settings), open = controls.panel == Panel.SETTINGS, onClick = { controls.toggle(Panel.SETTINGS) },
            modifier = button(PhonePortraitLayout.Button.SETTINGS),
        )
        // The drawer and the panel cover the strip but for its ends: it goes while either is open.
        if (controls.panel == null) {
            WindowStrip(stream, client, Modifier.at(layout.strip), hookLights = controls.hookLights, compact = true)
        }
        KeyRow(
            set = KeyRowSet.PHONE, modifiers = controls.modifiers, onModifiers = controls.setModifiers,
            keyboardShown = controls.keyboardShown, onKeyboard = controls.toggleKeyboard,
            send = client::sendInput, modifier = Modifier.at(layout.keys),
        )
        Trackpad(
            client, verticalSpanPx = layout.trackpadSpan * density, latched = { controls.deck.chordModifiers() },
            onLatchSpent = controls.spendModifiers, modifier = Modifier.at(layout.trackpad),
        )
        if (controls.panel != null) {
            for (r in layout.dim) PanelScrim(Modifier.at(r)) { controls.openPanel(null) }
        }
        when (controls.panel) {
            Panel.APPS -> AppDrawer(stream, client, onClose = { controls.openPanel(null) }, Modifier.at(layout.panel))
            Panel.SETTINGS -> SettingsPanel(stream, client, onClose = { controls.openPanel(null) }, Modifier.at(layout.panel))
            null -> Unit
        }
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
