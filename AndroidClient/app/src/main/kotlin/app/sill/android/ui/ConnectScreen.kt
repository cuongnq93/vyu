package app.sill.android.ui

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sill.android.R
import app.sill.android.session.DevicePrefs
import app.sill.android.input.MainScheduler
import app.sill.android.input.NoPersonalizedLearning
import app.sill.android.session.RowUi
import app.sill.android.session.StreamClient
import app.sill.android.session.UiState
import app.sill.android.ui.deck.DeckBarButton
import app.sill.android.ui.deck.EscKey
import app.sill.android.ui.deck.MacKeyboardView
import app.sill.android.ui.theme.Haptic
import app.sill.android.ui.theme.LocalDeckColors
import app.sill.android.ui.theme.haptic
import app.sill.android.ui.theme.rememberReduceMotion
import app.sill.protocol.input.DeckFeedback
import app.sill.protocol.input.DeckKeys
import app.sill.protocol.input.DeckTarget
import app.sill.protocol.input.ModifierLatch
import app.sill.protocol.layout.DeckGeometry
import app.sill.protocol.layout.KeyPlacement
import app.sill.protocol.layout.LayoutRect
import app.sill.protocol.layout.StreamLayout
import app.sill.protocol.policy.StatusAction
import kotlinx.coroutines.delay

private const val EMPTY_AFTER_MS = 10_000L
private const val DOWNLOAD_URL = "https://getsill.app/download"
private const val CURSOR_BLINK_MS = 530L

/**
 * The connect screen (design/android/components/MacRow.md, LaptopLayout.md): the Macs on this network
 * in Material 3 and an address to connect to. Held as a laptop (half open across the fold) the Macs
 * are above the fold and the actions on the deck below it: "Connect by address" brings the address
 * above and the deck's keys below, which type into it. Every other posture is one scrolling column.
 */
@Composable
fun ConnectScreen(state: UiState, client: StreamClient, prefs: DevicePrefs) {
    val address = rememberSaveable { mutableStateOf("") }
    var typing by rememberSaveable { mutableStateOf(false) }
    val fold = rememberFoldInfo()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = StreamLayout.choose(maxWidth.value, maxHeight.value, fold)
        if (layout is StreamLayout.Laptop) {
            LaptopConnect(state, client, prefs, layout, address, typing) { typing = it }
        } else {
            val big = maxWidth >= 600.dp && maxHeight >= 600.dp
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp)) {
                    Header(big)
                    Rows(state, client)
                    Status(state, client, Modifier.padding(top = 16.dp))
                    Text(stringResource(R.string.connect_by_address), Modifier.padding(top = 24.dp), style = MaterialTheme.typography.titleSmall)
                    AddressForm(address, client)
                }
            }
        }
    }
    }
}

@Composable
private fun Header(big: Boolean) {
    Text(stringResource(R.string.app_title), style = if (big) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.connect_intro), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The Macs listed, the looking line, and once 10 s have gone with no Mac on the network, why and where to get Sill. */
@Composable
private fun Rows(state: UiState, client: StreamClient) {
    val colors = MaterialTheme.colorScheme
    val (lan, saved) = state.rows.partition { it.kind == RowUi.Kind.LAN }
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(EMPTY_AFTER_MS)
        waited = true
    }
    Text(stringResource(R.string.rows_title), Modifier.padding(top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
    val rows = lan + saved
    if (rows.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerLow)) {
            for ((i, row) in rows.withIndex()) {
                if (i > 0) HorizontalDivider(color = colors.outlineVariant)
                MacRow(row, connecting = isConnecting(state, row)) { client.tapRow(row.key) }
            }
        }
    }
    if (lan.isEmpty()) {
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.rows_looking), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (waited) EmptyState()
    }
}

@Composable
private fun EmptyState() {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
        Text(stringResource(R.string.rows_empty_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.rows_empty_body), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(
            onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_URL))) },
            Modifier.padding(top = 12.dp).heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.get_sill)) }
    }
}

/** A row is connecting while the status line says so or the pairing card is open for it. */
@Composable
private fun isConnecting(state: UiState, row: RowUi): Boolean {
    if (state.pairing?.macName == row.name) return true
    val status = state.status ?: return false
    return status == stringResource(R.string.status_connecting, row.name)
}

/** The status or error line, with "Pair" beside it when the Mac asked to be paired again. */
@Composable
private fun Status(state: UiState, client: StreamClient, modifier: Modifier = Modifier, onDeck: Boolean = false) {
    val words = state.status ?: return
    Column(modifier.fillMaxWidth()) {
        Text(words, style = MaterialTheme.typography.bodyMedium, color = if (onDeck) LocalDeckColors.current.deckKeyLabel else MaterialTheme.colorScheme.onSurface)
        when (val action = state.statusAction) {
            is StatusAction.Pair -> FilledTonalButton(onClick = { client.tapRow(action.rowKey) }, Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.pair))
            }
            null -> Unit
        }
    }
}

