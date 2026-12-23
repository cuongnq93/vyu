package io.github.cuongnq93.vyu.android.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.input.NoPersonalizedLearning
import io.github.cuongnq93.vyu.android.session.AddMacUi
import io.github.cuongnq93.vyu.android.session.DevicePrefs
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.ui.deck.DeckTyping
import io.github.cuongnq93.vyu.android.ui.deck.rememberDeckKeys
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.protocol.Outcome
import io.github.cuongnq93.vyu.protocol.input.DeckTarget
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import io.github.cuongnq93.vyu.protocol.pairing.PairLinkMask
import io.github.cuongnq93.vyu.protocol.pairing.PairingEntry
import io.github.cuongnq93.vyu.protocol.pairing.PasswordBuffer
import io.github.cuongnq93.vyu.protocol.pairing.SafeText
import io.github.cuongnq93.vyu.protocol.policy.AddMacPlans
import io.github.cuongnq93.vyu.protocol.policy.PairingTab
import kotlinx.coroutines.delay

private const val CURSOR_BLINK_MS = 530L

/**
 * The Add a Mac sheet (spec Q6; password spec §7.1): an address, or a pasted vyu://pair link, then the
 * Password and Code tabs. A bottom sheet in every posture but the laptop, where it is the top half's own
 * screen and the deck below the fold types into the field chosen above it (the address, the drawn
 * password, the code), so the system keyboard never shows.
 *
 * What it holds: the address and the code in plain `remember` (never rememberSaveable: a pasted link
 * carries its single-use secret), the password in a TextFieldState (system keyboard) or a PasswordBuffer
 * (the deck), taken as chars for [StreamClient.addMac] and emptied on a tab change, on Cancel, when the
 * app goes to the background and when the sheet leaves. Nothing of it is saved, logged or kept as a String.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMacSheet(ui: AddMacUi, client: StreamClient, prefs: DevicePrefs) {
    val address = remember { mutableStateOf("") }
    val code = remember { mutableStateOf("") }
    val field = remember { TextFieldState() }
    val buffer = remember { PasswordBuffer() }
    val bufferLength = remember { mutableIntStateOf(0) }
    val wipe = { field.wipe(); buffer.clear(); bufferLength.intValue = 0 }
    DisposableEffect(field, buffer) {
        onDispose {
            field.wipe()
            buffer.clear()
            address.value = ""
            code.value = ""
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { wipe() }
    LaunchedEffect(ui.tab) { if (ui.tab != PairingTab.PASSWORD) wipe() }
    // The action stays off until a pause's or a busy's wait is over; one wake-up at its end.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(ui.retryAtMs) {
        val at = ui.retryAtMs
        now = SystemClock.elapsedRealtime()
        if (at != null && at > now) {
            delay(at - now)
            now = SystemClock.elapsedRealtime()
        }
    }

    val link = AddMacPlans.isLink(address.value)
    // A link pairs by itself: no password waits beside it.
    LaunchedEffect(link) { if (link) wipe() }
    val passwordTyped = bufferLength.intValue > 0 || field.text.any { !SafeText.isWhitespace(it.code) }
    val secretTyped = !link && if (ui.tab == PairingTab.PASSWORD) passwordTyped else code.value.isNotEmpty()
    val enabled = addMacActionEnabled(address.value.isNotBlank(), ui.step, waiting = secretTyped && ui.tab == PairingTab.PASSWORD && ui.retryAtMs != null && now < ui.retryAtMs)
    val submit = {
        if (enabled) {
            // A link, or the Code tab: no password goes, whatever is left in the field.
            val typed = if (!link && ui.tab == PairingTab.PASSWORD) {
                if (bufferLength.intValue > 0) buffer.take().also { bufferLength.intValue = 0 } else field.takeChars()
            } else {
                wipe()
                CharArray(0)
            }
            client.addMac(address.value, ui.tab, typed, if (ui.tab == PairingTab.CODE) code.value else "")
        }
    }
    val cancel = { wipe(); client.closeAddMac() }
    val onTab = { tab: PairingTab -> wipe(); client.selectAddMacTab(tab) }

    val fold = rememberFoldInfo()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = StreamLayout.choose(maxWidth.value, maxHeight.value, fold)
        if (layout is StreamLayout.Laptop) {
            LaptopAddMac(ui, layout, prefs, address, code, buffer, bufferLength, link, secretTyped, enabled, submit, cancel, onTab)
        } else {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(onDismissRequest = cancel, sheetState = sheetState) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
                    AddMacBody(
                        ui, address.value, { address.value = it }, code.value, { code.value = it }, link, secretTyped, enabled,
                        submit, cancel, onTab, passwordState = field,
                    )
                }
            }
        }
    }
}

/** Which field the deck types into, in the laptop posture. */
private enum class DeckFocus { ADDRESS, SECRET }

