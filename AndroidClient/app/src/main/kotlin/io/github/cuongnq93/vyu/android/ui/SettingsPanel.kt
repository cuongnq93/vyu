package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.session.DeviceInfo
import io.github.cuongnq93.vyu.android.session.DevicePrefs
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.theme.DeckType
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.protocol.input.PointerSpeed
import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.model.QualityPreset
import io.github.cuongnq93.vyu.protocol.model.RunningStream
import io.github.cuongnq93.vyu.protocol.model.SettingsChoices
import io.github.cuongnq93.vyu.protocol.policy.SettingsField
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** A " · " between the parts of a line. */
private const val DOT = " · "

/** A pick's spinner shows only once it has waited this long: a quick Mac never makes it flicker. */
private const val SPINNER_DELAY_MS = 300L

/**
 * The Settings panel (design/android/components/SettingsPanel.md): the Mac's streaming settings,
 * changed from here the way the Vyu menu on the Mac changes them, one field per control, sent only
 * from a control's action (StreamClient.changeSettings, through HostSettingsLedger); then this device's
 * own settings. Every control shows `settings.displayed`: the Mac's value with this device's unanswered
 * pick over it. A surface-container card, its height following its content up to the room [modifier]
 * gives it; only the middle scrolls, so the header and Disconnect stay in reach. Its coming and going
 * (slide and fade) is [PanelHost]'s, applied by the caller through [modifier].
 */
@Composable
fun SettingsPanel(stream: StreamUi, client: StreamClient, prefs: DevicePrefs, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier
            // A tap on the panel's own background stops here: the clear catcher under it would close it.
            .pointerInput(Unit) {},
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        SettingsContent(stream, client, prefs, onClose, Modifier.padding(16.dp))
    }
}

/**
 * The same content in a bottom sheet, for the cover display (design/android/components/SettingsPanel.md:
 * "ở màn ngoài là sheet từ dưới lên"): surface-container-high, 28 dp top corners, the middle scrolling.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(stream: StreamUi, client: StreamClient, prefs: DevicePrefs, onClose: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Done slides the sheet away first; a tap outside it or Back is the sheet's own dismissal, which does too.
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onClose() } }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        SheetImmersive()
        SettingsContent(stream, client, prefs, close, Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp))
    }
}

/** The stream screen is immersive: the sheet's own window keeps the system bars hidden too (called inside the sheet's content). */
@Composable
private fun SheetImmersive() {
    val view = LocalView.current
    DisposableEffect(view) {
        val provider = view.parent as? DialogWindowProvider
        val window = provider?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else ViewCompat.getWindowInsetsController(view)
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {}
    }
}

@Composable
private fun SettingsContent(stream: StreamUi, client: StreamClient, prefs: DevicePrefs, onClose: () -> Unit, modifier: Modifier) {
    Column(modifier) {
        Header(stream, onClose)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Middle(stream, client)
            ThisDevice(prefs)
        }
        Foot(client)
    }
}

/**
 * The Mac's name, what actually runs (which confirms a change took effect: the stat line, with the
 * route), how this device reaches it, and Done. While a reconnect runs, its line takes the connection
 * line's place.
 */
