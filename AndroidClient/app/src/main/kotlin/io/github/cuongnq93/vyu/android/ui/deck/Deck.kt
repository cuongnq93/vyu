package io.github.cuongnq93.vyu.android.ui.deck

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.StreamControls
import io.github.cuongnq93.vyu.android.ui.Trackpad
import io.github.cuongnq93.vyu.android.ui.at
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.KeyPlacement
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/** How far, in dp, the deck's parts start from the fold when [Deck] rises with a posture change. */
private const val RISE_DP = 24f

/**
 * The deck, a MacBook's bottom half (design/android/components/LaptopLayout.md, DeckRedline.md): the
 * Vyu bar, the Mac keyboard and the glass trackpad between the palm rests, on `deck-surface`, placed
 * by [geometry] (dp from this box's top left). The palm rests are the surface itself and take no
 * touch. With no session ([StreamUi.reconnectLine]) the keys and the trackpad are dimmed and deaf,
 * and the bar and the keys are disabled for TalkBack too. [rise]: the bar, then the keys, then the
 * trackpad come from [RISE_DP] above and fade in (motion.md, book to laptop; at once with the
 * system's animations off).
 */
@Composable
internal fun Deck(
    geometry: DeckGeometry,
    stream: StreamUi,
    client: StreamClient,
    controls: StreamControls,
    modifier: Modifier = Modifier,
    rise: Boolean = false,
) {
    val deck = LocalDeckColors.current
    val density = LocalDensity.current
    val reduce = rememberReduceMotion()
    val offline = stream.reconnectLine != null
    var origin by remember { mutableStateOf(Offset.Unspecified) }

    val animate = rise && !reduce
    val progress = remember { listOf(Animatable(if (animate) 0f else 1f), Animatable(if (animate) 0f else 1f), Animatable(if (animate) 0f else 1f)) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        for ((i, a) in progress.withIndex()) {
            scope.launch { a.animateTo(1f, vyuTween(VyuMotion.POSTURE, VyuMotion.Emphasized, false, delayMs = i * VyuMotion.POSTURE_STAGGER)) }
        }
    }
    fun Modifier.rises(i: Int): Modifier = graphicsLayer {
        val p = progress[i].value
        translationY = -RISE_DP * density.density * (1f - p)
        alpha = p
    }

    Box(
        modifier.onGloballyPositioned { origin = it.positionInWindow() },
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        // The surface, first so the parts sit over it: the palm rests and the gaps are this, and a touch there stops here.
        Box(
            Modifier.matchParentSize().background(deck.deckSurface).pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            },
        )
        Box(
            Modifier.at(geometry.bar).rises(0)
                .then(if (offline) Modifier.clearAndSetSemantics { disabled() } else Modifier),
        ) {
            VyuBar(
                stream, controls.windowOrder, controls.panel, controls.fnHeld, controls.barActions,
                hookLights = controls.hookLights, hookRuler = controls.hookRuler,
                onAppsCenter = controls.setAppsCenterPx,
            )
        }
        // The keys' own region only: a view as big as the deck would take the bar's touches (Compose hit-tests
        // a child outside its parent's bounds too), so the placements are moved up to this region's own origin.
        val keysTop = geometry.keys.top
        val local = remember(geometry.width, geometry.height) {
            geometry.placements.map { row -> row.map { KeyPlacement(it.slot, LayoutRect(it.rect.left, it.rect.top - keysTop, it.rect.width, it.rect.height)) } }
        }
        Box(Modifier.at(LayoutRect(0f, keysTop, geometry.width, geometry.keys.height)).rises(1)) {
            MacKeyboardView(local, controls.deck, controls.modifiers, controls.capsOn, enabled = !offline, Modifier.fillMaxSize())
        }
        geometry.trackpad?.let { pad ->
            Trackpad(
                client, verticalSpanPx = null, latched = { controls.deck.chordModifiers() }, onLatchSpent = controls.spendModifiers,
                modifier = Modifier.at(pad).rises(2), hint = controls.trackpadHint, onHintShown = controls.onTrackpadHintShown,
                enabled = !offline, speed = controls.pointerSpeed,
            )
        }
    }

    // Where the targets are in window pixels, once per geometry, for the tools that tap the keys.
    LaunchedEffect(geometry.width, geometry.height, origin) {
        // Not before the first layout: a zero origin would put the keys at the wrong place.
        if (origin.isUnspecified) return@LaunchedEffect
        val d = density.density
        fun x(dp: Float) = (origin.x + dp * d).roundToInt()
        fun y(dp: Float) = (origin.y + dp * d).roundToInt()
        Log.i(
            TAG,
            "deck: keys " + keyRects(geometry.placements).joinToString(" ") { (id, r) -> "$id@${x(r.left + r.width / 2)},${y(r.top + r.height / 2)}" },
        )
        geometry.trackpad?.let { t ->
            Log.i(TAG, "deck: trackpad at ${x(t.left)},${y(t.top)} ${(t.width * d).roundToInt()}x${(t.height * d).roundToInt()} px")
        }
    }
}