@Composable
private fun AddressForm(address: MutableState<String>, client: StreamClient) {
    val colors = MaterialTheme.colorScheme
    var text by address
    // The keyboard learns nothing from a Mac's address.
    NoPersonalizedLearning {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.address_label)) },
            placeholder = { Text(stringResource(R.string.address_placeholder)) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = colors.surfaceContainerLowest, unfocusedContainerColor = colors.surfaceContainerLowest),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { client.connectAddress(text) }),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
    Button(onClick = { client.connectAddress(text) }, enabled = text.isNotBlank(), modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) {
        Text(stringResource(R.string.connect))
    }
}

/**
 * The laptop posture: the Macs above the fold; below it either the one big action or, once the address
 * has the keyboard ([typing]), the deck's keys, whose DeckKeys is this screen's own (there is no
 * session to type into). Return connects, esc and Done let go of the address. The system keyboard
 * never shows: the field the deck types into is a drawn one.
 */
@Composable
private fun LaptopConnect(
    state: UiState,
    client: StreamClient,
    prefs: DevicePrefs,
    layout: StreamLayout.Laptop,
    address: MutableState<String>,
    typing: Boolean,
    setTyping: (Boolean) -> Unit,
) {
    val view = LocalView.current
    val clientNow by rememberUpdatedState(client)
    val setTypingNow by rememberUpdatedState(setTyping)
    val hapticsTyping by prefs.hapticsTyping.collectAsStateWithLifecycle()
    val typingHaptics by rememberUpdatedState(hapticsTyping)
    // Made once: pointerInput is keyed on it, and releaseAll is per instance.
    val deck = remember {
        DeckKeys(MainScheduler, SystemClock::uptimeMillis) { f ->
            when (f) {
                // "Haptics when typing" turns off the key's feel only; a latch still feels like a switch.
                DeckFeedback.KEY -> if (typingHaptics) view.haptic(Haptic.KEY)
                DeckFeedback.LATCH -> view.haptic(Haptic.LATCH)
                DeckFeedback.UNLATCH -> view.haptic(Haptic.UNLATCH)
            }
        }
    }
    var latch by remember { mutableStateOf(ModifierLatch()) }
    var capsOn by remember { mutableStateOf(false) }
    val field = remember(address) {
        object : DeckTarget.Field {
            override fun type(c: Char) { address.value += c }
            override fun delete() { address.value = address.value.dropLast(1) }
            override fun submit() {
                if (address.value.isNotBlank()) {
                    setTypingNow(false)
                    clientNow.connectAddress(address.value)
                }
            }
            override fun escape() = setTypingNow(false)
        }
    }
    SideEffect {
        deck.target = if (typing) field else null
        deck.onLatch = { latch = it }
        deck.onCaps = { capsOn = it }
    }
    // Typing ended or the screen left: every finger gone, and no latch or caps lock carried into the next spell.
    DisposableEffect(typing) {
        onDispose {
            deck.releaseAll()
            deck.setLatch(ModifierLatch())
            latch = ModifierLatch()
            capsOn = false
        }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(typing) {
        if (typing) scroll.animateScrollTo(scroll.maxValue)
    }
    LaptopFrame(
        layout,
        top = {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).verticalScroll(scroll).padding(horizontal = 16.dp), ) {
                Column(Modifier.padding(top = 16.dp)) {
                    Header(big = false)
                    Rows(state, client)
                    if (typing) {
                        Status(state, client, Modifier.padding(top = 8.dp))
                        DeckAddressField(address.value, Modifier.padding(top = 16.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        },
        bottom = { geometry ->
            if (typing) DeckTyping(geometry, deck, latch, capsOn) { setTyping(false) } else DeckActions(state, client) { setTyping(true) }
        },
        keysShown = typing,
    )
}

/** The deck's resting state: the big action and the status line. */
@Composable
private fun DeckActions(state: UiState, client: StreamClient, onType: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(top = StreamLayout.FOLD_CLEAR.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Button(onClick = onType, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.connect_by_address)) }
        Status(state, client, Modifier.widthIn(max = 480.dp), onDeck = true)
    }
}

/** The Sill bar's place with esc and Done, and the Mac keyboard below it; no trackpad. */
@Composable
private fun DeckTyping(geometry: DeckGeometry, deck: DeckKeys, latch: ModifierLatch, capsOn: Boolean, onDone: () -> Unit) {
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

/** The address the deck types into: drawn, never focused, so the system keyboard stays away; a blinking cursor shows it has the keys. */
@Composable
private fun DeckAddressField(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val reduce = rememberReduceMotion()
    var cursorOn by remember { mutableStateOf(true) }
    LaunchedEffect(reduce) {
        cursorOn = true
        while (!reduce) { delay(CURSOR_BLINK_MS); cursorOn = !cursorOn }
    }
    val shape = RoundedCornerShape(4.dp)
    val description = stringResource(R.string.address_field_description)
    val textStyle = MaterialTheme.typography.bodyLarge
    Column(
        modifier.fillMaxWidth().heightIn(min = 56.dp).background(colors.surfaceContainerLowest, shape).border(2.dp, colors.primary, shape)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { contentDescription = description; this.text = AnnotatedString(text) },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.address_label), style = MaterialTheme.typography.bodySmall, color = colors.primary)
        Box(contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Text(stringResource(R.string.address_placeholder), style = textStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text, style = textStyle, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f, fill = false))
                Box(Modifier.size(2.dp, 22.dp).background(if (cursorOn) colors.primary else Color.Transparent))
            }
        }
    }
}
