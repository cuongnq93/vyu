package app.sill.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sill.android.R

/** The connect screen. For now its title alone; Task 7 makes it connect. */
@Composable
fun ConnectScreen() {
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
            Text(stringResource(R.string.app_title), style = MaterialTheme.typography.displaySmall)
            Text(stringResource(R.string.connect_intro), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
