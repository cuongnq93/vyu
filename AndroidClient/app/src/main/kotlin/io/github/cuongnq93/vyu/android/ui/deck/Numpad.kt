package io.github.cuongnq93.vyu.android.ui.deck

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.ui.Glyph
import io.github.cuongnq93.vyu.android.ui.theme.DeckType
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.KeyShape
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.deckText
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import kotlin.math.roundToInt

private val KEY_HEIGHT = 64.dp
private val KEY_GAP = 8.dp
private val BAR_ROW = 40.dp
private val MAX_WIDTH = 480.dp
private const val ROWS = 4

/**
 * The pairing deck (design/android/components/Numpad.md): the Vyu bar's place holds "Scan QR code"
 * and "Cancel" side by side, below it 1–9, ⌫, 0, ⏎ in a 3 × 4 grid of 64 dp keys, at most 480 dp wide and
 * centred, 16 dp from the screen's sides and 12 dp below the fold. It fills the deck region it is given;
 * keys shrink only when that region is too short for 64 dp ones. [onScan] null: scanning is not built
 * yet and its button is dimmed and deaf. [keyHaptics]: the digit keys' KEY haptic ("Haptics when typing").
 * [enabled] false: the keys are dimmed and deaf (the card is still asking the Mac). Where the keys are
 * in window pixels goes to the log once placed ("numpad: keys 1@x,y …") for the tools that tap them.
 */
@Composable
fun Numpad(
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onSubmit: () -> Unit,
    onScan: (() -> Unit)?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    keyHaptics: Boolean = true,
    enabled: Boolean = true,
) {
    val centers = remember { mutableStateMapOf<String, Pair<Int, Int>>() }
    val wanted = 14
    LaunchedEffect(centers.size) {
        if (centers.size == wanted) {
            val ids = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "del", "0", "ret", "scan", "cancel")
            Log.i(TAG, "numpad: keys " + ids.joinToString(" ") { id -> centers.getValue(id).let { "$id@${it.first},${it.second}" } })
        }
    }
    fun track(id: String) = Modifier.onGloballyPositioned { c ->
        val b = c.boundsInWindow()
        if (!b.center.isUnspecified) centers[id] = b.center.x.roundToInt() to b.center.y.roundToInt()
    }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val top = StreamLayout.FOLD_CLEAR.dp
        val bottom = DeckGeometry.MARGIN.dp
        val room = maxHeight - top - bottom - BAR_ROW - KEY_GAP
        val keyHeight = ((room - KEY_GAP * (ROWS - 1)) / ROWS).coerceIn(40.dp, KEY_HEIGHT)
        Column(
            Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(top = top, start = DeckGeometry.MARGIN.dp, end = DeckGeometry.MARGIN.dp),
            verticalArrangement = Arrangement.spacedBy(KEY_GAP),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                Box(Modifier.weight(1f).then(track("scan"))) {
                    DeckBarButton(
                        null, stringResource(R.string.pair_scan), stringResource(R.string.pair_scan),
                        dim = onScan == null, onClick = { onScan?.invoke() }, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(Modifier.weight(1f).then(track("cancel"))) {
                    DeckBarButton(null, stringResource(R.string.cancel), stringResource(R.string.cancel), onClick = onCancel, modifier = Modifier.fillMaxWidth())
                }
            }
            val rows: List<List<String>> = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("del", "0", "ret"))
            for (row in rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                    for (id in row) {
                        val key = when (id) {
                            "del" -> NumKey(glyph = R.drawable.glyph_key_delete, description = stringResource(R.string.numpad_delete))
                            "ret" -> NumKey(glyph = R.drawable.glyph_key_return, description = stringResource(R.string.numpad_submit))
                            else -> NumKey(digit = id[0], description = id)
                        }
                        NumpadKey(
                            key, keyHeight, enabled, keyHaptics,
                            onPress = {
                                when (id) {
                                    "del" -> onDelete()
                                    "ret" -> onSubmit()
                                    else -> onDigit(id[0])
                                }
                            },
                            modifier = Modifier.weight(1f).then(track(id)),
                        )
                    }
                }
            }
        }
    }
}

private class NumKey(val digit: Char? = null, @DrawableRes val glyph: Int? = null, val description: String)

@Composable
private fun NumpadKey(key: NumKey, height: Dp, enabled: Boolean, haptics: Boolean, onPress: () -> Unit, modifier: Modifier) {
    val deck = LocalDeckColors.current
    val view = LocalView.current
    Box(
        modifier.height(height).alpha(if (enabled) 1f else 0.38f)
            .background(deck.deckKey, KeyShape).border(1.dp, deck.deckKeyEdge, KeyShape)
            .semantics { contentDescription = key.description; if (!enabled) disabled() }
            .then(
                if (enabled) Modifier.clickable(role = Role.Button) {
                    if (haptics) view.haptic(Haptic.KEY)
                    onPress()
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (key.digit != null) Text(key.digit.toString(), color = deck.deckKeyLabel, style = deckText(DeckType.numpadDigit))
        key.glyph?.let { Glyph(it, deck.deckKeyLabel, 24.dp) }
    }
}
