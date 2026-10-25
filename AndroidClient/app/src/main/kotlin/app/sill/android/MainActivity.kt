package app.sill.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sill.android.session.PairingUi
import app.sill.android.session.StreamClient
import app.sill.android.ui.ConnectScreen
import app.sill.android.ui.PairingCard
import app.sill.android.ui.SillTheme
import app.sill.android.ui.StreamScreen

class MainActivity : ComponentActivity() {
    private val graph get() = (application as SillApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val hooks = TestHooks.from(intent)
        val client = graph.client
        setContent {
            SillTheme {
                val state by client.state.collectAsStateWithLifecycle()
                val stream = state.stream
                if (stream != null) StreamScreen(stream, client, graph.decoder) else ConnectScreen(state, client)
                state.pairing?.let { PairingCard(it, client) }
                TestCode(hooks, state.pairing, client)
            }
        }
        if (savedInstanceState == null) hooks.connect?.let(client::connectAddress)
    }
}

/** TEST ONLY: types the hook's code once, the first time the card asks for one. */
@Composable
private fun TestCode(hooks: TestHooks, pairing: PairingUi?, client: StreamClient) {
    val code = hooks.code ?: return
    var typed by remember { mutableStateOf(false) }
    LaunchedEffect(pairing?.step) {
        if (!typed && pairing?.step == PairingUi.Step.CODE) {
            typed = true
            client.submitCode(code)
        }
    }
}
