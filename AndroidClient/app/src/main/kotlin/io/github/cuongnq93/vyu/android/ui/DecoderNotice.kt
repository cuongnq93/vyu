package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange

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
    Surface(
        modifier.padding(24.dp).widthIn(max = 360.dp)
            // A tap on the card stops here, never reaching the Mac under it.
            .pointerInput(Unit) {},
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.decoder_cannot_show, size.width, size.height), style = MaterialTheme.typography.bodyLarge)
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
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
