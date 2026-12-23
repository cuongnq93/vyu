package io.github.cuongnq93.vyu.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Vyu's theme (design/android): the brand palette, never the wallpaper's (dynamic colour is off),
 * light (Silver) or dark (Graphite) as the system says; the frame screens' Material 3 scheme, type
 * and shapes, and the deck's own colours in LocalDeckColors. [dark]: TEST ONLY vyuTheme forces one.
 */
@Composable
fun VyuTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDeckColors provides deckColors(dark)) {
        MaterialTheme(colorScheme = vyuColorScheme(dark), typography = VyuTypography, shapes = VyuShapes, content = content)
    }
}
