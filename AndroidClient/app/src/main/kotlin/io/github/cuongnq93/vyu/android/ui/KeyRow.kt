package io.github.cuongnq93.vyu.android.ui

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.ui.deck.KeyFace
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.protocol.input.HidCharacters
import io.github.cuongnq93.vyu.protocol.input.KeyGlyph
import io.github.cuongnq93.vyu.protocol.input.KeyKind
import io.github.cuongnq93.vyu.protocol.input.LatchedKeys
import io.github.cuongnq93.vyu.protocol.input.MacKey
import io.github.cuongnq93.vyu.protocol.input.MacKeyboard
import io.github.cuongnq93.vyu.protocol.input.ModState
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect
import io.github.cuongnq93.vyu.protocol.model.InputEvent

/**
 * One cap of the cover's key row: the deck's [KeyFace] for [key], a [word] short enough for a 57 dp
 * cell ("control" would clip), and the words TalkBack reads. A modifier ([KeyKind.MODIFIER]) is
 * latched by a tap; esc and tab go down and up.
 */
private class Cap(val key: MacKey, @param:StringRes val word: Int, @param:StringRes val spoken: Int)

/** The keyboard model has no esc (the Vyu bar holds it); the row draws one as the other caps. */
private val ESC = MacKey("esc", HidCharacters.ESCAPE, KeyKind.SPECIAL, label = "esc", glyph = KeyGlyph.ESCAPE, spoken = "Escape")

/** esc, tab and the four modifiers, across the row (PhonePortraitLayout.CAP_COUNT of them). */
private val CAPS: List<Cap> = listOf(
    Cap(ESC, R.string.key_esc, R.string.key_escape_label),
    Cap(MacKeyboard.key("tab"), R.string.key_tab, R.string.key_tab_label),
    Cap(MacKeyboard.key("lcontrol"), R.string.key_ctrl, R.string.key_control_label),
    Cap(MacKeyboard.key("loption"), R.string.key_opt, R.string.key_option_label),
    Cap(MacKeyboard.key("lcommand"), R.string.key_cmd, R.string.key_command_label),
    Cap(MacKeyboard.key("lshift"), R.string.key_shift, R.string.key_shift_label),
)

/**
 * The keys a Mac needs that a soft keyboard does not offer (iOSClient/PortraitStreamScreen.swift's
 * KeyRow), in the deck's look: six [KeyFace]s placed at [caps], PhonePortraitLayout's rects, in the
 * region [row] (the caps' own rects are in the screen's dp, so each moves to the row's origin).
 * Spotlight is cmd then space on the soft keyboard (a latched ⌘ turns a typed space into ⌘Space:
 * LatchedKeys). A modifier cap latches (tap), locks (double tap) and lets go when tapped again or when
 * something uses it (a key here, a typed character, a trackpad click: [onModifiers] is the screen's
 * ModifierLatch); esc and tab go down and up carrying what is latched, and spend the latch. A tap
 * feels like a key ([Haptic.KEY]); a modifier changing state feels like a switch ([Haptic.LATCH],
 * [Haptic.UNLATCH]). [typingHaptics] off (Haptics when typing): a tap on a key feels like nothing; a latch still feels like a switch. [enabled] false (no session): dimmed by the caller, deaf and disabled for TalkBack.
 */
@Composable
fun KeyRow(
    row: LayoutRect,
    caps: List<LayoutRect>,
    modifiers: ModifierLatch,
    onModifiers: (ModifierLatch) -> Unit,
    send: (List<InputEvent>) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    typingHaptics: Boolean = true,
) {
    val view = LocalView.current
    Box(modifier, contentAlignment = AbsoluteAlignment.TopLeft) {
        for ((i, cap) in CAPS.withIndex()) {
            val r = caps[i]
            val state = if (cap.key.kind == KeyKind.MODIFIER) modifiers.state(cap.key.modifier) else ModState.OFF
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            val spoken = stringResource(cap.spoken)
            val description = when {
                cap.key.kind != KeyKind.MODIFIER -> spoken
                state == ModState.LOCKED -> stringResource(R.string.key_locked, spoken)
                state == ModState.LATCHED -> stringResource(R.string.key_latched, spoken)
                else -> stringResource(R.string.key_latch, spoken)
            }
            val activate: () -> Unit = {
                if (cap.key.kind == KeyKind.MODIFIER) {
                    val next = modifiers.tapped(cap.key.modifier, SystemClock.uptimeMillis())
                    when {
                        state == ModState.OFF && next.state(cap.key.modifier) != ModState.OFF -> view.haptic(Haptic.LATCH)
                        state != ModState.OFF && next.state(cap.key.modifier) == ModState.OFF -> view.haptic(Haptic.UNLATCH)
                        // Latched to locked: still a key's feel, which "Haptics when typing" turns off.
                        typingHaptics -> view.haptic(Haptic.KEY)
                    }
                    onModifiers(next)
                } else {
                    cap.key.usage?.let { usage ->
                        if (typingHaptics) view.haptic(Haptic.KEY)
                        send(LatchedKeys.press(usage, modifiers.active))
                        onModifiers(modifiers.spent())
                    }
                }
            }
            KeyFace(
                cap.key, pressed && enabled, state, capsOn = false,
                Modifier.absoluteOffset((r.left - row.left).dp, (r.top - row.top).dp).size(r.width.dp, r.height.dp)
                    .clearAndSetSemantics {
                        contentDescription = description
                        role = Role.Button
                        if (!enabled) disabled() else onClick {
                            activate()
                            true
                        }
                    }
                    .then(if (!enabled) Modifier else Modifier.clickable(interactionSource = source, indication = null, role = Role.Button) { activate() }),
                compact = true, shortWord = stringResource(cap.word),
            )
        }
    }
}
