package app.sill.android.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.ui.theme.LocalDeckColors
import app.sill.android.ui.theme.SillMotion
import app.sill.android.ui.theme.rememberReduceMotion

/**
 * design/android/components/StatusPill.md: the status over the picture, bottom centre. [waiting]: a
 * spinner (reconnecting); otherwise a warning glyph in tertiary (the link can't keep up). Slides up
 * 8 dp and fades in and out, at once under "Remove animations"; TalkBack hears it as it shows.
 */
@Composable
fun StatusPill(text: String, waiting: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.roundToPx() }
    val ease = SillMotion.StandardDecelerate
    val enterMs = if (reduce) 0 else SillMotion.PANEL_IN
    val exitMs = if (reduce) 0 else SillMotion.PANEL_OUT
    AnimatedVisibility(
        visible = true,
        modifier = modifier,
        enter = fadeIn(tween(enterMs, easing = ease)) + slideInVertically(tween(enterMs, easing = ease)) { rise },
        exit = fadeOut(tween(exitMs, easing = SillMotion.StandardAccelerate)) + slideOutVertically(tween(exitMs, easing = SillMotion.StandardAccelerate)) { rise },
    ) {
        Surface(
            color = colors.pill,
            contentColor = colors.onPill,
            shape = CircleShape,
            shadowElevation = 3.dp,
            modifier = Modifier.widthIn(max = 520.dp).defaultMinSize(minHeight = 36.dp).semantics { liveRegion = LiveRegionMode.Polite },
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
}
