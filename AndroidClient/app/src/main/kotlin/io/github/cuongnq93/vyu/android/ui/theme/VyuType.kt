package io.github.cuongnq93.vyu.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val VyuTypography = Typography(
    displayLarge = TextStyle(fontSize = 57.sp, lineHeight = 64.sp, fontWeight = FontWeight.W400, letterSpacing = -0.25.sp),
    displayMedium = TextStyle(fontSize = 45.sp, lineHeight = 52.sp, fontWeight = FontWeight.W400),
    displaySmall = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.W400),
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.W400),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.W400),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.W400),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.W400),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.W500, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W500, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.W400, letterSpacing = 0.5.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W400, letterSpacing = 0.25.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W400, letterSpacing = 0.4.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.W500, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W500, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.W500, letterSpacing = 0.5.sp),
)

/** Deck labels and numbers (design/android/compose.md); draw them through [deckText]. */
object DeckType {
    val keyLetter = TextStyle(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.W500)
    val keyLegend = TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.W500)
    val keyWord = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.W500)
    val keyFn = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W500)
    val codeDigits = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.W500, letterSpacing = 0.08.em, fontFeatureSettings = "tnum")
    val numpadDigit = TextStyle(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.W400, fontFeatureSettings = "tnum")
    val stat = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.W400, letterSpacing = 0.4.sp, fontFeatureSettings = "tnum")
}

/**
 * A deck style at its own size whatever the system's font scale (design/android: the deck's labels
 * and the Vyu bar never grow; a real keyboard's keys do not), by dividing it back out.
 */
@Composable
fun deckText(style: TextStyle): TextStyle {
    val scale = LocalDensity.current.fontScale
    if (scale == 1f) return style
    return style.copy(fontSize = style.fontSize / scale, lineHeight = style.lineHeight / scale)
}