/** The laptop posture: the sheet in the top half, and the Mac keyboard below the fold typing into the chosen field. */
@Composable
private fun LaptopAddMac(
    ui: AddMacUi,
    layout: StreamLayout.Laptop,
    prefs: DevicePrefs,
    address: MutableState<String>,
    code: MutableState<String>,
    buffer: PasswordBuffer,
    bufferLength: MutableIntState,
    link: Boolean,
    secretTyped: Boolean,
    enabled: Boolean,
    submit: () -> Unit,
    cancel: () -> Unit,
    onTab: (PairingTab) -> Unit,
) {
    val deck = rememberDeckKeys(prefs)
    var latch by remember { mutableStateOf(ModifierLatch()) }
    var capsOn by remember { mutableStateOf(false) }
    val focus = remember { mutableStateOf(DeckFocus.ADDRESS) }
    val tabNow by rememberUpdatedState(ui.tab)
    val linkNow by rememberUpdatedState(link)
    val submitNow by rememberUpdatedState(submit)
    val cancelNow by rememberUpdatedState(cancel)
    val target = remember {
        object : DeckTarget.Field {
            private val secret get() = focus.value == DeckFocus.SECRET && !linkNow
            override fun type(c: Char) {
                when {
                    !secret -> address.value += c
                    tabNow == PairingTab.PASSWORD -> if (buffer.append(c)) bufferLength.intValue = buffer.length
                    else -> code.value = PairingEntry.append(code.value, c)
                }
            }
            override fun delete() {
                when {
                    !secret -> address.value = address.value.dropLast(1)
                    tabNow == PairingTab.PASSWORD -> { buffer.delete(); bufferLength.intValue = buffer.length }
                    else -> code.value = PairingEntry.delete(code.value)
                }
            }
            override fun submit() = submitNow()
            override fun escape() = cancelNow()
        }
    }
    val editing = ui.step == AddMacUi.Step.EDITING
    SideEffect {
        deck.target = if (editing) target else null
        deck.onLatch = { latch = it }
        deck.onCaps = { capsOn = it }
    }
    DisposableEffect(Unit) {
        onDispose {
            deck.releaseAll()
            deck.setLatch(ModifierLatch())
        }
    }
    LaptopFrame(
        layout,
        top = {
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                    AddMacBody(
                        ui, address.value, { address.value = it }, code.value, { code.value = it }, link, secretTyped, enabled,
                        submit, cancel, onTab, drawn = true, passwordLength = bufferLength.intValue,
                        addressActive = focus.value == DeckFocus.ADDRESS, onChooseAddress = { focus.value = DeckFocus.ADDRESS },
                        secretActive = focus.value == DeckFocus.SECRET, onChooseSecret = { focus.value = DeckFocus.SECRET },
                    )
                }
            }
        },
        bottom = { geometry -> DeckTyping(geometry, deck, latch, capsOn, onDone = submit) },
        keysShown = true,
    )
}

/**
 * The sheet's fields and buttons. [drawn]: the laptop posture's drawn fields, chosen by a tap
 * ([onChooseAddress], [onChooseSecret]), with [passwordLength] bullets; else real fields, the password
 * in [passwordState]. [preview]: TEST ONLY (the gallery), no field asks for the focus.
 */
