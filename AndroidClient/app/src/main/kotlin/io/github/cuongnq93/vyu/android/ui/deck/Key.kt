package io.github.cuongnq93.vyu.android.ui.deck

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.ui.Glyph
import io.github.cuongnq93.vyu.android.ui.theme.DeckType
import io.github.cuongnq93.vyu.android.ui.theme.KeyShape
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.deckText
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import io.github.cuongnq93.vyu.protocol.input.KeyGlyph
import io.github.cuongnq93.vyu.protocol.input.KeyKind
import io.github.cuongnq93.vyu.protocol.input.MacKey
import io.github.cuongnq93.vyu.protocol.input.ModState

@DrawableRes
fun KeyGlyph.drawable(): Int = when (this) {
    KeyGlyph.COMMAND -> R.drawable.glyph_key_command
    KeyGlyph.OPTION -> R.drawable.glyph_key_option
    KeyGlyph.CONTROL -> R.drawable.glyph_key_control
    KeyGlyph.SHIFT -> R.drawable.glyph_key_shift
    KeyGlyph.CAPS_LOCK -> R.drawable.glyph_key_capslock
    KeyGlyph.DELETE -> R.drawable.glyph_key_delete
    KeyGlyph.RETURN -> R.drawable.glyph_key_return
    KeyGlyph.TAB -> R.drawable.glyph_key_tab
    KeyGlyph.ESCAPE -> R.drawable.glyph_key_escape
    KeyGlyph.GLOBE -> R.drawable.glyph_key_globe
    KeyGlyph.ARROW_LEFT -> R.drawable.glyph_key_arrow_left
    KeyGlyph.ARROW_UP -> R.drawable.glyph_key_arrow_up
    KeyGlyph.ARROW_DOWN -> R.drawable.glyph_key_arrow_down
    KeyGlyph.ARROW_RIGHT -> R.drawable.glyph_key_arrow_right
}

/**
 * One key of the Mac keyboard at the size its Modifier gives it (design/android/components/Key.md,
 * ModifierKey.md; numbers from preview.css .sl-key*). No semantics: MacKeyboardView names each key.
 * [mod] is the latch state of a modifier key (OFF for any other); [capsOn] lights caps lock's LED.
 * [compact]: a SPECIAL or MODIFIER key in a narrow cell (the cover's key row, 57 dp at 411 dp wide,
 * where "control" and "command" at key-word size clip): the symbol centred over a [shortWord]
 * ("ctrl", "cmd") instead of the symbol at a corner and the full word at the other.
 */
@Composable
fun KeyFace(key: MacKey, pressed: Boolean, mod: ModState, capsOn: Boolean, modifier: Modifier = Modifier, compact: Boolean = false, shortWord: String? = null) {
    val deck = LocalDeckColors.current
    val reduce = rememberReduceMotion()
    val latched = mod != ModState.OFF
    val restColor = if (latched) deck.deckModLatched else deck.deckKey
    // Down at once, back in duration-key-up.
    val face by animateColorAsState(
        if (pressed && !latched) deck.deckKeyPressed else restColor,
        if (pressed && !latched) snap() else vyuTween(VyuMotion.KEY_UP, VyuMotion.Standard, reduce),
        label = "key",
    )
    val label = if (latched) deck.onDeckModLatched else deck.deckKeyLabel
    val word = if (latched) deck.onDeckModLatched else deck.deckKeyLabelMuted
    val edge = if (latched) deck.deckModLatched else deck.deckKeyEdge
    val strip = deck.keyPressedShadow
    val rest = deck.keyRestShadow
    // Corners do not follow the reading direction: a key's symbol is on its outer side whichever way the text runs.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier
                .drawBehind {
                    if (!pressed) {
                        drawRoundRect(rest, Offset(0f, 1.dp.toPx()), size, CornerRadius(6.dp.toPx()))
                    }
                }
                .clip(KeyShape)
                .background(face)
                .border(1.dp, edge, KeyShape)
                .drawWithContent {
                    drawContent()
                    if (pressed) drawRect(strip, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), 1.dp.toPx()))
                },
        ) {
            when (key.kind) {
                KeyKind.LETTER -> Text(key.label, Modifier.align(Alignment.Center), color = label, style = deckText(DeckType.keyLetter))
                KeyKind.LEGEND -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(key.upper.orEmpty(), color = word.takeUnless { latched } ?: label, style = deckText(DeckType.keyLegend), textAlign = TextAlign.Center)
                    Text(key.label, color = label, style = deckText(DeckType.keyLegend), textAlign = TextAlign.Center)
                }
                KeyKind.SPECIAL, KeyKind.MODIFIER, KeyKind.CAPS_LOCK -> if (compact) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        key.glyph?.let { g -> Glyph(g.drawable(), label, 16.dp) }
                        Text(shortWord ?: key.label, color = word, style = deckText(DeckType.keyWord), maxLines = 1, softWrap = false)
                    }
                    if (mod == ModState.LOCKED) {
                        Box(Modifier.align(Alignment.TopCenter).absolutePadding(top = 3.dp).size(12.dp, 2.dp).background(deck.onDeckModLatched, RoundedCornerShape(1.dp)))
                    }
                } else {
                    key.glyph?.let { g ->
                        Glyph(
                            g.drawable(), label, 14.dp,
                            modifier = Modifier.align(if (key.right) Alignment.TopStart else Alignment.TopEnd)
                                .absolutePadding(left = if (key.right) 6.dp else 0.dp, right = if (key.right) 0.dp else 6.dp, top = 4.dp),
                        )
                    }
                    Text(
                        key.label, color = word, style = deckText(DeckType.keyWord), maxLines = 1, softWrap = false,
                        modifier = Modifier.align(if (key.right) Alignment.BottomEnd else Alignment.BottomStart)
                            .absolutePadding(left = if (key.right) 0.dp else 5.dp, right = if (key.right) 5.dp else 0.dp, bottom = 3.dp),
                    )
                    if (key.kind == KeyKind.CAPS_LOCK) {
                        Box(
                            Modifier.align(Alignment.TopStart).absoluteOffset(6.dp, 5.dp).size(4.dp)
                                .background(if (capsOn) deck.deckLedOn else deck.deckLedOff, RoundedCornerShape(4.dp)),
                        )
                    }
                    if (mod == ModState.LOCKED) {
                        Box(
                            Modifier.align(if (key.right) Alignment.TopEnd else Alignment.TopStart)
                                .absolutePadding(left = if (key.right) 0.dp else 6.dp, right = if (key.right) 6.dp else 0.dp, top = 6.dp)
                                .size(12.dp, 2.dp).background(deck.onDeckModLatched, RoundedCornerShape(1.dp)),
                        )
                    }
                }
                KeyKind.FN -> {
                    Text(
                        key.label, color = label, style = deckText(DeckType.keyFn),
                        modifier = Modifier.align(Alignment.TopEnd).absolutePadding(right = 6.dp, top = 2.dp),
                    )
                    key.glyph?.let { g ->
                        Glyph(g.drawable(), word, 14.dp, modifier = Modifier.align(Alignment.BottomStart).absolutePadding(left = 5.dp, bottom = 3.dp))
                    }
                }
                KeyKind.SPACE -> Unit
                KeyKind.ARROW -> key.glyph?.let { Glyph(it.drawable(), label, 14.dp, modifier = Modifier.align(Alignment.Center)) }
            }
        }
    }
}
