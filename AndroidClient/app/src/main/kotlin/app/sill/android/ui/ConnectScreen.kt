package app.sill.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.session.RowUi
import app.sill.android.session.StreamClient
import app.sill.android.session.UiState

/**
 * The connect screen (spec §11): the status line, the Macs on this network, then the saved Macs it
 * does not list, and an address to connect to. "Looking…" stays while the network lists no Mac, saved
 * rows or not: they are not on it.
 */
@Composable
fun ConnectScreen(state: UiState, client: StreamClient) {
    var address by rememberSaveable { mutableStateOf("") }
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(stringResource(R.string.app_title), style = MaterialTheme.typography.displaySmall)
            Text(state.status ?: stringResource(R.string.connect_intro), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.rows_title), Modifier.padding(top = 32.dp), style = MaterialTheme.typography.titleMedium)
            val (lan, saved) = state.rows.partition { it.kind == RowUi.Kind.LAN }
            for (row in lan) MacRow(row) { client.tapRow(row.key) }
            if (lan.isEmpty()) {
                Text(
                    stringResource(R.string.rows_looking), Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for (row in saved) MacRow(row) { client.tapRow(row.key) }
            Text(stringResource(R.string.connect_by_address), Modifier.padding(top = 32.dp), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(stringResource(R.string.address_label)) },
                placeholder = { Text(stringResource(R.string.address_placeholder)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { client.connectAddress(address) }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Button(onClick = { client.connectAddress(address) }, enabled = address.isNotBlank(), modifier = Modifier.padding(top = 12.dp)) {
                Text(stringResource(R.string.connect))
            }
        }
    }
}

@Composable
private fun MacRow(row: RowUi, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(row.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(row.word, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}
