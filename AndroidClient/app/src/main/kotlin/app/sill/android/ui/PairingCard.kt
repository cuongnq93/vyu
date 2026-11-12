package app.sill.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sill.android.R
import app.sill.android.input.NoPersonalizedLearning
import app.sill.android.session.DevicePrefs
import app.sill.android.session.PairingUi
import app.sill.android.session.StreamClient
import app.sill.android.ui.deck.Numpad
import app.sill.android.ui.theme.DeckType
import app.sill.android.ui.theme.deckText
import app.sill.protocol.layout.StreamLayout
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.pairing.PairingEntry
import app.sill.protocol.policy.PairingTab

/**
 * The pairing card (design/android/components/PairingCode.md, Numpad.md): the 12 digits the Mac shows,
 * grouped 4829 1355 7208, a typo caught as it is typed. Held as a laptop (half open across the fold) it is
 * the top half's own screen, with no scrim, and the deck below the fold is the [Numpad]: the system
 * keyboard never shows. In every other posture it is a card over a scrim, and the code field takes the
 * system's number keyboard.
 */
@Composable
fun PairingCard(pairing: PairingUi, client: StreamClient, prefs: DevicePrefs) {
    var code by rememberSaveable(pairing.macName) { mutableStateOf("") }
    val typo = PairingEntry.complete(code) && PairingCode.check(code) is PairingCode.Check.Typo
    val complete = PairingEntry.complete(code) && !typo
    val entering = pairing.step == PairingUi.Step.CODE
    val submit = { if (entering && complete) client.submitCode(code) }
    val fold = rememberFoldInfo()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = StreamLayout.choose(maxWidth.value, maxHeight.value, fold)
        if (layout is StreamLayout.Laptop) {
            val hapticsTyping by prefs.hapticsTyping.collectAsStateWithLifecycle()
            LaptopFrame(
                layout,
                top = {
                    Column(
                        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CardBody(pairing, code, { code = it }, typo, submit, drawn = true, actions = false, onCancel = client::cancelPairing, onAsk = askForCode(client))
                    }
                },
                bottom = {
                    Numpad(
                        onDigit = { if (entering) code = PairingEntry.append(code, it) },
                        onDelete = { if (entering) code = PairingEntry.delete(code) },
                        onSubmit = submit,
                        onScan = null,
                        onCancel = client::cancelPairing,
                        keyHaptics = hapticsTyping,
                        enabled = entering,
                    )
                },
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)).pointerInput(Unit) { detectTapGestures {} }.imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(16.dp).verticalScroll(rememberScrollState())) {
                    CardBody(pairing, code, { code = it }, typo, submit, drawn = false, actions = true, onCancel = client::cancelPairing, onAsk = askForCode(client))
                }
            }
        }
    }
}

/** The Code tab's ask, from whichever tab the card shows. */
private fun askForCode(client: StreamClient): () -> Unit = {
    client.selectPairingTab(PairingTab.CODE)
    client.askForCode()
}

/**
 * The card itself; [actions] draws Scan, Cancel and Pair (the laptop posture has them on the Numpad).
 * Until the Password tab is drawn (Task 14), a card that has not asked the Mac yet (Password or ASK)
 * offers "Ask ‹Mac› for a Code" ([onAsk]), with the card's note and error over it.
 */
