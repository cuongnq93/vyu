package app.sill.android.ui

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sill.android.R
import app.sill.protocol.input.HidCharacters
import app.sill.protocol.input.LatchedKeys
import app.sill.protocol.input.ModState
import app.sill.protocol.input.ModifierLatch
import app.sill.protocol.model.InputEvent
import app.sill.protocol.model.KeyModifiers

/**
 * Which caps the key row has: [PHONE] for a phone held upright, [FULL] for the wide layouts (Halves,
 * Tabletop), [COMPACT] for those layouts narrower than 600 dp (a flip-style inner display), where
 * FULL's eleven caps would cut their words: the phone's six and the keyboard, since a split's bar has
 * no Keyboard button.
 */
enum class KeyRowSet { PHONE, FULL, COMPACT }

// iOSClient/StreamScreen.swift's Palette: control, controlOpen, accent, text.
private val CAP = Color(0xFF23262C)
private val CAP_OPEN = Color(0xFF2C3550)
private val CAP_LIT = Color(0xFF9BB7FF)
private val CAP_TEXT = Color(0xFFEEF0F3)

/** One cap of the row. */
private sealed interface Cap {
    /** esc, tab or an arrow: a key that goes down and up. */
    data class Press(@param:StringRes val title: Int, @param:StringRes val label: Int, val usage: Int, val arrow: Boolean = false) : Cap

    /** ctrl, opt, cmd or shift: held for the next key, typed character or click. */
    data class Latch(@param:StringRes val title: Int, @param:StringRes val label: Int, val flag: Long) : Cap

    /** Shows and hides the soft keyboard. */
    data object Keyboard : Cap
}

/** The six that name a key: a phone's whole row, and the start of the wide one. */
private val NAMED: List<Cap> = listOf(
    Cap.Press(R.string.key_esc, R.string.key_escape_label, HidCharacters.ESCAPE),
    Cap.Press(R.string.key_tab, R.string.key_tab_label, HidCharacters.TAB),
    Cap.Latch(R.string.key_ctrl, R.string.key_control_label, KeyModifiers.CONTROL),
    Cap.Latch(R.string.key_opt, R.string.key_option_label, KeyModifiers.OPTION),
    Cap.Latch(R.string.key_cmd, R.string.key_command_label, KeyModifiers.COMMAND),
    Cap.Latch(R.string.key_shift, R.string.key_shift_label, KeyModifiers.SHIFT),
)

private val CAPS: Map<KeyRowSet, List<Cap>> = mapOf(
    KeyRowSet.PHONE to NAMED,
    KeyRowSet.COMPACT to NAMED + Cap.Keyboard,
    KeyRowSet.FULL to NAMED + listOf(
        Cap.Press(R.string.key_left, R.string.key_left_label, HidCharacters.LEFT_ARROW, arrow = true),
        Cap.Press(R.string.key_down, R.string.key_down_label, HidCharacters.DOWN_ARROW, arrow = true),
        Cap.Press(R.string.key_up, R.string.key_up_label, HidCharacters.UP_ARROW, arrow = true),
        Cap.Press(R.string.key_right, R.string.key_right_label, HidCharacters.RIGHT_ARROW, arrow = true),
        Cap.Keyboard,
    ),
)

/**
 * The keys a Mac needs that a soft keyboard does not offer (iOSClient/PortraitStreamScreen.swift's
 * KeyRow). [KeyRowSet.PHONE]: esc, tab and the four modifiers, six caps across the row; the Keyboard
 * button is in the layout's own row, and Spotlight is cmd then space on the keyboard (a latched ⌘
 * turns a typed space into ⌘Space: LatchedKeys). [KeyRowSet.FULL]: those six, the four arrows and the
 * keyboard; [KeyRowSet.COMPACT]: the six and the keyboard. A modifier cap latches: lit until something
 * uses it (a key here, a typed character, a trackpad click) or until it is tapped again. esc, tab and the arrows go down and up carrying what is
 * latched, and spend the latch. The caps share the width, 8 dp apart, 44 dp tall; a [modifier] with
 * its own height wins. [modifiers] (three states, a double tap locks) lives in the stream screen, which hands it to the keyboard and the
 * trackpad too.
 */
@Composable
fun KeyRow(
    set: KeyRowSet,
    modifiers: ModifierLatch,
    onModifiers: (ModifierLatch) -> Unit,
    keyboardShown: Boolean,
    onKeyboard: () -> Unit,
    send: (List<InputEvent>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (cap in CAPS.getValue(set)) {
            when (cap) {
                is Cap.Press -> CapButton(
                    open = false,
                    label = stringResource(cap.label),
                    onClick = {
                        send(LatchedKeys.press(cap.usage, modifiers.active))
                        onModifiers(modifiers.spent())
                    },
                ) { CapText(stringResource(cap.title), lit = false, arrow = cap.arrow) }
                is Cap.Latch -> {
                    val on = modifiers.state(cap.flag) != ModState.OFF
                    CapButton(
                        open = on,
                        label = stringResource(if (on) R.string.key_latched else R.string.key_latch, stringResource(cap.label)),
                        onClick = { onModifiers(modifiers.tapped(cap.flag, SystemClock.uptimeMillis())) },
                    ) { CapText(stringResource(cap.title), lit = on) }
                }
                Cap.Keyboard -> CapButton(
                    open = keyboardShown,
                    label = stringResource(if (keyboardShown) R.string.key_keyboard_hide else R.string.key_keyboard_show),
                    onClick = onKeyboard,
                ) { KeyboardGlyph(if (keyboardShown) CAP_LIT else CAP_TEXT) }
            }
        }
    }
}

/** A cap: its share of the row, rounded 11 dp, lit while [open]; TalkBack reads [label], not the cap's text. */
@Composable
private fun RowScope.CapButton(open: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        Modifier.weight(1f).fillMaxHeight().clip(shape)
            .background(if (open) CAP_OPEN else CAP)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun CapText(title: String, lit: Boolean, arrow: Boolean = false) {
    Text(
        title,
        color = if (lit) CAP_LIT else CAP_TEXT,
        fontSize = if (arrow) 17.sp else 13.sp,
        fontWeight = if (arrow) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

/** A small keyboard, drawn: an outline, two rows of keys and a space bar (no icon library, Global Constraints). */
@Composable
private fun KeyboardGlyph(color: Color) {
    Canvas(Modifier.size(22.dp, 15.dp)) {
        val line = 1.5.dp.toPx()
        drawRoundRect(
            color,
            topLeft = Offset(line / 2, line / 2),
            size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(line),
        )
        val key = 2.dp.toPx()
        val inset = 4.dp.toPx()
        val gap = (size.width - 2 * inset - 5 * key) / 4
        for (row in 0..1) {
            for (col in 0 until 5) {
                drawRect(color, topLeft = Offset(inset + col * (key + gap), 3.5.dp.toPx() + row * 3.dp.toPx()), size = Size(key, key))
            }
        }
        drawRect(color, topLeft = Offset(6.dp.toPx(), 10.dp.toPx()), size = Size(size.width - 12.dp.toPx(), key))
    }
}
