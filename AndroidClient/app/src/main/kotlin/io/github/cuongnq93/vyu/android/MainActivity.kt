package io.github.cuongnq93.vyu.android

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cuongnq93.vyu.android.session.PairingUi
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.ui.ConnectScreen
import io.github.cuongnq93.vyu.android.ui.Gallery
import io.github.cuongnq93.vyu.android.ui.LinkConfirm
import io.github.cuongnq93.vyu.android.ui.PairingCard
import io.github.cuongnq93.vyu.android.ui.StreamScreen
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.VyuTheme
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.protocol.policy.LinkOffers
import io.github.cuongnq93.vyu.protocol.policy.PairingTab

class MainActivity : ComponentActivity() {
    private val graph get() = (application as VyuApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val hooks = TestHooks.from(intent)
        // TEST ONLY (vyuOrient): the photographs of each arrangement hold the phone one way. The
        // activity is not recreated (configChanges), so this only turns the window.
        when (hooks.orient) {
            "portrait" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "landscape" -> requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        val client = graph.client
        if (hooks.serviceType != null || hooks.dialLoopback || hooks.tapRow != null || hooks.holdCommands || hooks.tapRemote) {
            client.useTestHooks(hooks.serviceType, hooks.dialLoopback, hooks.tapRow, hooks.holdCommands, hooks.tapRemote)
        }
        // TEST ONLY: null in every build but Vyu check, and then only with the extra.
        graph.decoder.testMaxWidth = hooks.decoderMaxWidth
        setContent {
            VyuTheme(dark = when (hooks.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }) {
                val state by client.state.collectAsStateWithLifecycle()
                val stream = state.stream
                if (stream != null) StreamScreen(stream, client, graph.decoder, graph.prefs, hooks) else if (BuildConfig.TEST_HOOKS && hooks.gallery) Gallery() else ConnectScreen(state, client, graph.prefs)
                state.pairing?.let { PairingCard(it, client, graph.prefs) }
                state.linkOffer?.let { LinkConfirm(it, client, state.stream?.macName) }
                TestCode(hooks, state.pairing, client)
                TestPassword(hooks, state.pairing, client)
                val view = LocalView.current
                LaunchedEffect(client) { client.paired.collect { view.haptic(Haptic.CONFIRM) } }
            }
        }
        if (savedInstanceState == null) hooks.connect?.let(client::connectAddress)
        // TEST ONLY: the Add a Mac sheet, and with a password its button.
        if (savedInstanceState == null) hooks.addMac?.let { address ->
            client.openAddMac()
            hooks.password?.let { client.addMac(address, PairingTab.PASSWORD, it.toCharArray(), "") }
        }
        // A vyu://pair link: offered behind a confirmation, never dialed by itself. Only on a cold start
        // (a recreated activity is handed the same intent again), and the link leaves the intent once read.
        // A launch from the recents list hands back the intent that first started the task: no offer for that.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) takeLink(intent)
    }

    // singleTask: a link while the app is open arrives here, offered the same way (a second one replaces the first).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeLink(intent)
    }

    private fun takeLink(intent: Intent?) {
        val link = LinkOffers.fromIntent(intent?.action, intent?.dataString) ?: return
        // The link holds a secret: it does not stay in the intent the system may hand back later.
        intent?.data = null
        graph.client.offerLink(link)
    }

    // Folding, unfolding and turning do not recreate the activity (configChanges), so these are the app leaving and coming back.
    override fun onStart() {
        super.onStart()
        graph.client.onForeground()
    }

    override fun onStop() {
        graph.client.onBackground()
        super.onStop()
    }
}

/**
 * TEST ONLY: types the hook's code once, the first time the card asks for one. A card that has not asked
 * the Mac yet (a Mac that takes a password opens on its Password tab) is asked for its code first: the
 * hook gives a code, so the test wants the code.
 */
@Composable
private fun TestCode(hooks: TestHooks, pairing: PairingUi?, client: StreamClient) {
    val code = hooks.code ?: return
    var typed by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(pairing?.step) {
        if (typed) return@LaunchedEffect
        when (pairing?.step) {
            // Once: a Mac that refuses the ask is not asked again and again.
            PairingUi.Step.PASSWORD, PairingUi.Step.ASK -> if (!asked) {
                asked = true
                client.selectPairingTab(PairingTab.CODE)
                client.askForCode()
            }
            PairingUi.Step.CODE -> {
                typed = true
                client.submitCode(code)
            }
            else -> Unit
        }
    }
}

/**
 * TEST ONLY: types the hook's password once, the first time the card is at its Password step (not with
 * vyuAddMac, which submits it in the sheet), and picks the hook's tab the first time a card is open.
 */
@Composable
private fun TestPassword(hooks: TestHooks, pairing: PairingUi?, client: StreamClient) {
    var tabbed by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf(false) }
    LaunchedEffect(pairing?.step) {
        if (pairing == null) return@LaunchedEffect
        if (!tabbed) {
            tabbed = true
            when (hooks.pairingTab) {
                "code" -> client.selectPairingTab(PairingTab.CODE)
                "password" -> client.selectPairingTab(PairingTab.PASSWORD)
            }
        }
        val password = hooks.password ?: return@LaunchedEffect
        if (typed || hooks.addMac != null) return@LaunchedEffect
        if (pairing.step == PairingUi.Step.PASSWORD) {
            typed = true
            client.submitPassword(password.toCharArray())
        }
    }
}
