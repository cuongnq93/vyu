package io.github.cuongnq93.vyu.protocol.design

/** A colour token's value in each theme, ARGB (design/android/tokens.md). */
data class Tone(val light: Long, val dark: Long) {
    fun of(dark: Boolean): Long = if (dark) this.dark else light
}

/**
 * Every colour token of the Design System "Vyu Android" (design/android/tokens.md): the Material 3
 * roles of the frame screens, then the deck's and the stream screen's own. Light is "Silver", dark is
 * "Graphite"; Android's dynamic colour is off. The app builds its ColorScheme and DeckColors from
 * these (ui/theme), and PaletteTest checks the contrast the design promises.
 */
object Palette {
    // Material 3 roles.
    val primary = Tone(0xFF006A66, 0xFF80D5CF)
    val onPrimary = Tone(0xFFFFFFFF, 0xFF003735)
    val primaryContainer = Tone(0xFF9CF2EB, 0xFF00504C)
    val onPrimaryContainer = Tone(0xFF00504C, 0xFF9CF2EB)
    val secondary = Tone(0xFF4A6361, 0xFFB0CCC9)
    val onSecondary = Tone(0xFFFFFFFF, 0xFF1C3533)
    val secondaryContainer = Tone(0xFFCCE8E5, 0xFF324B49)
    val onSecondaryContainer = Tone(0xFF324B49, 0xFFCCE8E5)
    val tertiary = Tone(0xFF7C5800, 0xFFF0BE50)
    val onTertiary = Tone(0xFFFFFFFF, 0xFF412D00)
    val tertiaryContainer = Tone(0xFFFFDEA6, 0xFF5E4200)
    val onTertiaryContainer = Tone(0xFF5E4200, 0xFFFFDEA6)
    val error = Tone(0xFFBA1A1A, 0xFFFFB4AB)
    val onError = Tone(0xFFFFFFFF, 0xFF690005)
    val errorContainer = Tone(0xFFFFDAD6, 0xFF93000A)
    val onErrorContainer = Tone(0xFF93000A, 0xFFFFDAD6)
    val surface = Tone(0xFFF4FBF9, 0xFF0E1514)
    val surfaceDim = Tone(0xFFD5DBDA, 0xFF0E1514)
    val surfaceBright = Tone(0xFFF4FBF9, 0xFF343B3A)
    val surfaceContainerLowest = Tone(0xFFFFFFFF, 0xFF090F0F)
    val surfaceContainerLow = Tone(0xFFEEF5F3, 0xFF161D1C)
    val surfaceContainer = Tone(0xFFE9EFEE, 0xFF1A2120)
    val surfaceContainerHigh = Tone(0xFFE3EAE8, 0xFF252B2A)
    val surfaceContainerHighest = Tone(0xFFDDE4E2, 0xFF2F3635)
    val onSurface = Tone(0xFF161D1C, 0xFFDDE4E2)
    val onSurfaceVariant = Tone(0xFF3F4948, 0xFFBEC9C7)
    val outline = Tone(0xFF6F7978, 0xFF899391)
    val outlineVariant = Tone(0xFFBEC9C7, 0xFF3F4948)
    val inverseSurface = Tone(0xFF2B3231, 0xFFDDE4E2)
    val inverseOnSurface = Tone(0xFFECF2F0, 0xFF2B3231)
    val inversePrimary = Tone(0xFF80D5CF, 0xFF006A66)
    val scrim = Tone(0xFF000000, 0xFF000000)

    // The stream screen.
    val streamBg = Tone(0xFF000000, 0xFF000000)
    val streamDim = Tone(0x66000000, 0x66000000)
    val pointerFill = Tone(0xFF000000, 0xFF000000)
    val pointerStroke = Tone(0xFFFFFFFF, 0xFFFFFFFF)
    val pill = inverseSurface
    val onPill = inverseOnSurface

    // The deck.
    val deckSurface = Tone(0xFFD4D7DB, 0xFF16171A)
    val deckPalm = deckSurface
    val deckBar = Tone(0xFFC3C7CC, 0xFF0B0C0E)
    val deckKey = Tone(0xFFFBFBFC, 0xFF2B2D31)
    val deckKeyPressed = Tone(0xFFE1E4E8, 0xFF3A3D42)
    val deckKeyLabel = Tone(0xFF1C1E21, 0xFFECEEF1)
    val deckKeyLabelMuted = Tone(0xFF5B6067, 0xFFA3A8B0)
    val deckKeyEdge = Tone(0xFF63686F, 0xFF6A6F77)
    val deckModLatched = primary
    val onDeckModLatched = onPrimary
    val deckLedOn = Tone(0xFF13864A, 0xFF4CD889)
    val keyRestShadow = Tone(0x2E000000, 0xB3000000)
    val keyPressedShadow = Tone(0x33000000, 0x80000000)
    val deckLedOff = Tone(0xFFC6CACE, 0xFF45484E)
    val deckTrackpad = Tone(0xFFE4E6E9, 0xFF202226)
    val deckTrackpadEdge = Tone(0xFF6B7077, 0xFF6A6F77)
    val thumbActive = primary

    // macOS's three window buttons, for those buttons alone.
    val windowClose = Tone(0xFFFF5F57, 0xFFFF5F57)
    val onWindowClose = Tone(0xFF4D0000, 0xFF4D0000)
    val windowMinimize = Tone(0xFFFEBC2E, 0xFFFEBC2E)
    val onWindowMinimize = Tone(0xFF7A4500, 0xFF7A4500)
    val windowZoom = Tone(0xFF28C840, 0xFF28C840)
    val onWindowZoom = Tone(0xFF00480A, 0xFF00480A)
    val windowLightEdge = Tone(0x59000000, 0x1FFFFFFF)
}
