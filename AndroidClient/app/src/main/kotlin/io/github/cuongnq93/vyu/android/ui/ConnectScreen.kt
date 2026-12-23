package io.github.cuongnq93.vyu.android.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.session.DevicePrefs
import io.github.cuongnq93.vyu.android.session.RowUi
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.UiState
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import io.github.cuongnq93.vyu.protocol.policy.StatusAction
import kotlinx.coroutines.delay

private const val EMPTY_AFTER_MS = 10_000L
private const val DOWNLOAD_URL = "https://github.com/cuongnq93/vyu/releases/latest"
private const val CURSOR_BLINK_MS = 530L

/**
 * The connect screen (design/android/components/MacRow.md, LaptopLayout.md): the Macs on this network
 * in Material 3, then "Add a Mac…", which opens the Add a Mac sheet (an address with a password or a
 * code, or a vyu://pair link). Held as a laptop (half open across the fold) the Macs are above the fold
 * and the big action on the deck below it; the sheet there takes the top half and the deck's keys type
 * into it. Every other posture is one scrolling column, the sheet a bottom sheet over it.
 */
@Composable
fun ConnectScreen(state: UiState, client: StreamClient, prefs: DevicePrefs) {
    val fold = rememberFoldInfo()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = StreamLayout.choose(maxWidth.value, maxHeight.value, fold)
        val addMac = state.addMac
        if (layout is StreamLayout.Laptop) {
            if (addMac != null) AddMacSheet(addMac, client, prefs) else LaptopConnect(state, client, layout)
        } else {
            val big = maxWidth >= 600.dp && maxHeight >= 600.dp
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp)) {
                    Header(big)
                    Rows(state, client)
                    Status(state, client, Modifier.padding(top = 16.dp))
                    FilledTonalButton(onClick = client::openAddMac, Modifier.padding(top = 16.dp).heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.add_mac))
                    }
                }
            }
            if (addMac != null) AddMacSheet(addMac, client, prefs)
        }
    }
    }
}

@Composable
private fun Header(big: Boolean) {
    Text(stringResource(R.string.app_title), style = if (big) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.connect_intro), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The Macs listed, the looking line, and once 10 s have gone with no Mac on the network, why and where to get Vyu. */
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
        ) { Text(stringResource(R.string.get_vyu)) }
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

/** The laptop posture: the Macs above the fold; below it the big action, "Add a Mac…", and the status line. */
@Composable
private fun LaptopConnect(state: UiState, client: StreamClient, layout: StreamLayout.Laptop) {
    LaptopFrame(
        layout,
        top = {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Column(Modifier.padding(top = 16.dp)) {
                    Header(big = false)
                    Rows(state, client)
                    Spacer(Modifier.height(16.dp))
                }
            }
        },
        bottom = { DeckActions(state, client) },
    )
}

/** The deck's resting state: the big action and the status line. */
@Composable
private fun DeckActions(state: UiState, client: StreamClient) {
    Column(
        Modifier.fillMaxSize().padding(top = StreamLayout.FOLD_CLEAR.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Button(onClick = client::openAddMac, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.add_mac)) }
        Status(state, client, Modifier.widthIn(max = 480.dp), onDeck = true)
    }
}
