package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import io.github.cuongnq93.vyu.android.session.RowUi
import io.github.cuongnq93.vyu.protocol.policy.RowStatus
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.input.MainScheduler
import io.github.cuongnq93.vyu.android.ui.deck.KeyFace
import io.github.cuongnq93.vyu.android.ui.deck.MacKeyboardView
import io.github.cuongnq93.vyu.protocol.input.DeckKeys
import io.github.cuongnq93.vyu.protocol.input.DeckTarget
import io.github.cuongnq93.vyu.protocol.policy.PairingTab
import io.github.cuongnq93.vyu.protocol.input.MacKeyboard
import io.github.cuongnq93.vyu.protocol.input.ModState
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.layout.DeckGeometry
import io.github.cuongnq93.vyu.protocol.model.KeyModifiers
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.protocol.model.WindowInfo
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.android.ui.deck.VyuBarActions
import io.github.cuongnq93.vyu.android.ui.deck.VyuBar
import io.github.cuongnq93.vyu.protocol.policy.WindowOrder
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.session.PairingUi
import io.github.cuongnq93.vyu.android.session.AddMacUi

/**
 * TEST ONLY: Vyu check's vyuGallery shows this instead of the connect screen, so the deck's parts
 * can be photographed without a Mac. Tasks 9 and 10 add their sections.
 */
@Composable
fun Gallery() {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GallerySection("Vyu bar") { VyuBarSection() }
        GallerySection("Mac rows") { MacRowSection() }
        GallerySection("Keyboard") { KeyboardSection() }
        GallerySection("Pairing card") { PairingSection() }
        GallerySection("Add a Mac") { AddMacSection() }
        GallerySection("Numpad") { NumpadSection() }
        GallerySection("Glyphs") { GlyphSection() }
    }
}

