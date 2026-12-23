package io.github.cuongnq93.vyu.android.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One of the app's glyphs (res/drawable/glyph_* and ms_*, tools/glyphs.py), tinted with the colour
 * of where it sits (design/android/README.md, "Biểu tượng"): deck-key-label on a key,
 * on-surface-variant on a frame screen. glyph_pointer keeps its own two colours: draw it with
 * Image, not this. [contentDescription] null for a glyph beside a label that says it already.
 */
@Composable
fun Glyph(@DrawableRes id: Int, tint: Color, size: Dp = 24.dp, contentDescription: String? = null, modifier: Modifier = Modifier) {
    Icon(painterResource(id), contentDescription, modifier.size(size), tint = tint)
}
