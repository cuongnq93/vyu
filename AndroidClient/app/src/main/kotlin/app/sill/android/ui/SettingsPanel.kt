package app.sill.android.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.session.DeviceInfo
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.protocol.model.HostSettingsChange
import app.sill.protocol.model.QualityPreset
import app.sill.protocol.model.RunningStream
import app.sill.protocol.model.SettingsChoices
import app.sill.protocol.policy.SettingsField
import java.util.Locale
import kotlinx.coroutines.delay

// iOS's Palette (StreamScreen.swift): the panel on the bar's colour, its rows on the controls'.
private val PANEL = Color(0xFF16181C)
private val CONTROL = Color(0xFF23262C)
private val TEXT = Color(0xFFEEF0F3)
private val MUTED = Color(0xFFA4ABB5)
private val WARNING = Color(0xFFFF9F0A)

/** A no-break space before each "·": a wrap at a larger text size never starts a line with one. */
private const val DOT = " · "

/** A pick's spinner shows only once it has waited this long: a quick Mac never makes it flicker. */
private const val SPINNER_DELAY_MS = 300L

/**
 * The Settings panel (iOS HostSettingsPanel): the Mac's streaming settings, changed from here the way
 * the Sill menu on the Mac changes them, one field per row, sent only from a row's tap
 * (StreamClient.changeSettings, through HostSettingsLedger). Every row shows `settings.displayed`:
 * the Mac's value with this device's unanswered pick over it. Its height follows its content up to
 * the room it is given, and only the middle scrolls, so the header and Disconnect stay in reach.
 * Android keeps Quality, Resolution and Frame Rate for now.
 */
@Composable
fun SettingsPanel(stream: StreamUi, client: StreamClient, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    PanelColors {
        Column(
            modifier
                .wrapContentHeight(Alignment.Top)
                .padding(8.dp)
                .shadow(24.dp, shape)
                .background(PANEL, shape)
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                // A tap on the panel's own background stops here: the clear catcher under it would close it.
                .pointerInput(Unit) {}
                .padding(14.dp),
        ) {
            Header(stream, onClose)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Middle(stream, client)
            }
            Foot(client)
        }
    }
}

/**
 * The stream screen is dark whatever the system's theme, so what it shows over the picture takes the
 * dark scheme (in the wallpaper's colours on Android 12 and later): its accent and error colours read
 * on the panel's near-black.
 */
@Composable
internal fun PanelColors(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(context) else darkColorScheme()
    MaterialTheme(colorScheme = colors, shapes = MaterialTheme.shapes, typography = MaterialTheme.typography, content = content)
}

/**
 * The Mac's name, what actually runs (which confirms a change took effect), how this device reaches
 * it, and Done. While a reconnect runs, its line takes the connection line's place.
 */
@Composable
private fun Header(stream: StreamUi, onClose: () -> Unit) {
    val host = stream.settings.host
    val small = MaterialTheme.typography.bodySmall
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 12.dp)) {
        Column(Modifier.weight(1f).padding(top = 8.dp)) {
            Text(
                stream.macName, color = TEXT, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (host != null) {
                Text(readout(host.stream), color = MUTED, style = small)
                // Its own line: it is what confirms the Mac's Virtual Display took effect.
                if (host.stream?.onVirtualDisplay == true) Text(stringResource(R.string.settings_virtual_display), color = MUTED, style = small)
            }
            Text(stream.reconnectLine ?: connectionLine(stream), color = MUTED, style = small)
        }
        TextButton(onClick = onClose) { Text(stringResource(R.string.done)) }
    }
}

