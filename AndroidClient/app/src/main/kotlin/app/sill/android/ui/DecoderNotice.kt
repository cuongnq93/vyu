package app.sill.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sill.android.R
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.android.video.HevcDecoder
import app.sill.protocol.model.HostSettingsChange

private val CARD = Color(0xFF16181C)
private val TEXT = Color(0xFFEEF0F3)
private val MUTED = Color(0xFFA4ABB5)

/**
 * Over the picture when no decoder on this device starts the size the Mac sends (HevcDecoder.failure;
 * a live run found the Nokia 5.4 refusing a 3600×2338 Retina Desktop). While the Mac streams at
 * Retina, a button asks it for Standard, half as wide and half as tall; at Standard, or before the
 * Mac's settings are known, words say what else to do. Android only: every iPad decodes what the Mac
 * sends. A tap on the card stops at it, never reaching the Mac under it.
 */
@Composable
fun DecoderNotice(decoder: HevcDecoder, stream: StreamUi, client: StreamClient, modifier: Modifier = Modifier) {
    val failure by decoder.failure.collectAsStateWithLifecycle()
    val size = failure ?: return
    val scale = stream.settings.displayed?.captureScale
    PanelColors {
        Column(
            modifier.padding(24.dp).widthIn(max = 360.dp).clip(RoundedCornerShape(16.dp)).background(CARD)
                .pointerInput(Unit) {}
                .padding(16.dp),
        ) {
            Text(stringResource(R.string.decoder_cannot_show, size.width, size.height), color = TEXT, style = MaterialTheme.typography.bodyLarge)
            when {
                scale == 2.0 -> Button(
                    onClick = { client.changeSettings(HostSettingsChange(captureScale = 1.0)) },
                    modifier = Modifier.padding(top = 12.dp),
                ) { Text(stringResource(R.string.decoder_use_standard)) }
                // Already Standard: only a smaller window helps.
                scale != null -> Hint(stringResource(R.string.decoder_pick_smaller))
                else -> Hint(stringResource(R.string.decoder_pick_smaller_or_standard))
            }
        }
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, color = MUTED, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
