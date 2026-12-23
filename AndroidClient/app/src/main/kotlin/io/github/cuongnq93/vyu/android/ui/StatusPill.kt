package io.github.cuongnq93.vyu.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion

/**
 * design/android/components/StatusPill.md: the status over the picture. [text] null hides it: it
 * slides down 8 dp and fades out (PANEL_OUT) with the last words still on it; a new text while it
 * shows replaces the words in the same pill (reconnect to link line and back never stack two).
 * Enter is PANEL_IN. Both snap under "Remove animations".
 */
@Composable
fun StatusPillHost(text: String?, waiting: Boolean, modifier: Modifier = Modifier) {
    val reduce = rememberReduceMotion()
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.roundToPx() }
    // The words an exit keeps: a plain holder (not snapshot state), set in composition before it is read, so a new text shows at once.
    val held = remember { arrayOf("" to false) }
    if (text != null) held[0] = text to waiting
    val inMs = if (reduce) 0 else VyuMotion.PANEL_IN
    val outMs = if (reduce) 0 else VyuMotion.PANEL_OUT
    AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = fadeIn(tween(inMs, easing = VyuMotion.StandardDecelerate)) + slideInVertically(tween(inMs, easing = VyuMotion.StandardDecelerate)) { rise },
        exit = fadeOut(tween(outMs, easing = VyuMotion.StandardAccelerate)) + slideOutVertically(tween(outMs, easing = VyuMotion.StandardAccelerate)) { rise },
    ) {
        StatusPill(held[0].first, held[0].second)
    }
}

/** The pill itself, no motion of its own: a spinner when [waiting], else a tertiary warning glyph. */
@Composable
fun StatusPill(text: String, waiting: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalDeckColors.current
    Surface(
        color = colors.pill,
        contentColor = colors.onPill,
        shape = CircleShape,
        shadowElevation = 3.dp,
        modifier = modifier.widthIn(max = 520.dp).defaultMinSize(minHeight = 36.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.padding(PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (waiting) {
                CircularProgressIndicator(Modifier.size(16.dp), color = MaterialTheme.colorScheme.inversePrimary, strokeWidth = 2.dp)
            } else {
                Glyph(R.drawable.ms_warning, MaterialTheme.colorScheme.tertiary, 18.dp)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onPill)
        }
    }
}
