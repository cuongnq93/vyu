package app.sill.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.session.PairingUi
import app.sill.android.session.StreamClient
import app.sill.protocol.pairing.PairingCode

/** The pairing card (spec §7, §11): the 12 digits the Mac shows, grouped 4829 1355 7208, a typo caught as it is typed. */
@Composable
fun PairingCard(pairing: PairingUi, client: StreamClient) {
    var code by rememberSaveable(pairing.macName) { mutableStateOf("") }
    val typo = code.length == PairingCode.LENGTH && PairingCode.check(code) is PairingCode.Check.Typo
    val submit = { if (code.length == PairingCode.LENGTH && !typo) client.submitCode(code) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { detectTapGestures {} }.imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Card(Modifier.padding(24.dp).widthIn(max = 420.dp)) {
            Column(Modifier.padding(24.dp)) {
                Text(stringResource(R.string.pair_title, pairing.macName), style = MaterialTheme.typography.titleLarge)
                if (pairing.step == PairingUi.Step.ASKING) {
                    Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.pair_asking, pairing.macName))
                    }
                } else {
                    Text(stringResource(R.string.pair_enter_code, pairing.macName), Modifier.padding(top = 12.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { v -> code = v.filter { it in '0'..'9' }.take(PairingCode.LENGTH) },
                        singleLine = true,
                        enabled = pairing.step == PairingUi.Step.CODE,
                        isError = typo || pairing.error != null,
                        visualTransformation = CodeGrouping,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    val error = if (typo) stringResource(R.string.pair_code_typo) else pairing.error
                    error?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
                    if (pairing.step == PairingUi.Step.CHECKING) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = client::cancelPairing) { Text(stringResource(R.string.cancel)) }
                    if (pairing.step != PairingUi.Step.ASKING) {
                        TextButton(onClick = submit, enabled = pairing.step == PairingUi.Step.CODE && code.length == PairingCode.LENGTH && !typo) {
                            Text(stringResource(R.string.pair))
                        }
                    }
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