@Composable
private fun Header(stream: StreamUi, onClose: () -> Unit) {
    val host = stream.settings.host
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(top = 12.dp)) {
            Text(
                stream.macName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            // A guest's session (the one-time password, spec Q10): saved nowhere, and it says so.
            if (stream.guest) Text(stringResource(R.string.guest_session), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
            if (host != null) {
                // The link's word ends the readout at home; from afar the way in is the connection line's alone (as on iOS).
                val stat = listOfNotNull(readout(host.stream), stream.routeWord.takeIf { host.stream != null && !stream.remote }).joinToString(DOT)
                Text(stat, color = muted, style = DeckType.stat)
                // Its own line: it is what confirms the Mac's Virtual Display took effect.
                if (host.stream?.onVirtualDisplay == true) Text(stringResource(R.string.settings_virtual_display), color = muted, style = MaterialTheme.typography.bodySmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Glyph(if (stream.remote) R.drawable.ms_vpn_lock else R.drawable.ms_wifi, muted, 16.dp)
                Text(
                    stream.reconnectLine ?: connectionLine(stream), color = muted, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        TextButton(onClick = onClose) { Text(stringResource(R.string.done)) }
    }
}

/** What the Mac lets this device change, or why not yet (iOS's `middle`): the most-changed first. */
@Composable
private fun Middle(stream: StreamUi, client: StreamClient) {
    val ui = stream.settings
    val mac = stream.macName
    val view = LocalView.current
    // A pick that went back: one buzz as it comes (not again for the same notice on a later recomposition
    // or a reopened panel), and TalkBack says it as it comes; it shows until the next pick or answer.
    var seen by remember { mutableStateOf(ui.notice) }
    LaunchedEffect(ui.notice) {
        if (ui.notice != null && ui.notice != seen) view.haptic(Haptic.REJECT)
        seen = ui.notice
    }
    ui.notice?.let { Notice(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    val host = ui.host
    val shown = ui.displayed
    when {
        host != null && shown != null -> {
            // Neither a restart nor a return is promised: older Macs keep the software encoder until they relaunch.
            if (host.softwareEncoder) Notice(stringResource(R.string.settings_software_encoder, mac), tertiary = false)
            QualityControl(shown.bitrate, SettingsField.BITRATE in ui.pending) { client.changeSettings(HostSettingsChange(bitrate = it)) }
            Group(stringResource(R.string.settings_resolution), SettingsField.CAPTURE_SCALE in ui.pending) {
                SettingsChoices.CAPTURE_SCALE.forEach { scale ->
                    val retina = scale >= 1.5
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = shown.captureScale == scale, role = Role.RadioButton,
                            onClick = { client.changeSettings(HostSettingsChange(captureScale = scale)) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = shown.captureScale == scale, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
                        Text(stringResource(if (retina) R.string.settings_retina else R.string.settings_standard), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(
                            stringResource(if (retina) R.string.settings_retina_detail else R.string.settings_standard_detail),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                }
            }
            Group(stringResource(R.string.settings_frame_rate), SettingsField.MAX_FPS in ui.pending) {
                // A Mac-held value such as 90 checks no button, as on the Mac.
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SettingsChoices.MAX_FPS.forEachIndexed { i, fps ->
                        SegmentedButton(
                            selected = shown.maxFPS == fps,
                            onClick = { client.changeSettings(HostSettingsChange(maxFPS = fps)) },
                            shape = SegmentedButtonDefaults.itemShape(i, SettingsChoices.MAX_FPS.size),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.settings_fps, fps)) }
                    }
                }
            }
            Footnote(qualityFooter())
            Footnote(stringResource(R.string.settings_applies, mac))
            if (!host.persistent) Footnote(stringResource(R.string.settings_not_persistent))
        }
        ui.unsupported -> Text(
            stringResource(R.string.settings_update_mac, mac), style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 12.dp),
        )
        else -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                stringResource(R.string.settings_loading), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** Quality: a drop-down of the seven presets by the Mac's own names; a bitrate set by hand shows as Custom, never offered. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QualityControl(bitrate: Int, pending: Boolean, pick: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = QualityPreset.entries.firstOrNull { it.bitrate == bitrate }
    val label = stringResource(R.string.settings_quality)
    @Composable
    fun line(title: String, bits: Int) = title + DOT + stringResource(R.string.settings_mbps, mbps(bits))
    Group(label, pending) {
        ExposedDropdownMenuBox(expanded, { expanded = it }) {
            OutlinedTextField(
                value = if (current != null) line(current.title, bitrate) else line(stringResource(R.string.settings_custom), bitrate),
                onValueChange = {}, readOnly = true, singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded, { expanded = false }) {
                QualityPreset.entries.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text(line(preset.title, preset.bitrate)) },
                        onClick = {
                            expanded = false
                            pick(preset.bitrate)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        trailingIcon = if (preset.bitrate == bitrate) ({ Text(stringResource(R.string.check_mark), modifier = Modifier.clearAndSetSemantics {}) }) else null,
                    )
                }
            }
        }
    }
}

/** "This device": settings kept on this device and never sent to the Mac. */
@Composable
private fun ThisDevice(prefs: DevicePrefs) {
    val touch by prefs.touchPicture.collectAsStateWithLifecycle()
    val typing by prefs.hapticsTyping.collectAsStateWithLifecycle()
    val speed by prefs.pointerSpeed.collectAsStateWithLifecycle()
    val view = LocalView.current
    val steps = PointerSpeed.FACTORS.size
    Group(stringResource(R.string.settings_this_device), pending = false) {
        SwitchRow(stringResource(R.string.settings_touch_picture), touch, prefs::setTouchPicture, note = stringResource(R.string.settings_touch_picture_note))
        SwitchRow(stringResource(R.string.settings_haptics_typing), typing, prefs::setHapticsTyping)
        val speedLabel = stringResource(R.string.settings_pointer_speed)
        Text(speedLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp).clearAndSetSemantics {})
        val step = stringResource(R.string.settings_speed_step, speed + 1, steps)
        Slider(
            value = speed.toFloat(), onValueChange = {
                val i = it.roundToInt()
                if (i != speed) {
                    view.haptic(Haptic.DETENT)
                    prefs.setPointerSpeed(i)
                }
            },
            valueRange = 0f..(steps - 1).toFloat(), steps = steps - 2,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = speedLabel; stateDescription = step },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.settings_slow), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(stringResource(R.string.settings_fast), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, note: String? = null) {
    // The note belongs to the row: TalkBack reads it with the switch.
    Column(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(bottom = if (note != null) 8.dp else 0.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null)
        }
        if (note != null) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

/** Disconnect, in the bar's old last slot (Settings has it now), under a line. No word for the Mac's name: the header has it. */
@Composable
private fun Foot(client: StreamClient) {
    val error = MaterialTheme.colorScheme.error
    HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    TextButton(
        onClick = client::disconnect, colors = ButtonDefaults.textButtonColors(contentColor = error),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Glyph(R.drawable.ms_link_off, error, 18.dp)
        Text(stringResource(R.string.disconnect), modifier = Modifier.padding(start = 8.dp))
    }
}

/** A group's title (with the spinner of a pick that waits for the Mac), then its controls. */
@Composable
private fun Group(title: String, pending: Boolean, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        PendingSpinner(pending, Modifier.padding(start = 8.dp))
    }
    content()
}

/** A pick's spinner (12 dp) once it has waited [SPINNER_DELAY_MS] for the Mac; nothing while it has not. TalkBack hears the row's own state. */
@Composable
private fun PendingSpinner(pending: Boolean, modifier: Modifier = Modifier) {
    var spin by remember { mutableStateOf(false) }
    LaunchedEffect(pending) {
        spin = false
        if (pending) {
            delay(SPINNER_DELAY_MS)
            spin = true
        }
    }
    if (pending && spin) CircularProgressIndicator(modifier.size(12.dp), strokeWidth = 2.dp)
}

/**
 * Something to know before touching anything (iOS's Callout): the Mac kept its setting or did not
 * answer ([tertiary], a tertiary-container card), or its hardware encoder is down (a surface card).
 */
@Composable
private fun Notice(text: String, modifier: Modifier = Modifier, tertiary: Boolean = true) {
    val colors = if (tertiary) {
        CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
    } else {
        CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
    }
    Card(modifier.fillMaxWidth().padding(bottom = 8.dp), colors = colors) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun Footnote(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/** What actually runs: "1512×948 · 60 fps · 15 Mbps", or "Not streaming". */
@Composable
private fun readout(s: RunningStream?): String =
    if (s == null) {
        stringResource(R.string.settings_not_streaming)
    } else {
        listOf(
            stringResource(R.string.settings_size, s.width, s.height),
            stringResource(R.string.settings_fps, s.fps),
            stringResource(R.string.settings_mbps, s.mbps.toString()),
        ).joinToString(DOT)
    }

/** "Connected · Wi‑Fi · 12 ms": the route word and the round trip, each left out while unknown. */
@Composable
private fun connectionLine(stream: StreamUi): String {
    val parts = mutableListOf(stringResource(R.string.settings_connected))
    stream.routeWord?.let { parts.add(it) }
    stream.rttMs?.let { parts.add(stringResource(R.string.settings_rtt, it)) }
    return parts.joinToString(DOT)
}

/** Under the rows: what Quality counts and what its top presets need, and what this screen shows (iOS's `streamFooter`). */
@Composable
private fun qualityFooter(): String {
    val context = LocalContext.current
    val wanted = remember(context) { DeviceInfo(context).wantedFps() }
    val text = stringResource(R.string.settings_quality_footer)
    return if (wanted < 120) text + " " + stringResource(R.string.settings_shows_up_to, wanted) else text
}

/** "15", or "8.5" for a bitrate that is not whole megabits (QualityPreset.mbps in HostSettings.swift). */
private fun mbps(bits: Int): String =
    if (bits % 1_000_000 == 0) (bits / 1_000_000).toString() else String.format(Locale.US, "%.1f", bits / 1_000_000.0)
