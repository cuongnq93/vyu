package io.github.cuongnq93.vyu.android.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.MaterialTheme
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.ui.deck.keyRects
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import kotlin.math.roundToInt

/**
 * A frame screen in the laptop posture (design/android/components/LaptopLayout.md): [top] on `surface`
 * down to the band above the fold, nothing in the band, [bottom] on `deck-surface` from the fold's
 * lower edge, with the [DeckGeometry] of that region. The regions come from [StreamLayout.split], so
 * nothing touchable is within 12 dp of the fold. [keysShown]: [bottom] draws the keys, and where they
 * are in window pixels goes to the log, as the stream's deck does ("deck: keys …"), for the tools that tap them.
 */
@Composable
fun LaptopFrame(
    fold: StreamLayout.Laptop,
    top: @Composable () -> Unit,
    bottom: @Composable (DeckGeometry) -> Unit,
    keysShown: Boolean = false,
) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = AbsoluteAlignment.TopLeft) {
        val width = maxWidth.value
        val height = maxHeight.value
        val split = StreamLayout.split(fold, height)
        val deckHeight = height - split.deckTopDp
        val geometry = remember(width, deckHeight) { DeckGeometry(width, deckHeight) }
        var origin by remember { mutableStateOf(Offset.Unspecified) }
        Box(Modifier.at(LayoutRect(0f, 0f, width, split.pictureBottomDp))) { top() }
        Box(
            Modifier.at(LayoutRect(0f, split.deckTopDp, width, deckHeight)).background(LocalDeckColors.current.deckSurface)
                .onGloballyPositioned { origin = it.positionInWindow() },
        ) {
            // The palm rests and the gaps are the surface, first so the parts sit over it: a touch there stops here.
            Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
            bottom(geometry)
        }
        LaunchedEffect(keysShown, geometry, origin) {
            if (!keysShown || origin.isUnspecified) return@LaunchedEffect
            val d = density.density
            fun x(dp: Float) = (origin.x + dp * d).roundToInt()
            fun y(dp: Float) = (origin.y + dp * d).roundToInt()
            Log.i(TAG, "deck: keys " + keyRects(geometry.placements).joinToString(" ") { (id, r) -> "$id@${x(r.left + r.width / 2)},${y(r.top + r.height / 2)}" })
        }
    }
}