@Composable
internal fun CardBody(
    pairing: PairingUi,
    code: String,
    onCode: (String) -> Unit,
    typo: Boolean,
    submit: () -> Unit,
    drawn: Boolean,
    actions: Boolean,
    onCancel: () -> Unit,
    /** TEST ONLY (the gallery): the code field never asks for the focus, so no IME comes up and the page keeps its scroll. */
    preview: Boolean = false,
    onAsk: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val complete = PairingEntry.complete(code) && !typo
    val error = if (typo) stringResource(R.string.pair_code_typo) else pairing.error
    Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = colors.surfaceContainerLow, contentColor = colors.onSurface) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.pair_title, pairing.macName), style = MaterialTheme.typography.headlineSmall)
            if (pairing.step == PairingUi.Step.ASKING) {
                Wait(stringResource(R.string.pair_asking, pairing.macName))
            } else if (pairing.step == PairingUi.Step.CHECKING_PASSWORD) {
                Wait(stringResource(R.string.pair_checking_password))
            } else if (pairing.step == PairingUi.Step.PASSWORD || pairing.step == PairingUi.Step.ASK) {
                pairing.note?.let {
                    Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                pairing.error?.let { ErrorLine(it) }
                Button(onClick = onAsk, modifier = Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.pair_ask_button, pairing.macName))
                }
            } else {
                Text(
                    stringResource(R.string.pair_enter_code, pairing.macName), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
                CodeField(
                    code, onCode, submit, enabled = pairing.step == PairingUi.Step.CODE, error = error != null, drawn = drawn, preview = preview,
                    modifier = Modifier.padding(top = 16.dp),
                )
                if (error != null) ErrorLine(error)
                if (pairing.step == PairingUi.Step.CHECKING) Wait(stringResource(R.string.pair_checking))
            }
            if (actions) {
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.pair_scan))
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onCancel, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
                    if (pairing.step == PairingUi.Step.CODE || pairing.step == PairingUi.Step.CHECKING) {
                        Button(onClick = submit, enabled = pairing.step == PairingUi.Step.CODE && complete, modifier = Modifier.padding(start = 8.dp).heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.pair))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Wait(words: String) {
    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(words, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The line under the field (`.sl-support.is-error`): the `error` glyph and the words, in `error`. */
@Composable
private fun ErrorLine(words: String) {
    val error = MaterialTheme.colorScheme.error
    Row(Modifier.padding(start = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Glyph(R.drawable.ms_error, error, 16.dp)
        Text(words, style = MaterialTheme.typography.bodySmall, color = error)
    }
}

/**
 * The code's box: `surface-container-lowest`, 1 dp `outline` (2 dp `primary` with the keyboard, 2 dp `error`
 * in error), 12 dp corners. [drawn]: the Numpad types into it, nothing takes the system keyboard.
 * The typed and the resting digits are one single-line string, shrunk to the field's width (the digits are
 * the same width, so "0000 0000 0000" measures the whole code at any length).
 */
@Composable
private fun CodeField(code: String, onCode: (String) -> Unit, onDone: () -> Unit, enabled: Boolean, error: Boolean, drawn: Boolean, modifier: Modifier = Modifier, preview: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val active = (drawn && enabled) || focused
    val shape = RoundedCornerShape(12.dp)
    val border = if (error) colors.error else if (active) colors.primary else colors.outline
    val base = deckText(DeckType.codeDigits)
    val typed = CodeGrouping.filter(AnnotatedString(code)).text.text
    val line = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.onSurface)) { append(typed) }
        withStyle(SpanStyle(color = colors.outline)) { append(PairingEntry.rest(code)) }
    }
    val measurer = rememberTextMeasurer()
    val label = stringResource(R.string.pair_code_field)
    Box(
        modifier.fillMaxWidth().heightIn(min = 64.dp).background(colors.surfaceContainerLowest, shape)
            .border(if (error || active) 2.dp else 1.dp, border, shape).padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BoxWithConstraints {
            val whole = remember(base) { measurer.measure("0000 0000 0000", base.copy(color = Color.Unspecified), maxLines = 1, softWrap = false).size.width }
            val fit = if (whole > constraints.maxWidth && whole > 0) constraints.maxWidth.toFloat() / whole else 1f
            val style = base.copy(fontSize = base.fontSize * fit, lineHeight = base.lineHeight * fit, letterSpacing = base.letterSpacing * fit)
            if (drawn) {
                val tries = stringResource(R.string.pair_code_none)
                val said = pluralStringResource(R.plurals.pair_code_a11y, PairingEntry.remaining(code), if (code.isEmpty()) tries else code.toList().joinToString(" "), PairingEntry.remaining(code))
                var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
                val caret = colors.primary
                Text(
                    line, style = style, maxLines = 1, softWrap = false, onTextLayout = { layout = it },
                    modifier = Modifier.clearAndSetSemantics { contentDescription = said }.drawWithContent {
                        drawContent()
                        // The caret is drawn where the typed digits end, never a part of the line.
                        val l = layout
                        if (enabled && l != null) {
                            val x = l.getHorizontalPosition(typed.length, true)
                            drawRect(caret, Offset(x, 0f), Size(2.dp.toPx(), l.size.height.toFloat()))
                        }
                    },
                )
            } else {
                val requester = remember { FocusRequester() }
                LaunchedEffect(enabled) { if (enabled && !preview) runCatching { requester.requestFocus() } }
                // The resting digits are a picture: TalkBack reads the field, which has the typed digits.
                Text(line, style = style, maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {})
                // The keyboard learns nothing from a pairing code.
                NoPersonalizedLearning {
                    BasicTextField(
                        value = code,
                        onValueChange = { v -> onCode(PairingEntry.sanitize(v)) },
                        enabled = enabled,
                        singleLine = true,
                        textStyle = style.copy(color = Color.Transparent),
                        cursorBrush = SolidColor(colors.primary),
                        visualTransformation = CodeGrouping,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onDone() }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
                            .focusRequester(requester).onFocusChanged { focused = it.isFocused },
                    )
                }
            }
        }
    }
}

/** "482913557208" shown as "4829 1355 7208". */
private object CodeGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val grouped = buildString {
            digits.forEachIndexed { i, c ->
                if (i > 0 && i % 4 == 0) append(' ')
                append(c)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = offset + if (offset > 0) (offset - 1) / 4 else 0
            override fun transformedToOriginal(offset: Int): Int = (offset - offset / 5).coerceIn(0, digits.length)
        }
        return TransformedText(AnnotatedString(grouped), mapping)
    }
}
