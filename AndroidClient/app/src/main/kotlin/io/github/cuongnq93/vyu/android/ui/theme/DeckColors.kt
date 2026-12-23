package io.github.cuongnq93.vyu.android.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.cuongnq93.vyu.protocol.design.Palette

/** Colours Material 3 has no role for: the deck's keys and trackpad, the stream screen, the window buttons. */
@Immutable
data class DeckColors(
    val deckSurface: Color,
    val deckPalm: Color,
    val deckBar: Color,
    val deckKey: Color,
    val deckKeyPressed: Color,
    val deckKeyLabel: Color,
    val deckKeyLabelMuted: Color,
    /** Text on the stream screen's black (the book's hint), in both themes. */
    val onStreamMuted: Color,
    val deckKeyEdge: Color,
    val deckModLatched: Color,
    val onDeckModLatched: Color,
    val deckLedOn: Color,
    val deckLedOff: Color,
    val keyRestShadow: Color,
    val keyPressedShadow: Color,
    val deckTrackpad: Color,
    val deckTrackpadEdge: Color,
    val thumbActive: Color,
    val streamBg: Color,
    val streamDim: Color,
    val pill: Color,
    val onPill: Color,
    val pointerFill: Color,
    val pointerStroke: Color,
    val windowClose: Color,
    val onWindowClose: Color,
    val windowMinimize: Color,
    val onWindowMinimize: Color,
    val windowZoom: Color,
    val onWindowZoom: Color,
    val windowLightEdge: Color,
)

fun deckColors(dark: Boolean) = DeckColors(
        deckSurface = Color(Palette.deckSurface.of(dark)),
        deckPalm = Color(Palette.deckPalm.of(dark)),
        deckBar = Color(Palette.deckBar.of(dark)),
        deckKey = Color(Palette.deckKey.of(dark)),
        deckKeyPressed = Color(Palette.deckKeyPressed.of(dark)),
        deckKeyLabel = Color(Palette.deckKeyLabel.of(dark)),
        deckKeyLabelMuted = Color(Palette.deckKeyLabelMuted.of(dark)),
        onStreamMuted = Color(Palette.deckKeyLabelMuted.dark),
        deckKeyEdge = Color(Palette.deckKeyEdge.of(dark)),
        deckModLatched = Color(Palette.deckModLatched.of(dark)),
        onDeckModLatched = Color(Palette.onDeckModLatched.of(dark)),
        deckLedOn = Color(Palette.deckLedOn.of(dark)),
        deckLedOff = Color(Palette.deckLedOff.of(dark)),
        keyRestShadow = Color(Palette.keyRestShadow.of(dark)),
        keyPressedShadow = Color(Palette.keyPressedShadow.of(dark)),
        deckTrackpad = Color(Palette.deckTrackpad.of(dark)),
        deckTrackpadEdge = Color(Palette.deckTrackpadEdge.of(dark)),
        thumbActive = Color(Palette.thumbActive.of(dark)),
        streamBg = Color(Palette.streamBg.of(dark)),
        streamDim = Color(Palette.streamDim.of(dark)),
        pill = Color(Palette.pill.of(dark)),
        onPill = Color(Palette.onPill.of(dark)),
        pointerFill = Color(Palette.pointerFill.of(dark)),
        pointerStroke = Color(Palette.pointerStroke.of(dark)),
        windowClose = Color(Palette.windowClose.of(dark)),
        onWindowClose = Color(Palette.onWindowClose.of(dark)),
        windowMinimize = Color(Palette.windowMinimize.of(dark)),
        onWindowMinimize = Color(Palette.onWindowMinimize.of(dark)),
        windowZoom = Color(Palette.windowZoom.of(dark)),
        onWindowZoom = Color(Palette.onWindowZoom.of(dark)),
        windowLightEdge = Color(Palette.windowLightEdge.of(dark)),
)

val LocalDeckColors = staticCompositionLocalOf { deckColors(dark = true) }