@Composable
private fun GallerySection(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    content()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlyphSection() {
    val deck = LocalDeckColors.current
    val onSurface = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).background(MaterialTheme.colorScheme.surface)) {
            Text("on surface", style = MaterialTheme.typography.labelSmall, color = onSurface)
            GlyphGrid(onSurface)
        }
        Column(Modifier.weight(1f).background(deck.deckKey).padding(4.dp)) {
            Text("on deck key", style = MaterialTheme.typography.labelSmall, color = deck.deckKeyLabel)
            GlyphGrid(deck.deckKeyLabel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlyphGrid(tint: Color) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((id, name) in glyphs) {
            Column(Modifier.size(width = 72.dp, height = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(24.dp)) {
                    if (name == "glyph_pointer") Image(painterResource(id), null, Modifier.size(24.dp))
                    else Glyph(id, tint)
                }
                Text(name.substringAfter('_'), style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

private val glyphs = listOf(
    R.drawable.glyph_aa to "glyph_aa",
    R.drawable.glyph_desktop to "glyph_desktop",
    R.drawable.glyph_key_arrow_down to "glyph_key_arrow_down",
    R.drawable.glyph_key_arrow_left to "glyph_key_arrow_left",
    R.drawable.glyph_key_arrow_right to "glyph_key_arrow_right",
    R.drawable.glyph_key_arrow_up to "glyph_key_arrow_up",
    R.drawable.glyph_key_capslock to "glyph_key_capslock",
    R.drawable.glyph_key_command to "glyph_key_command",
    R.drawable.glyph_key_control to "glyph_key_control",
    R.drawable.glyph_key_delete to "glyph_key_delete",
    R.drawable.glyph_key_escape to "glyph_key_escape",
    R.drawable.glyph_key_globe to "glyph_key_globe",
    R.drawable.glyph_key_option to "glyph_key_option",
    R.drawable.glyph_key_return to "glyph_key_return",
    R.drawable.glyph_key_shift to "glyph_key_shift",
    R.drawable.glyph_key_tab to "glyph_key_tab",
    R.drawable.glyph_mac to "glyph_mac",
    R.drawable.glyph_pointer to "glyph_pointer",
    R.drawable.glyph_window_close to "glyph_window_close",
    R.drawable.glyph_window_minimize to "glyph_window_minimize",
    R.drawable.glyph_window_zoom to "glyph_window_zoom",
    R.drawable.ms_add to "ms_add",
    R.drawable.ms_apps to "ms_apps",
    R.drawable.ms_check to "ms_check",
    R.drawable.ms_desktop_mac to "ms_desktop_mac",
    R.drawable.ms_error to "ms_error",
    R.drawable.ms_expand_more to "ms_expand_more",
    R.drawable.ms_keyboard to "ms_keyboard",
    R.drawable.ms_keyboard_hide to "ms_keyboard_hide",
    R.drawable.ms_laptop_mac to "ms_laptop_mac",
    R.drawable.ms_link to "ms_link",
    R.drawable.ms_link_off to "ms_link_off",
    R.drawable.ms_public to "ms_public",
    R.drawable.ms_qr_code_scanner to "ms_qr_code_scanner",
    R.drawable.ms_search to "ms_search",
    R.drawable.ms_settings to "ms_settings",
    R.drawable.ms_system_update to "ms_system_update",
    R.drawable.ms_vpn_lock to "ms_vpn_lock",
    R.drawable.ms_warning to "ms_warning",
    R.drawable.ms_wifi to "ms_wifi",
)

/** Keys at Fold8's size in every state, then the whole board (live, then with ⌘ locked and ⇧ latched). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyboardSection() {
    val deck = LocalDeckColors.current
    Column(Modifier.fillMaxWidth().background(deck.deckSurface).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            fun key(id: String, w: Float, pressed: Boolean = false, mod: ModState = ModState.OFF, caps: Boolean = false) =
                @Composable { KeyFace(MacKeyboard.key(id), pressed, mod, caps, Modifier.size(w.dp, 38.dp)) }
            val keys = listOf(
                key("q", 42.6f), key("1", 42.6f), key("tab", 65.9f), key("delete", 65.9f),
                key("lcommand", 54.3f), key("lcommand", 54.3f, mod = ModState.LATCHED), key("lcommand", 54.3f, mod = ModState.LOCKED), key("lcommand", 54.3f, pressed = true, mod = ModState.LATCHED),
                key("rcommand", 54.3f, mod = ModState.LOCKED), key("rcommand", 54.3f),
                key("capslock", 65.9f), key("capslock", 65.9f, caps = true), key("fn", 42.6f),
                key("q", 42.6f, pressed = true), key("lshift", 66f, pressed = true), key("left", 42.6f), key("space", 120f),
            )
            for (k in keys) k()
            Column(Modifier.size(42.6.dp, 38.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KeyFace(MacKeyboard.key("up"), false, ModState.OFF, false, Modifier.fillMaxWidth().height(17.dp))
                KeyFace(MacKeyboard.key("down"), false, ModState.OFF, false, Modifier.fillMaxWidth().height(17.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val geometry = DeckGeometry(maxWidth.value, 466f)
            val height = geometry.keys.bottom.dp
            var latch by remember { mutableStateOf(ModifierLatch()) }
            var caps by remember { mutableStateOf(false) }
            val live = remember {
                DeckKeys(MainScheduler, { SystemClock.uptimeMillis() }, {}).apply {
                    target = DeckTarget.Mac { }
                    onLatch = { latch = it }
                    onCaps = { caps = it }
                }
            }
            val fixed = remember { DeckKeys(MainScheduler, { SystemClock.uptimeMillis() }, {}).apply { target = DeckTarget.Mac { } } }
            val preset = ModifierLatch(latched = KeyModifiers.SHIFT, locked = KeyModifiers.COMMAND)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MacKeyboardView(geometry.placements, live, latch, caps, true, Modifier.fillMaxWidth().height(height))
                MacKeyboardView(geometry.placements, fixed, preset, false, true, Modifier.fillMaxWidth().height(height))
            }
        }
    }
}

/** The Vyu bar at the screen's width less the gallery's padding: normal, fn held, Aa open, a thumbnail's three buttons showing. */
@Composable
private fun VyuBarSection() {
    val deck = LocalDeckColors.current
    val windows = remember {
        listOf(
            WindowInfo(1, "Inbox", "Mail", "com.apple.mail", 1200, 800),
            WindowInfo(2, "Vyu", "Xcode", "com.apple.dt.Xcode", 1400, 900),
            WindowInfo(3, "Docs", "Safari", "com.apple.Safari", 1200, 750),
            WindowInfo(4, "Notes", "Notes", "com.apple.Notes", 900, 700),
            WindowInfo(5, "Terminal", "Terminal", "com.apple.Terminal", 800, 500),
        )
    }
    // TEST ONLY: the first bar's actions show their effect in a line under it, so a drive with adb can see them.
    var order by remember { mutableStateOf(emptyList<Long>()) }
    var scale by remember { mutableStateOf<Double?>(null) }
    var last by remember { mutableStateOf("none") }
    val stream = remember(scale) { StreamUi(macName = "MacBook Pro", windows = windows, active = StreamSource.Window(2), scale = scale) }
    val live = remember {
        VyuBarActions(
            onEsc = { last = "esc" }, onDesktop = { last = "desktop" }, onWindow = { last = "window $it" },
            onWindowCommand = { id, a -> last = "light $a on $id" }, onReorder = { order = it; last = "reorder" },
            onApps = { last = "apps" }, onScale = { scale = it }, onKeyboard = null, onSettings = { last = "settings" }, onFunctionKey = { last = "F$it" },
        )
    }
    Column(Modifier.fillMaxWidth().background(deck.deckSurface).padding(8.dp), verticalArrangement = Arrangement.spacedBy(48.dp)) {
        Column {
            VyuBar(stream, order, null, false, live, hookLights = false, hookRuler = false)
            Text(
                "order=" + WindowOrder.arrange(windows, order).joinToString(",") { it.id.toString() } + " scale=" + (scale?.toString() ?: "none") + " last=" + last,
                color = deck.deckKeyLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
            )
        }
        VyuBar(stream, emptyList(), null, true, VyuBarActions.None, hookLights = false, hookRuler = false)
        VyuBar(stream, emptyList(), Panel.APPS, false, VyuBarActions.None, hookLights = false, hookRuler = true)
        Column(Modifier.padding(top = 56.dp)) {
            VyuBar(stream, emptyList(), null, false, VyuBarActions.None, hookLights = true, hookRuler = false)
        }
    }
}

/** The chip's five looks, and a row that is connecting (Task 17): the live rows need a Mac on the network. */
@Composable
private fun MacRowSection() {
    val colors = MaterialTheme.colorScheme
    val rows = listOf(
        RowUi("a", "Studio", stringResource(R.string.row_paired), RowStatus.PAIRED),
        RowUi("f", "MacBook Pro", stringResource(R.string.row_paired), RowStatus.PAIRED, laptop = true),
        RowUi("b", "Mac mini", stringResource(R.string.row_not_paired), RowStatus.NOT_PAIRED),
        RowUi("c", "Guest MacBook Pro with a long name that wraps onto two lines", stringResource(R.string.row_open), RowStatus.OPEN),
        RowUi("d", "Old iMac", stringResource(R.string.row_needs_update), RowStatus.NEEDS_UPDATE),
        RowUi("e", "Office Mac", stringResource(R.string.row_remote), RowStatus.REMOTE, RowUi.Kind.REMOTE, subtitle = stringResource(R.string.row_away)),
        RowUi("g", "Travel MacBook Air", stringResource(R.string.row_remote), RowStatus.REMOTE, RowUi.Kind.REMOTE, subtitle = stringResource(R.string.row_away), laptop = true),
    )
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, MaterialTheme.shapes.medium)) {
        for ((i, row) in rows.withIndex()) {
            if (i > 0) HorizontalDivider(color = colors.outlineVariant)
            MacRow(row, connecting = false) {}
        }
        HorizontalDivider(color = colors.outlineVariant)
        MacRow(rows[0].copy(name = "Studio (connecting)"), connecting = true) {}
    }
}

/** TEST ONLY: the pairing card in each state (Task 18), as the dialog draws it but with no scrim. */
@Composable
private fun PairingSection() {
    val colors = MaterialTheme.colorScheme
    @Composable
    fun card(step: PairingUi.Step, code: String, error: String? = null) {
        val typo = code.length == 12 && io.github.cuongnq93.vyu.protocol.pairing.PairingCode.check(code) is io.github.cuongnq93.vyu.protocol.pairing.PairingCode.Check.Typo
        val both = listOf(PairingTab.PASSWORD, PairingTab.CODE)
        val password = step == PairingUi.Step.PASSWORD || step == PairingUi.Step.CHECKING_PASSWORD
        val ui = PairingUi("MacBook Pro", step, error, tabs = both, tab = if (password) PairingTab.PASSWORD else PairingTab.CODE)
        CardBody(ui, code, {}, typo, {}, drawn = false, actions = true, onCancel = {}, preview = true, passwordState = remember { androidx.compose.foundation.text.input.TextFieldState() })
    }
    Column(Modifier.fillMaxWidth().background(colors.scrim.copy(alpha = 0.32f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("password tab, empty", color = colors.onSurface)
        card(PairingUi.Step.PASSWORD, "")
        Text("password tab, wrong password", color = colors.onSurface)
        card(PairingUi.Step.PASSWORD, "", "Wrong password. 3 tries left.")
        Text("asking", color = colors.onSurface)
        card(PairingUi.Step.ASKING, "")
        Text("code, 0 digits", color = colors.onSurface)
        card(PairingUi.Step.CODE, "")
        Text("code, 5 digits", color = colors.onSurface)
        card(PairingUi.Step.CODE, "48291")
        Text("code, 12 digits", color = colors.onSurface)
        card(PairingUi.Step.CODE, "482913557208")
        Text("error", color = colors.onSurface)
        card(PairingUi.Step.CODE, "482913557208", stringResource(R.string.pair_wrong_code))
        Text("checking", color = colors.onSurface)
        card(PairingUi.Step.CHECKING, "482913557208")
    }
}

/** TEST ONLY: the number pad on a deck surface 340 dp tall, as the laptop posture gives it. */
@Composable
private fun NumpadSection() {
    var typed by remember { mutableStateOf("") }
    val deck = LocalDeckColors.current
    Column(Modifier.fillMaxWidth().background(deck.deckSurface)) {
        Text("typed=$typed", color = deck.deckKeyLabel, modifier = Modifier.padding(8.dp))
        Box(Modifier.fillMaxWidth().height(340.dp)) {
            io.github.cuongnq93.vyu.android.ui.deck.Numpad(
                onDigit = { typed += it }, onDelete = { typed = typed.dropLast(1) }, onSubmit = { typed += "|" },
                onScan = null, onCancel = { typed = "" },
            )
        }
    }
}

/** TEST ONLY: the Add a Mac sheet's body as the bottom sheet draws it: empty, with an error, a pasted link, checking a code. */
@Composable
private fun AddMacSection() {
    val colors = MaterialTheme.colorScheme
    val fp = remember { ByteArray(32) { it.toByte() } }
    val link = remember {
        io.github.cuongnq93.vyu.protocol.pairing.PairLink.create(fp, ByteArray(16), "Studio", 7455, emptyList()).url
    }
    @Composable
    fun body(ui: AddMacUi, address: String, code: String = "") {
        val linked = io.github.cuongnq93.vyu.protocol.policy.AddMacPlans.isLink(address)
        Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, MaterialTheme.shapes.extraLarge).padding(24.dp)) {
            AddMacBody(
                ui, address, {}, code, {}, linked, secretTyped = !linked && code.isNotEmpty(), enabled = address.isNotBlank() && ui.step == AddMacUi.Step.EDITING,
                submit = {}, cancel = {}, onTab = {}, passwordState = remember { androidx.compose.foundation.text.input.TextFieldState() }, preview = true,
            )
        }
    }
    Column(Modifier.fillMaxWidth().background(colors.scrim.copy(alpha = 0.32f)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("empty", color = colors.onSurface)
        body(AddMacUi(), "")
        Text("wrong password", color = colors.onSurface)
        body(AddMacUi(error = "Wrong password. 3 tries left."), "100.101.102.103")
        Text("pasted link", color = colors.onSurface)
        body(AddMacUi(), link)
        Text("code, checking", color = colors.onSurface)
        body(AddMacUi(step = AddMacUi.Step.CHECKING, tab = PairingTab.CODE), "100.101.102.103", "482913557208")
    }
}
