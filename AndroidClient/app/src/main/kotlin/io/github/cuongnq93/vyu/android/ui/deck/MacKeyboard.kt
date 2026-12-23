package io.github.cuongnq93.vyu.android.ui.deck

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.protocol.input.DeckKeys
import io.github.cuongnq93.vyu.protocol.input.KeyKind
import io.github.cuongnq93.vyu.protocol.input.MacKey
import io.github.cuongnq93.vyu.protocol.input.ModState
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.KeyPlacement
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect

/** One drawn key: a place's key (a stacked ▲ ▼ place makes two) and where it is, in dp. A split book's space bar is two cells of one key. */
private class Cell(val key: MacKey, val rect: LayoutRect)

private fun cells(placements: List<List<KeyPlacement>>): List<Cell> = placements.flatten().flatMap { p ->
    val keys = p.slot.keys
    if (keys.size == 1) {
        listOf(Cell(keys[0], p.rect))
    } else {
        val h = (p.rect.height - DeckGeometry.KEY_GAP) / 2
        listOf(
            Cell(keys[0], LayoutRect(p.rect.left, p.rect.top, p.rect.width, h)),
            Cell(keys[1], LayoutRect(p.rect.left, p.rect.top + h + DeckGeometry.KEY_GAP, p.rect.width, h)),
        )
    }
}

/** Every drawn key's id and rect in dp from the placements' origin, a stacked place as its two halves: for the logs the touch tools read. */
internal fun keyRects(placements: List<List<KeyPlacement>>): List<Pair<String, LayoutRect>> = cells(placements).map { it.key.id to it.rect }

/**
 * The deck's Mac keyboard (design/android/components/Keyboard.md): [placements] drawn from their own
 * origin, every finger taken at once by one pointer handler (a pointer keeps the key it went down on,
 * as on a real keyboard, and is tracked by pointer id, not by key: a split book's space bar is two
 * cells of one key). [enabled] false: dimmed and deaf (the deck with no session).
 */
@Composable
fun MacKeyboardView(
    placements: List<List<KeyPlacement>>,
    deck: DeckKeys,
    latch: ModifierLatch,
    capsOn: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val all = remember(placements) { cells(placements) }
    val pressed = remember { mutableStateMapOf<Int, Boolean>() }
    val density = LocalDensity.current
    DisposableEffect(enabled) {
        onDispose {
            deck.releaseAll()
            pressed.clear()
        }
    }
    val touch = if (!enabled) Modifier else Modifier.pointerInput(all, density) {
        // Pointer id -> the cell it went down on; it keeps that key wherever it slides.
        val owners = HashMap<Long, Int>()
        val scale = density.density
        // A new set of cells (a rotation, a posture) drops every finger the old one held.
        deck.releaseAll()
        pressed.clear()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                for (change in event.changes) {
                    val id = change.id.value
                    val owned = owners[id]
                    if (change.changedToDown()) {
                        val x = change.position.x / scale
                        val y = change.position.y / scale
                        val hit = all.indexOfFirst { x >= it.rect.left && x < it.rect.right && y >= it.rect.top && y < it.rect.bottom }
                        if (hit >= 0) {
                            owners[id] = hit
                            pressed[hit] = true
                            deck.down(all[hit].key)
                            change.consume()
                        }
                    } else if (owned != null) {
                        if (change.changedToUp() || !change.pressed) {
                            owners.remove(id)
                            pressed.remove(owned)
                            deck.up(all[owned].key)
                        }
                        change.consume()
                    }
                }
            }
        }
    }
    Box(modifier.systemGestureExclusion().alpha(if (enabled) 1f else 0.38f).then(touch)) {
        val unspoken = stringResource(R.string.key_state_off)
        val on = stringResource(R.string.key_state_on)
        val latchedWord = stringResource(R.string.key_state_latched)
        val lockedWord = stringResource(R.string.key_state_locked)
        for ((i, c) in all.withIndex()) {
            val mod = if (c.key.kind == KeyKind.MODIFIER) latch.state(c.key.modifier) else ModState.OFF
            val state = when {
                c.key.kind == KeyKind.CAPS_LOCK -> if (capsOn) on else unspoken
                mod == ModState.LATCHED -> latchedWord
                mod == ModState.LOCKED -> lockedWord
                else -> null
            }
            KeyFace(
                c.key, pressed[i] == true, mod, capsOn,
                Modifier.absoluteOffset(c.rect.left.dp, c.rect.top.dp).size(c.rect.width.dp, c.rect.height.dp)
                    .clearAndSetSemantics {
                        contentDescription = c.key.spoken
                        if (state != null) stateDescription = state
                        role = Role.Button
                        if (enabled) {
                            onClick {
                                deck.down(c.key)
                                deck.up(c.key)
                                true
                            }
                        } else {
                            disabled()
                        }
                    },
            )
        }
    }
}
