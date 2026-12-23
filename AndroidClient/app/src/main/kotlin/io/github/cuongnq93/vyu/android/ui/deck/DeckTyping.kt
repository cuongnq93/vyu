package io.github.cuongnq93.vyu.android.ui.deck

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cuongnq93.vyu.android.input.MainScheduler
import io.github.cuongnq93.vyu.android.session.DevicePrefs
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.protocol.input.DeckFeedback
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.ui.at
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.protocol.input.DeckKeys
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.layout.KeyPlacement
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect

/** The Vyu bar's place with esc and Done, and the Mac keyboard below it; no trackpad. */
@Composable
internal fun DeckTyping(geometry: DeckGeometry, deck: DeckKeys, latch: ModifierLatch, capsOn: Boolean, onDone: () -> Unit) {
    val colors = LocalDeckColors.current
    Row(
        Modifier.at(geometry.bar).background(colors.deckBar, RoundedCornerShape(8.dp)).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EscKey(onClick = { deck.escape() })
        Spacer(Modifier.weight(1f))
        DeckBarButton(null, stringResource(R.string.done), stringResource(R.string.done), onClick = onDone)
    }
    // The keys' own region only, as Deck does: the placements move up to this region's own origin.
    val keysTop = geometry.keys.top
    val local = remember(geometry) {
        geometry.placements.map { row -> row.map { KeyPlacement(it.slot, LayoutRect(it.rect.left, it.rect.top - keysTop, it.rect.width, it.rect.height)) } }
    }
    Box(Modifier.at(LayoutRect(0f, keysTop, geometry.width, geometry.keys.height))) {
        MacKeyboardView(local, deck, latch, capsOn, enabled = true, Modifier.fillMaxSize())
    }
}

/** A deck's keys for a screen with no session: its haptics follow "Haptics when typing", made once. */
@Composable
internal fun rememberDeckKeys(prefs: DevicePrefs): DeckKeys {
    val view = LocalView.current
    val hapticsTyping by prefs.hapticsTyping.collectAsStateWithLifecycle()
    val typingHaptics by rememberUpdatedState(hapticsTyping)
    return remember {
        DeckKeys(MainScheduler, SystemClock::uptimeMillis) { f ->
            when (f) {
                DeckFeedback.KEY -> if (typingHaptics) view.haptic(Haptic.KEY)
                DeckFeedback.LATCH -> view.haptic(Haptic.LATCH)
                DeckFeedback.UNLATCH -> view.haptic(Haptic.UNLATCH)
            }
        }
    }
}