/** What the Mac lets this device change, or why not yet (iOS's `middle`): the most-changed first. */
@Composable
private fun Middle(stream: StreamUi, client: StreamClient) {
    val ui = stream.settings
    val mac = stream.macName
    // A pick that went back: TalkBack says it as it comes; it shows until the next pick or answer.
    ui.notice?.let { Callout(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    val host = ui.host
    val shown = ui.displayed
    when {
        host != null && shown != null -> {
            // Neither a restart nor a return is promised: older Macs keep the software encoder until they relaunch.
            if (host.softwareEncoder) Callout(stringResource(R.string.settings_software_encoder, mac))
            // The presets by the Mac's own names (QualityPreset), as iOS shows them.
            Group(stringResource(R.string.settings_quality)) {
                QualityPreset.entries.forEachIndexed { i, preset ->
                    if (i > 0) RowDivider()
                    OptionRow(
                        preset.title, stringResource(R.string.settings_mbps, mbps(preset.bitrate)),
                        checked = shown.bitrate == preset.bitrate, pending = SettingsField.BITRATE in ui.pending,
                    ) { client.changeSettings(HostSettingsChange(bitrate = preset.bitrate)) }
                }
                if (QualityPreset.entries.none { it.bitrate == shown.bitrate }) {
                    // Set by hand on the Mac: shown, never offered (the Mac's menu does the same).
                    RowDivider()
                    OptionRow(
                        stringResource(R.string.settings_custom), stringResource(R.string.settings_mbps, mbps(shown.bitrate)),
                        checked = true, pending = false, onClick = null,
                    )
                }
            }
            Group(stringResource(R.string.settings_resolution)) {
                SettingsChoices.CAPTURE_SCALE.forEachIndexed { i, scale ->
                    if (i > 0) RowDivider()
                    val retina = scale >= 1.5
                    OptionRow(
                        stringResource(if (retina) R.string.settings_retina else R.string.settings_standard),
                        stringResource(if (retina) R.string.settings_retina_detail else R.string.settings_standard_detail),
                        checked = shown.captureScale == scale, pending = SettingsField.CAPTURE_SCALE in ui.pending,
                    ) { client.changeSettings(HostSettingsChange(captureScale = scale)) }
                }
            }
            Group(stringResource(R.string.settings_frame_rate)) {
                // A Mac-held value such as 90 checks no row, as on the Mac.
                SettingsChoices.MAX_FPS.forEachIndexed { i, fps ->
                    if (i > 0) RowDivider()
                    OptionRow(
                        stringResource(R.string.settings_fps, fps), null,
                        checked = shown.maxFPS == fps, pending = SettingsField.MAX_FPS in ui.pending,
                    ) { client.changeSettings(HostSettingsChange(maxFPS = fps)) }
                }
            }
            Footnote(qualityFooter())
            Footnote(stringResource(R.string.settings_applies, mac))
            if (!host.persistent) Footnote(stringResource(R.string.settings_not_persistent))
        }
        ui.unsupported -> Text(
            stringResource(R.string.settings_update_mac, mac), color = TEXT, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 12.dp),
        )
        else -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MUTED)
            Text(stringResource(R.string.settings_loading), color = MUTED, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Disconnect, in the bar's old last slot (Settings has it now). No word for the Mac's name: the header has it. */
@Composable
private fun Foot(client: StreamClient) {
    Box(
        Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(CONTROL)
            .clickable(role = Role.Button, onClick = client::disconnect).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(stringResource(R.string.disconnect), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
    }
}

/** A group's title, then its rows on the controls' colour. */
@Composable
private fun Group(title: String, rows: @Composable () -> Unit) {
    Text(
        title, color = MUTED, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp).semantics { heading() },
    )
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CONTROL)) { rows() }
    Spacer(Modifier.height(10.dp))
}

/**
 * One choice: its name, a detail in muted text, and a check when it is the shown value; a spinner in
 * its place while its pick has waited [SPINNER_DELAY_MS] for the Mac. [onClick] null: shown, never
 * offered. At least 48 dp tall.
 */
@Composable
private fun OptionRow(title: String, detail: String?, checked: Boolean, pending: Boolean, onClick: (() -> Unit)?) {
    val row = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    Row(
        (if (onClick != null) row.selectable(selected = checked, role = Role.RadioButton, onClick = onClick) else row).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = TEXT, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (detail != null) Text(detail, color = MUTED, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
        Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) { Mark(checked, pending && checked) }
    }
}

/** The check, or the pending pick's spinner once it has waited (iOS's PendingSpinner). TalkBack hears "selected" from the row instead. */
@Composable
private fun Mark(checked: Boolean, pending: Boolean) {
    var spin by remember { mutableStateOf(false) }
    LaunchedEffect(pending) {
        spin = false
        if (pending) {
            delay(SPINNER_DELAY_MS)
            spin = true
        }
    }
    when {
        pending && spin -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MUTED)
        checked -> Text(
            stringResource(R.string.check_mark), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(Modifier.padding(start = 14.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

/** Something to know before touching anything (iOS's Callout): the Mac kept its setting or did not answer, or its hardware encoder is down. */
@Composable
private fun Callout(text: String, modifier: Modifier = Modifier) {
    Text(
        text, color = TEXT, style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp))
            .background(WARNING.copy(alpha = 0.14f)).padding(12.dp),
    )
}

@Composable
private fun Footnote(text: String) {
    Text(
        text, color = MUTED, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 12.dp),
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
