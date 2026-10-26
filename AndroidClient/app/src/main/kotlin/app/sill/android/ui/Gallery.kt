package app.sill.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.ui.theme.LocalDeckColors

/**
 * TEST ONLY: Sill check's sillGallery shows this instead of the connect screen, so the deck's parts
 * can be photographed without a Mac. Tasks 9 and 10 add their sections.
 */
@Composable
fun Gallery() {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GallerySection("Glyphs") { GlyphSection() }
    }
}

@Composable
private fun GallerySection(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    content()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlyphSection() {
    val deck = LocalDeckColors.current
    val onSurface = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surface)) {
            Text("on surface", style = MaterialTheme.typography.labelSmall, color = onSurface)
            GlyphGrid(onSurface)
        }
        Column(Modifier.weight(1f).background(deck.deckKey).padding(4.dp)) {
            Text("on deck key", style = MaterialTheme.typography.labelSmall, color = deck.deckKeyLabel)
            GlyphGrid(deck.deckKeyLabel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlyphGrid(tint: Color) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((id, name) in glyphs) {
            Column(Modifier.size(width = 72.dp, height = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(24.dp)) {
                    if (name == "glyph_pointer") Image(painterResource(id), null, Modifier.size(24.dp))
                    else Glyph(id, tint)
                }
                Text(name.substringAfter('_'), style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

private val glyphs = listOf(
    R.drawable.glyph_aa to "glyph_aa",
    R.drawable.glyph_desktop to "glyph_desktop",
    R.drawable.glyph_key_arrow_down to "glyph_key_arrow_down",
    R.drawable.glyph_key_arrow_left to "glyph_key_arrow_left",
    R.drawable.glyph_key_arrow_right to "glyph_key_arrow_right",
    R.drawable.glyph_key_arrow_up to "glyph_key_arrow_up",
    R.drawable.glyph_key_capslock to "glyph_key_capslock",
    R.drawable.glyph_key_command to "glyph_key_command",
    R.drawable.glyph_key_control to "glyph_key_control",
    R.drawable.glyph_key_delete to "glyph_key_delete",
    R.drawable.glyph_key_escape to "glyph_key_escape",
    R.drawable.glyph_key_globe to "glyph_key_globe",
    R.drawable.glyph_key_option to "glyph_key_option",
    R.drawable.glyph_key_return to "glyph_key_return",
    R.drawable.glyph_key_shift to "glyph_key_shift",
    R.drawable.glyph_key_tab to "glyph_key_tab",
    R.drawable.glyph_mac to "glyph_mac",
    R.drawable.glyph_pointer to "glyph_pointer",
    R.drawable.glyph_window_close to "glyph_window_close",
    R.drawable.glyph_window_minimize to "glyph_window_minimize",
    R.drawable.glyph_window_zoom to "glyph_window_zoom",
    R.drawable.ms_add to "ms_add",
    R.drawable.ms_apps to "ms_apps",
    R.drawable.ms_check to "ms_check",
    R.drawable.ms_error to "ms_error",
    R.drawable.ms_expand_more to "ms_expand_more",
    R.drawable.ms_keyboard to "ms_keyboard",
    R.drawable.ms_keyboard_hide to "ms_keyboard_hide",
    R.drawable.ms_link to "ms_link",
    R.drawable.ms_link_off to "ms_link_off",
    R.drawable.ms_public to "ms_public",
    R.drawable.ms_qr_code_scanner to "ms_qr_code_scanner",
    R.drawable.ms_search to "ms_search",
    R.drawable.ms_settings to "ms_settings",
    R.drawable.ms_system_update to "ms_system_update",
    R.drawable.ms_vpn_lock to "ms_vpn_lock",
    R.drawable.ms_warning to "ms_warning",
    R.drawable.ms_wifi to "ms_wifi",
)
