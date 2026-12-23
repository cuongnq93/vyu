package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.input.NoPersonalizedLearning
import io.github.cuongnq93.vyu.android.session.PairingUi
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import kotlinx.coroutines.delay

/**
 * The Password tab's field. The text lives in a [TextFieldState] (Compose's own buffer, a CharSequence:
 * no String of the password is made by this code, and [takeChars] copies it out char by char), never in
 * rememberSaveable, and the caller empties it. A password input type, no keyboard learning
 * ([NoPersonalizedLearning]), and an eye that shows what was typed, the last character only for a moment
 * until it is pressed.
 */
@Composable
fun PasswordField(state: TextFieldState, enabled: Boolean, error: Boolean, onSubmit: () -> Unit, modifier: Modifier = Modifier, resetEye: Any? = null) {
    // The eye closes after a failed attempt and whenever the field leaves the screen (the tab or the step changed).
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(resetEye) { shown = false }
    // No autofill service fills or offers to save this: the host view is excluded while the field is up.
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.importantForAutofill
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        onDispose { view.importantForAutofill = before }
    }
    NoPersonalizedLearning {
        OutlinedSecureTextField(
            state = state,
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            isError = error,
            label = { Text(stringResource(R.string.pair_password_field)) },
            textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            onKeyboardAction = KeyboardActionHandler { onSubmit() },
            trailingIcon = {
                val eyeState = stringResource(if (shown) R.string.pair_password_shown else R.string.pair_password_hidden)
                IconButton(
                    onClick = { shown = !shown }, enabled = enabled,
                    modifier = Modifier.semantics { role = Role.Switch; stateDescription = eyeState },
                ) {
                    Glyph(
                        if (shown) R.drawable.ms_visibility_off else R.drawable.ms_visibility,
                        MaterialTheme.colorScheme.onSurfaceVariant, 24.dp,
                        stringResource(if (shown) R.string.pair_password_hide else R.string.pair_password_show),
                    )
                }
            },
        )
    }
}

/** What was typed as chars the caller zeroes; the field is emptied. No String of it is made here. */
fun TextFieldState.takeChars(): CharArray {
    val t = text
    val out = CharArray(t.length) { t[it] }
    wipe()
    return out
}

/** Empties the field after overwriting its text in place (clearText() alone leaves the old chars in the buffer) and drops its undo history. */
@OptIn(ExperimentalFoundationApi::class)
fun TextFieldState.wipe() {
    val n = text.length
    if (n > 0) {
        edit { replace(0, length, "\u0000".repeat(n)) }
        clearText()
    }
    // The undo history holds copies of every edit.
    undoState.clearHistory()
}

/**
 * The Password tab in the laptop posture: the deck types into a PasswordBuffer, so there is no text
 * to show and no eye; [length] bullets and a blinking caret, read to TalkBack as a count.
 */
@Composable
fun DrawnPasswordField(length: Int, modifier: Modifier = Modifier, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val reduce = rememberReduceMotion()
    var cursorOn by remember { mutableStateOf(true) }
    LaunchedEffect(reduce) {
        cursorOn = true
        while (!reduce) { delay(530L); cursorOn = !cursorOn }
    }
    val shape = RoundedCornerShape(4.dp)
    val said = pluralStringResource(R.plurals.pair_password_drawn_a11y, length, length)
    val accent = if (error) colors.error else colors.primary
    Column(
        modifier.fillMaxWidth().heightIn(min = 56.dp).background(colors.surfaceContainerLowest, shape).border(2.dp, accent, shape)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clearAndSetSemantics { contentDescription = said; password(); editableText = AnnotatedString("") },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.pair_password_field), style = MaterialTheme.typography.bodySmall, color = accent)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("•".repeat(length), style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f, fill = false))
            Box(Modifier.size(2.dp, 22.dp).background(if (cursorOn) colors.primary else Color.Transparent))
        }
    }
}

/** Pair is on when something is typed, the card is on the Password step, and any pause or busy wait is over. */
internal fun passwordPairEnabled(hasText: Boolean, step: PairingUi.Step, retryAtMs: Long?, nowMs: Long): Boolean =
    hasText && step == PairingUi.Step.PASSWORD && (retryAtMs == null || nowMs >= retryAtMs)
