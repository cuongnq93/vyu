package io.github.cuongnq93.vyu.android.ui.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.ui.Glyph
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.protocol.model.WindowCommand

/**
 * macOS's three window buttons in a card over a thumbnail (design/android/components/WindowLights.md;
 * preview.css .sl-lights): close, minimize, full screen, which the Mac presses on the window through
 * Accessibility. Each is a 48 dp target with a 20 dp circle in the button's colour and its glyph, always shown.
 */
@Composable
fun WindowLights(onLight: (WindowCommand.Action) -> Unit) {
    val deck = LocalDeckColors.current
    Row(
        Modifier.shadow(3.dp, CircleShape).background(deck.deckKey, CircleShape).border(1.dp, deck.deckKeyEdge, CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Light(stringResource(R.string.light_close), R.drawable.glyph_window_close, deck.windowClose, deck.onWindowClose, deck.windowLightEdge) { onLight(WindowCommand.Action.CLOSE) }
        Light(stringResource(R.string.light_minimize), R.drawable.glyph_window_minimize, deck.windowMinimize, deck.onWindowMinimize, deck.windowLightEdge) { onLight(WindowCommand.Action.MINIMIZE) }
        Light(stringResource(R.string.light_full_screen), R.drawable.glyph_window_zoom, deck.windowZoom, deck.onWindowZoom, deck.windowLightEdge) { onLight(WindowCommand.Action.FULL_SCREEN) }
    }
}

@Composable
private fun Light(label: String, glyph: Int, fill: Color, on: Color, edge: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(20.dp).background(fill, CircleShape).border(1.dp, edge, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Glyph(glyph, on, 14.dp)
        }
    }
}