@Composable
internal fun AddMacBody(
    ui: AddMacUi,
    address: String,
    onAddress: (String) -> Unit,
    code: String,
    onCode: (String) -> Unit,
    link: Boolean,
    secretTyped: Boolean,
    enabled: Boolean,
    submit: () -> Unit,
    cancel: () -> Unit,
    onTab: (PairingTab) -> Unit,
    drawn: Boolean = false,
    passwordState: TextFieldState? = null,
    passwordLength: Int = 0,
    addressActive: Boolean = false,
    onChooseAddress: () -> Unit = {},
    secretActive: Boolean = false,
    onChooseSecret: () -> Unit = {},
    preview: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val editing = ui.step == AddMacUi.Step.EDITING
    Text(stringResource(R.string.add_mac_title), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.add_mac_text), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    if (drawn) {
        DeckAddressField(address, active = addressActive && editing, Modifier.padding(top = 16.dp).clickable(enabled = editing, onClick = onChooseAddress))
    } else {
        // The keyboard learns nothing from a Mac's address, nor from a pasted link's secret.
        NoPersonalizedLearning {
            OutlinedTextField(
                value = address,
                onValueChange = onAddress,
                enabled = editing,
                label = { Text(stringResource(R.string.add_mac_address_label)) },
                placeholder = { Text(stringResource(R.string.address_placeholder)) },
                singleLine = true,
                // A pasted link's secret shows, and is read, as bullets; the field stays editable.
                visualTransformation = if (link) LinkMask else VisualTransformation.None,
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerLowest, unfocusedContainerColor = colors.surfaceContainerLowest),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
        }
    }
    if (link) {
        // The link's own name, as PairLink reads it; a link that does not read says so when the button is pressed.
        val name = (PairLink.parse(address) as? Outcome.Ok)?.value?.name
        if (name != null) {
            Text(stringResource(R.string.add_mac_link, name), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        ui.error?.let { ErrorLine(it) }
    } else {
        val tabs = listOf(PairingTab.PASSWORD, PairingTab.CODE)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            tabs.forEachIndexed { i, tab ->
                SegmentedButton(
                    selected = tab == ui.tab, onClick = { onTab(tab) }, enabled = editing,
                    shape = SegmentedButtonDefaults.itemShape(i, tabs.size),
                ) {
                    Text(if (tab == PairingTab.PASSWORD) stringResource(R.string.pair_tab_password) else stringResource(R.string.pair_tab_code, "Mac"))
                }
            }
        }
        val secretModifier = Modifier.padding(top = 16.dp).then(if (drawn) Modifier.clickable(enabled = editing, onClick = onChooseSecret) else Modifier)
        if (ui.tab == PairingTab.PASSWORD) {
            if (drawn) {
                DrawnPasswordField(passwordLength, secretModifier, error = ui.error != null)
            } else if (passwordState != null) {
                PasswordField(passwordState, enabled = editing, error = ui.error != null, resetEye = ui.error, onSubmit = submit, modifier = secretModifier)
            }
        } else {
            CodeField(
                code, { onCode(PairingEntry.sanitize(it)) }, submit, enabled = editing && (!drawn || secretActive),
                error = ui.error != null, drawn = drawn, preview = preview, modifier = secretModifier,
            )
        }
        ui.error?.let { ErrorLine(it) }
        if (ui.step == AddMacUi.Step.CHECKING) {
            Wait(stringResource(if (ui.tab == PairingTab.PASSWORD) R.string.pair_checking_password else R.string.pair_checking))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = cancel, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
        Button(onClick = submit, enabled = enabled, modifier = Modifier.padding(start = 8.dp).heightIn(min = 48.dp)) {
            Text(stringResource(addMacActionLabel(link, secretTyped)))
        }
    }
}

/** The action's words: "Pair and Connect" when it pairs (a link, a password or a code typed), else "Connect". */
internal fun addMacActionLabel(link: Boolean, secretTyped: Boolean): Int =
    if (link || secretTyped) R.string.pair_and_connect else R.string.connect

/** The action is on with an address typed, nothing being checked, and no pause's or busy's wait running for a password. */
internal fun addMacActionEnabled(addressTyped: Boolean, step: AddMacUi.Step, waiting: Boolean): Boolean =
    addressTyped && step == AddMacUi.Step.EDITING && !waiting

/** The address the deck types into: drawn, never focused, so the system keyboard stays away; a blinking cursor shows it has the keys. */
@Composable
internal fun DeckAddressField(text: String, active: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val reduce = rememberReduceMotion()
    var cursorOn by remember { mutableStateOf(true) }
    LaunchedEffect(reduce, active) {
        cursorOn = true
        while (active && !reduce) { delay(CURSOR_BLINK_MS); cursorOn = !cursorOn }
    }
    val shape = RoundedCornerShape(4.dp)
    val description = stringResource(R.string.address_field_description)
    // A pasted link carries its single-use secret: TalkBack hears the link's Mac, never its text.
    val linkName = if (AddMacPlans.isLink(text)) (PairLink.parse(text) as? Outcome.Ok)?.value?.name else null
    val said = when {
        !AddMacPlans.isLink(text) -> text
        linkName != null -> stringResource(R.string.add_mac_link, linkName)
        else -> stringResource(R.string.add_mac_link_hidden)
    }
    val textStyle = MaterialTheme.typography.bodyLarge
    val accent = if (active) colors.primary else colors.outline
    Column(
        modifier.fillMaxWidth().heightIn(min = 56.dp).background(colors.surfaceContainerLowest, shape).border(if (active) 2.dp else 1.dp, accent, shape)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clearAndSetSemantics { contentDescription = description; this.text = AnnotatedString(said) },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.add_mac_address_label), style = MaterialTheme.typography.bodySmall, color = if (active) colors.primary else colors.onSurfaceVariant)
        Box(contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Text(stringResource(R.string.address_placeholder), style = textStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text, style = textStyle, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f, fill = false))
                if (active) Box(Modifier.size(2.dp, 22.dp).background(if (cursorOn) colors.primary else Color.Transparent))
            }
        }
    }
}

/** A vyu://pair link with its secret as bullets ([PairLinkMask]): one bullet a character, so offsets map one to one. */
private object LinkMask : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText = TransformedText(AnnotatedString(PairLinkMask.mask(text.text)), OffsetMapping.Identity)
}
