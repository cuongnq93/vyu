package app.sill.android.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.sill.android.R
import app.sill.android.TAG
import app.sill.android.discovery.NsdBrowser
import app.sill.protocol.Outcome
import app.sill.protocol.client.ClosedAfterHandshakeException
import app.sill.protocol.client.LinkSecond
import app.sill.protocol.client.LiveSession
import app.sill.protocol.client.PairingClient
import app.sill.protocol.input.PadAnchor
import app.sill.protocol.input.PointerSprite
import app.sill.protocol.input.TextScale
import app.sill.protocol.model.AppInfo
import app.sill.protocol.model.Goodbye
import app.sill.protocol.model.HostSettingsChange
import app.sill.protocol.model.HostSettingsState
import app.sill.protocol.model.InputEvent
import app.sill.protocol.model.InputEventSerializer
import app.sill.protocol.model.LaunchApp
import app.sill.protocol.model.MacPointer
import app.sill.protocol.model.PairResult
import app.sill.protocol.model.StreamSource
import app.sill.protocol.model.StreamSourceSerializer
import app.sill.protocol.model.Viewport
import app.sill.protocol.model.WindowCommand
import app.sill.protocol.model.WindowList
import app.sill.protocol.model.WireJson
import app.sill.protocol.pairing.AddressParser
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.pairing.RecognitionTag
import app.sill.protocol.pairing.SafeText
import app.sill.protocol.policy.AutoDesktop
import app.sill.protocol.policy.ConnectRows
import app.sill.protocol.policy.FoundRow
import app.sill.protocol.policy.GoodbyePolicy
import app.sill.protocol.policy.ImageLimits
import app.sill.protocol.policy.KeepNewest
import app.sill.protocol.policy.OpenDoorKeys
import app.sill.protocol.policy.RowStatus
import app.sill.protocol.policy.RowStatuses
import app.sill.protocol.policy.StatusAction
import app.sill.protocol.policy.ReconnectPolicy
import app.sill.protocol.policy.RefusalSuspicion
import app.sill.protocol.policy.RowKey
import app.sill.protocol.policy.RowKeys
import app.sill.protocol.policy.RowLabel
import app.sill.protocol.policy.RowPolicy
import app.sill.protocol.saved.PinSet
import app.sill.protocol.saved.SavedMac
import app.sill.protocol.saved.SavedMacs
import app.sill.protocol.saved.SavedMacsFile
import app.sill.protocol.saved.hostPort
import app.sill.protocol.tls.DeviceCredentials
import app.sill.protocol.tls.PinMismatchException
import app.sill.protocol.tls.SillTls
import app.sill.protocol.wire.ImageBlob
import app.sill.protocol.wire.Kind
import app.sill.protocol.wire.MessageReader
import app.sill.protocol.wire.ParameterSets
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's one connection to a Mac, for the life of the process (spec §3, §6–§8, §12): it finds,
 * dials, pairs, runs the session, reconnects at home and says on [state] what the screens show.
 * Every public function and every change of state runs on the main thread; blocking work runs on
 * Dispatchers.IO; the session's reader thread hands video straight to [video] and posts everything
 * else here.
 */
class StreamClient(
    context: Context,
    private val credentials: DeviceCredentials,
    private val store: SavedMacsFile,
    private val device: DeviceInfo,
    private val video: VideoSink,
    private val browser: NsdBrowser,
) {
    private val res = context.resources
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val storeQueue = Dispatchers.IO.limitedParallelism(1)
    private val pairing = PairingClient(credentials, device.name, device.model)

    private val _state = MutableStateFlow(UiState())
    private val _paired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** One emission each time a code is accepted and the session opens: the screen's CONFIRM haptic (never on a cancel). */
    val paired: SharedFlow<Unit> = _paired
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Who moved the Mac's pointer last, and what the sprite shows (kinds 14 and 26). */
    private val pointerController = PointerController()

    /** Where the pointer sprite's tip goes, a fraction of the frame, or null to hide it. */
    val pointer: StateFlow<PointerSprite?> = pointerController.pointer

    /** The Mac's cursor (kind 14), or null for the built-in arrow. */
    val cursorShape: StateFlow<CursorShapeUi?> = pointerController.cursorShape

    private var saved: SavedMacs = store.load()

    /** Where a dial goes, and what is known of the Mac there. */
    private data class Target(
        /** Unresolved for an address that is looked up as it is dialed (a saved Mac's, which may be a name). */
        val address: InetSocketAddress,
        /** [hostPort] of the address: what [SavedMac.worked] keeps. */
        val label: String,
        /** What the screens call the Mac until a window list names it. */
        val name: String,
        val mac: SavedMac?,
        /** The key to pin: a saved Mac's; null takes any P-256 key (an open door), unless [byKey]. */
        val pin: ByteArray?,
        val rowName: String? = null,
        /**
         * A typed address no saved Mac was reached at: the session takes the key of any trusted saved
         * Mac (PinSet, as it is dialed) and is that Mac's; a key none of them has, and it asks.
         */
        val byKey: Boolean = false,
        /** Where else the saved Mac was reached, tried in turn when [address] fails before its key answers (ConnectRows.dialList). */
        val fallbacks: List<Pair<String, Int>> = emptyList(),
        /** The guest's Mac (GuestMac): pinned to its key, saved nowhere. */
        val guest: Boolean = false,
    ) {
        /** What the dial is, as far as its pin goes: a saved Mac's, a typed address's key set, or an open door's. */
        val door: OpenDoorKeys.Door get() = OpenDoorKeys.door(saved = mac != null, byKey = byKey, guest = guest)
    }

    /** One session, from its dial to its end. */
    private class Live(
        /** Where it dials; once the dial is done, the address that reached the Mac and, for a key-set dial, the Mac whose key answered. */
        var target: Target,
    ) {
        private val dialLock = Any()
        private var dial: SillTls.Dial? = null
        private var cancelled = false
        var session: LiveSession? = null
        var windowList: WindowList? = null
        var goodbye: Goodbye? = null
        var noAnswer: Job? = null
        var desktopAsk: Job? = null
        var seconds = 0

        /** How this device reaches the Mac, read as the session connects (the Settings panel's connection line). */
        var routeWord: String? = null

        /** The dial for the next address (a saved Mac's walk dials several in turn); after [cancelDial], one that fails at once. */
        fun newDial(): SillTls.Dial = synchronized(dialLock) { SillTls.Dial().also { d -> dial = d; if (cancelled) d.cancel() } }

        val isCancelled: Boolean get() = synchronized(dialLock) { cancelled }

        /** Thread-safe: the address being dialed fails at once, and no other is tried. */
        fun cancelDial() = synchronized(dialLock) {
            cancelled = true
            dial?.cancel()
        }
    }

    /** What a session dial came to: its session or why not, and its target as far as it got. */
    private class Dialed(val target: Target, val session: LiveSession? = null, val error: Throwable? = null)

    /** A Mac showing its code for [target]: the key that answered the ask, which the code's connection pins. */
    private class Asked(val target: Target, val macKey: ByteArray)

    /** The automatic reconnect to one Mac (ReconnectPolicy), while the app is in front. */
    private class Reconnect(val target: Target) {
        var dials = 0
        var lastDialAt = 0L
        var listed = false
        var job: Job? = null
    }

    private class NoAnswerException : IOException("no window list within 10 s")

    @Volatile private var live: Live? = null
    private var asked: Asked? = null
    private var pairingJob: Job? = null
    private var pairingDial: SillTls.Dial? = null
    private var viewport: Pair<Double, Double>? = null
    private val autoDesktop = AutoDesktop()
    private val suspicion = RefusalSuspicion()
    private val connectivity: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

    /** The Mac's streaming settings on the live session (kinds 16 and 17), onto the stream screen's state. */
    private val hostSettings = HostSettingsController(
        scope, res,
        macName = { _state.value.stream?.macName ?: live?.target?.name.orEmpty() },
        worstRoundTripMs = { live?.session?.worstRoundTripMs ?: 0L },
    ) { ui -> _state.update { s -> s.stream?.let { s.copy(stream = it.copy(settings = ui)) } ?: s } }

    /** Macs that may no longer know this device: the next connection to one asks first. */
    private val suspected = HashSet<String>()

    /** The key each open door's session saw, which its automatic redials pin (the security review's A1). */
    private val openKeys = OpenDoorKeys()

    private var reconnect: Reconnect? = null

    /**
     * The Mac whose session the background closed (onStop), or whose dial a code check or a lookup
     * finishing in the background held back ([open]): dialed again in front (onStart).
     */
    private var resume: Target? = null
    private var foreground = false
    private var found: List<NsdBrowser.Found> = emptyList()

    /** When the browser last started (elapsedRealtime), while it runs: the saved rows wait for the network's first 3 s (ConnectRows). */
    private var browsingSince: Long? = null
    private var savedRowsJob: Job? = null

    // TEST ONLY (Sill check, useTestHooks).
    private var dialLoopback = false
    private var tapRowHook: String? = null
    private var holdCommands = false

    init {
        scope.launch {
            browser.found.collect { list ->
                found = list
                refreshRows()
                rowsChanged()
            }
        }
    }

    // The screens call these, on the main thread.

    /**
     * "Connect by address": host[:port], always TLS (spec §6). An address a saved Mac was reached at
     * opens its session pinned; any other is dialed taking any trusted saved Mac's key, and asks only
     * when another key answers.
     */
    fun connectAddress(text: String) {
        val parsed = when (val r = AddressParser.parse(text.trim())) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> return status(res.getString(R.string.status_bad_address))
        }
        dialHost(parsed.host, parsed.port ?: DEFAULT_PORT, macID = null)
    }

    /**
     * A row (spec §6–§7, §12): a network row's paired Mac's session, an ask, an open door's session,
     * or why not; a saved row ("remote:‹macID›") dials each address its Mac was reached at in turn.
     */
    fun tapRow(key: String) {
        _state.update { it.copy(statusAction = null) }
        val parsed = RowKeys.parse(key) ?: return
        if (parsed is RowKey.Remote) {
            val mac = saved.byMacID(parsed.macID)
            val to = mac?.let(ConnectRows::dialList).orEmpty()
            if (mac != null && to.isNotEmpty()) {
                // One that may no longer know this device asks where it was last reached, as before.
                if (mac.revoked || mac.macID in suspected) {
                    Log.i(TAG, "rows: ${mac.name} is not on this network; asking where it was last reached")
                    return dialHost(to[0].first, to[0].second, mac.macID)
                }
                Log.i(TAG, "rows: ${mac.name} is not on this network; dialing the ${to.size} addresses it was reached at")
                stopReconnect()
                cancelPairing(quietly = true)
                return open(savedTarget(mac, to))
            }
        }
        val name = (parsed as? RowKey.Lan)?.serviceName ?: return
        val f = found.firstOrNull { it.name == name } ?: return
        stopReconnect()
        cancelPairing(quietly = true)
        val address = dialAddress(f)
        val label = hostPort(address.address.hostAddress ?: f.name, address.port)
        when (val l = RowPolicy.label(FoundRow(f.name, f.txt), saved)) {
            is RowLabel.Paired -> {
                val mac = l.mac
                if (mac.macID in suspected) {
                    ask(Target(address, label, f.name, mac, mac.fingerprintBytes, f.name))
                } else {
                    open(Target(address, label, mac.name, mac, mac.fingerprintBytes, f.name))
                }
            }
            is RowLabel.NotPaired -> ask(Target(address, label, f.name, l.revoked, l.revoked?.fingerprintBytes, f.name))
            // A tap takes any key at an open door; the session keeps the key that answers, and its reconnect pins it (OpenDoorKeys).
            RowLabel.Open -> open(Target(address, label, f.name, null, null, f.name))
            RowLabel.NeedsUpdate -> status(res.getString(R.string.status_needs_update, f.name))
            is RowLabel.Guest -> open(Target(address, label, l.guest.name, null, l.guest.fingerprint.copyOf(), f.name, guest = true))
        }
    }

    /** The pairing card's code (spec §7 step 3): checked here first, then proved to the Mac. */
    fun submitCode(input: String) {
        val a = asked ?: return
        val code = when (val c = PairingCode.check(input)) {
            is PairingCode.Check.Ok -> c.code
            PairingCode.Check.Length -> return pairingStep(PairingUi.Step.CODE, res.getString(R.string.pair_code_length))
            PairingCode.Check.Typo -> return pairingStep(PairingUi.Step.CODE, res.getString(R.string.pair_code_typo))
        }
        pairingStep(PairingUi.Step.CHECKING, null)
        val dial = SillTls.Dial().also { pairingDial = it }
        pairingJob = scope.launch {
            val answer = withContext(Dispatchers.IO) { runCatching { pairing.pairWithCode(a.target.address, a.macKey, code, dial) } }
            if (pairingDial !== dial) return@launch
            pairingDial = null
            answer.fold({ onCodeAnswer(a, it) }, { onPairingError(a.target, it) })
        }
    }

    /** The card's Cancel: the Mac takes its code down if it showed one (spec §7 step 6). */
    fun cancelPairing() = cancelPairing(quietly = false)

    fun select(source: StreamSource) {
        if (holdCommands && source is StreamSource.Window) return held("select window ${source.id}")
        autoDesktop.userPicked(SystemClock.elapsedRealtime())
        live?.session?.send(Kind.SELECT_SOURCE, StreamSourceSerializer, source)
    }

    /**
     * The Apps drawer's closed app (spec §11): the Mac opens it without taking focus, then streams its
     * first window itself, so this counts as a pick and no automatic Desktop request may follow it.
     */
    fun launch(bundleID: String) {
        if (holdCommands) return held("launch $bundleID")
        autoDesktop.userPicked(SystemClock.elapsedRealtime())
        live?.session?.send(Kind.LAUNCH_APP, LaunchApp.serializer(), LaunchApp(bundleID))
    }

    /** A window's light (close, minimize, full screen): the Mac presses the window's own button through Accessibility. */
    fun windowCommand(id: Long, action: WindowCommand.Action) {
        if (holdCommands) return held("window $id ${action.name}")
        live?.session?.send(Kind.WINDOW_COMMAND, WindowCommand.serializer(), WindowCommand(id, action))
    }

    /** TEST ONLY: what the test host would do to this Mac's real windows and apps, logged and never sent. */
    private fun held(what: String) {
        Log.i(TAG, "held: $what")
    }

    fun sendInput(events: List<InputEvent>) {
        val s = live?.session ?: return
        for (e in events) s.send(Kind.INPUT, InputEventSerializer, e)
        // Every input hands this device the pointer; the count it raised is what kind 26 is judged against.
        pointerController.onSent(events)
    }

    /**
     * A Settings panel row (spec §10): its field set to an absolute value. Sent only when it changes
     * what the panel shows, and never before the session's first kind 16 (HostSettingsLedger).
     */
    fun changeSettings(change: HostSettingsChange) {
        val out = hostSettings.pick(change) ?: return
        live?.session?.send(Kind.CHANGE_SETTINGS, HostSettingsChange.serializer(), out)
    }

    /** The picture's panel in dp (spec §10): sent now while a session runs, else when one starts. */
    fun viewport(widthDp: Double, heightDp: Double) {
        val v = widthDp to heightDp
        if (v == viewport) return
        viewport = v
        sendViewport()
    }

    /** The layout has the on-screen trackpad (Tasks 11–12: every layout but the landscape bar), the only place this device's own pointer shows. */
    fun setPortraitPointer(portrait: Boolean) = pointerController.setPortrait(portrait)

    /** Where a trackpad stroke carries on from, and the count PadCursor compares to go on from it again. */
    fun padAnchor(): PadAnchor = pointerController.anchor()

    /** The trackpad's cursor, a fraction of the frame: this device's own pointer. The trackpad calls it with the move it sends. */
    fun setOwnPointer(x: Double, y: Double) = pointerController.setOwn(x, y)

    /** Disconnect: no word to the Mac, and no reconnect. */
    fun disconnect() {
        val name = _state.value.stream?.macName
        stopReconnect()
        stopLive()
        Log.i(TAG, "session: disconnected by this device")
        toConnect(name?.let { res.getString(R.string.status_disconnected, it) })
    }

    /**
     * The activity is in front (onStart): a session the background closed comes back under the stream
     * screen's line (spec §8); a dial the background held back goes from the connect screen.
     */
    fun onForeground() {
        foreground = true
        val t = resume
        resume = null
        when {
            t == null -> updateBrowsing()
            _state.value.stream != null -> {
                Log.i(TAG, "lifecycle: in front again; reconnecting to ${t.name}")
                startReconnect(t, 0)
            }
            else -> {
                Log.i(TAG, "lifecycle: in front again; dialing ${t.name}")
                updateBrowsing()
                open(t)
            }
        }
    }

    /** The activity left the screen (onStop): the session closes without a word, and nothing dials until it is back. */
    fun onBackground() {
        foreground = false
        val t = live?.target ?: reconnect?.target
        if (t != null) {
            if (_state.value.stream != null) resume = t else status(null)
            stopReconnect()
            stopLive()
            Log.i(TAG, "lifecycle: in the background; the session is closed")
        }
        updateBrowsing()
    }

    /**
     * TEST ONLY (Sill check): browse another service type, dial rows on this device's loopback (adb
     * reverse), tap a row once it is listed, and hold back what a test host would do to this Mac's
     * real windows and apps (a window picked, a window's light, an app launched: logged, never sent).
     */
    fun useTestHooks(serviceType: String?, dialLoopback: Boolean, tapRow: String?, holdCommands: Boolean) {
        serviceType?.let { browser.serviceType = it }
        this.dialLoopback = dialLoopback
        tapRowHook = tapRow
        this.holdCommands = holdCommands
        if (holdCommands) Log.i(TAG, "test hooks: window picks, window commands and launches are held")
    }

    /**
     * Looks [host] up off the main thread, then dials it (connectAddress, a saved row that asks): the
     * session of the saved Mac [macID] names, else of one reached at this address, pinned to its key;
     * a Mac that may no longer know this device, or one that removed it, asks first; none, and the
     * session takes any trusted saved Mac's key (byKey: a Mac paired at home, at its Tailscale
     * address), asking only when another key answers (open, ended).
     */
    private fun dialHost(host: String, port: Int, macID: String?) {
        stopReconnect()
        cancelPairing(quietly = true)
        status(res.getString(R.string.status_connecting, macID?.let { saved.byMacID(it)?.name } ?: host))
        scope.launch {
            val address = withContext(Dispatchers.IO) {
                try {
                    InetSocketAddress(InetAddress.getByName(host), port)
                } catch (e: IOException) {
                    null
                }
            } ?: return@launch status(res.getString(R.string.status_no_such_host, host))
            val label = hostPort(host, port)
            val mac = macID?.let(saved::byMacID) ?: saved.byAddress(label)
            when {
                mac != null && !mac.revoked && mac.macID !in suspected -> open(Target(address, label, mac.name, mac, mac.fingerprintBytes))
                mac != null -> ask(Target(address, label, mac.name, mac, mac.fingerprintBytes))
                else -> open(Target(address, label, host, null, null, byKey = true))
            }
        }
    }

    // Pairing (spec §7).

    private fun ask(target: Target) {
        // A saved row's walk may still hold a dial: it must never open a session under this pairing card.
        stopLive()
        cancelPairing(quietly = true)
        _state.update { it.copy(status = null, pairing = PairingUi(target.name, PairingUi.Step.ASKING)) }
        Log.i(TAG, "pairing: asking ${target.name} at ${target.label}")
        val dial = SillTls.Dial().also { pairingDial = it }
        pairingJob = scope.launch {
            val answer = withContext(Dispatchers.IO) {
                runCatching {
                    val first = pairing.ask(target.address, target.pin, dial)
                    // busy: once more, quietly.
                    if (first is PairingClient.Answer.Refused && first.reason == PairResult.BUSY) pairing.ask(target.address, target.pin) else first
                }
            }
            if (pairingDial !== dial) return@launch
            pairingDial = null
            answer.fold({ onAsked(target, it) }, { onPairingError(target, it) })
        }
    }

    private fun onAsked(target: Target, answer: PairingClient.Answer) {
        if (answer !is PairingClient.Answer.Refused) return endPairing(res.getString(R.string.pair_incomplete))
        when (answer.reason) {
            // closed: a remote door, which takes no ask; its code is typed for this address (spec §6).
            PairResult.SHOWN, PairResult.CLOSED -> {
                asked = Asked(target, answer.macFingerprint)
                Log.i(TAG, "pairing: card for ${target.name}")
                pairingStep(PairingUi.Step.CODE, null)
            }
            PairResult.OPEN_ON_MAC -> endPairing(res.getString(R.string.pair_open_on_mac, target.name))
            PairResult.LOCKED -> endPairing(res.getString(R.string.pair_locked, target.name))
            else -> endPairing(refusal(target, answer))
        }
    }

    private fun onCodeAnswer(a: Asked, answer: PairingClient.Answer) {
        when (answer) {
            is PairingClient.Answer.Paired -> {
                val mac = SavedMac(
                    macID = answer.macID,
                    fingerprint = Base64Url.encode(answer.macFingerprint),
                    name = answer.name,
                    recognitionKey = Base64Url.encode(answer.recognitionKey),
                    bonjourName = a.target.rowName,
                    pairedAt = now(),
                    // Pairing again (the Mac ID is its key's): where that key was reached before still reaches it.
                    worked = saved.byMacID(answer.macID)?.reached.orEmpty(),
                ).reachedAt(a.target.label)
                save(saved.paired(mac))
                suspected.remove(mac.macID)
                asked = null
                _state.update { it.copy(pairing = null) }
                Log.i(TAG, "pairing: paired with ${mac.name} (${mac.macID})")
                _paired.tryEmit(Unit)
                open(a.target.copy(name = mac.name, mac = mac, pin = answer.macFingerprint))
            }
            // The 12-digit code never lets a guest in; the password path is a later task's.
            is PairingClient.Answer.Guest -> endPairing(res.getString(R.string.pair_incomplete))
            is PairingClient.Answer.Refused -> if (answer.reason == PairResult.CODE) {
                val left = answer.triesLeft
                pairingStep(
                    PairingUi.Step.CODE,
                    if (left != null) res.getQuantityString(R.plurals.pair_wrong_code_tries, left, left) else res.getString(R.string.pair_wrong_code),
                )
            } else {
                endPairing(refusal(a.target, answer))
            }
            is PairingClient.Answer.Invalid -> {
                Log.i(TAG, "pairing: incomplete (${answer.why})")
                endPairing(res.getString(R.string.pair_incomplete))
            }
        }
    }

    /** A refusal in this build's words, else the Mac's own. */
    private fun refusal(target: Target, answer: PairingClient.Answer.Refused): String = when (answer.reason) {
        PairResult.EXPIRED -> res.getString(R.string.pair_expired, target.name)
        PairResult.STOPPED -> res.getString(R.string.pair_stopped, target.name)
        PairResult.CLOSED -> res.getString(R.string.pair_closed, target.name)
        PairResult.BUSY -> res.getString(R.string.pair_busy, target.name)
        else -> answer.message ?: res.getString(R.string.pair_incomplete)
    }

    private fun onPairingError(target: Target, e: Throwable) {
        Log.i(TAG, "pairing: ${e::class.simpleName}: ${e.message}")
        endPairing(res.getString(if (e is PinMismatchException) R.string.status_not_that_mac else R.string.status_unreachable, target.name))
    }

    private fun pairingStep(step: PairingUi.Step, error: String?) {
        _state.update { s -> s.copy(pairing = s.pairing?.copy(step = step, error = error)) }
    }

    private fun endPairing(words: String) {
        asked = null
        _state.update { it.copy(pairing = null, status = words) }
    }

    private fun cancelPairing(quietly: Boolean) {
        pairingDial?.cancel()
        pairingDial = null
        pairingJob?.cancel()
        pairingJob = null
        val a = asked
        asked = null
        if (a != null) scope.launch(Dispatchers.IO) { runCatching { pairing.cancel(a.target.address, a.macKey) } }
        _state.update { if (quietly) it.copy(pairing = null) else it.copy(pairing = null, status = null) }
    }

    // The session (spec §8).

    /**
     * [reconnecting]: a reconnect's dial, under the stream screen's line rather than the connect
     * screen's status. Nothing dials in the background (spec §8): a code check or an address lookup
     * that finishes after onStop leaves its Mac to [onForeground]. The first launch's address hook
     * (onCreate, before onStart) is no exception in practice: its lookup comes back to the main
     * thread after the launch has run onStart; were it ever sooner, onStart would dial it.
     */
    private fun open(target: Target, reconnecting: Boolean = false) {
        if (!foreground) {
            resume = target
            Log.i(TAG, "session: ${target.name} is dialed once the app is in front")
            return
        }
        // The keys a typed address may answer with, as it is dialed; none trusted, and it asks, as before.
        val keys = if (target.byKey) PinSet.trusted(saved, suspected) else emptyList()
        if (target.byKey && keys.isEmpty()) return ask(target.copy(byKey = false))
        stopLive()
        val l = Live(target)
        live = l
        if (!reconnecting) status(res.getString(R.string.status_connecting, target.name))
        val also = when {
            target.byKey -> " (any of ${keys.size} saved Macs' keys)"
            target.fallbacks.isNotEmpty() -> " (then ${target.fallbacks.joinToString { (h, p) -> hostPort(h, p) }})"
            else -> ""
        }
        Log.i(TAG, "session: dialing ${target.name} at ${target.label}$also")
        scope.launch {
            val d = withContext(Dispatchers.IO) { dial(l, target, keys) }
            if (live !== l) {
                d.session?.stop()
                return@launch
            }
            l.target = d.target
            if (target.byKey && d.target.mac != null) Log.i(TAG, "session: ${target.label} answered with the key of ${d.target.name} (${d.target.mac.macID})")
            val s = d.session ?: return@launch ended(l, d.error)
            l.session = s
            // An open door's session keeps the key it saw: every automatic redial of it is pinned to that key.
            openKeys.sessionUp(l.target.door, l.target.pin, l.target.rowName, s.macFingerprint)?.let { kept ->
                l.target = l.target.copy(pin = kept)
                Log.i(TAG, "session: ${l.target.name} lets any device in; its reconnect pins the key this session saw")
            }
            s.start()
            l.noAnswer = scope.launch {
                delay(FIRST_LIST_MS)
                if (live === l && l.windowList == null) ended(l, NoAnswerException())
            }
        }
    }

    /**
     * Blocking, on Dispatchers.IO: [target]'s session at its address, then at each of its fallbacks in
     * turn while one fails before the Mac's key answers (each but the last given [WALK_HANDSHAKE_MS]
     * to connect and shake hands); a key-set dial ([Target.byKey]) takes any of [keys] and names the
     * Mac whose key answered. A failure that shows the Mac's key answered (it closed at once, or chose
     * another protocol) ends the walk there. Told when all fail: the first failure that is not a key
     * mismatch, else the last.
     */
    private fun dial(l: Live, target: Target, keys: List<SavedMac>): Dialed {
        // Never a key-set dial with no keys: a null pin takes any key.
        if (target.byKey && keys.isEmpty()) return Dialed(target, error = PinMismatchException(ByteArray(0), null))
        val pin = if (target.byKey) keys.first().fingerprintBytes else target.pin
        val alsoAccept = if (target.byKey) keys.drop(1).map { it.fingerprintBytes } else emptyList()
        val tries = listOf(target.copy(fallbacks = emptyList())) + target.fallbacks.map { (host, port) ->
            target.copy(address = InetSocketAddress.createUnresolved(host, port), label = hostPort(host, port), fallbacks = emptyList())
        }
        var told: Dialed? = null
        for ((i, t) in tries.withIndex()) {
            if (l.isCancelled) break
            val last = i == tries.lastIndex
            var at = t
            try {
                val address = if (t.address.isUnresolved) InetSocketAddress(InetAddress.getByName(t.address.hostString), t.address.port) else t.address
                at = t.copy(address = address)
                val s = LiveSession.open(
                    address, credentials, pin, device.hello(), device.label, listener(l), l.newDial(), alsoAccept = alsoAccept,
                    connectTimeoutMs = if (last) SillTls.CONNECT_TIMEOUT_MS else WALK_HANDSHAKE_MS,
                )
                val named = named(at, keys, s.macFingerprint)
                if (named == null) s.stop() else return Dialed(named, s)
                // The pin set takes no other key; were one to answer, it is no saved Mac's.
                throw PinMismatchException(s.macFingerprint, null)
            } catch (e: Exception) {
                val keyAnswered = e is ClosedAfterHandshakeException || e is SillTls.AlpnMismatchException
                val failure = Dialed(if (e is ClosedAfterHandshakeException) named(at, keys, e.macFingerprint) ?: at else at, error = e)
                if (keyAnswered) return failure
                if (told == null || told.error is PinMismatchException) told = failure
                if (!last && !l.isCancelled) Log.i(TAG, "session: ${t.name} at ${t.label}: ${e::class.simpleName}: ${e.message}; trying ${tries[i + 1].label}")
            }
        }
        return told ?: Dialed(target, error = IOException("cancelled"))
    }

    /** [t] as the Mac whose key [fingerprint] is, for a key-set dial (null when none of [keys] has it); any other target as it is. */
    private fun named(t: Target, keys: List<SavedMac>, fingerprint: ByteArray): Target? {
        if (!t.byKey) return t
        val mac = PinSet.answering(keys, fingerprint) ?: return null
        return t.copy(name = mac.name, mac = mac, pin = mac.fingerprintBytes, byKey = false)
    }

    /** A saved Mac's session at each address of [to] (ConnectRows.dialList, not empty) in turn, pinned to its key. */
    private fun savedTarget(mac: SavedMac, to: List<Pair<String, Int>>, rowName: String? = null): Target {
        val (host, port) = to.first()
        return Target(InetSocketAddress.createUnresolved(host, port), hostPort(host, port), mac.name, mac, mac.fingerprintBytes, rowName, fallbacks = to.drop(1))
    }

    private fun listener(l: Live) = object : LiveSession.Listener {
        override fun onMessage(message: MessageReader.Message) {
            if (live !== l) return
            when (message.header.kind) {
                Kind.FRAME -> video.frame(message.header, message.payload, message.length)
                Kind.PARAMETER_SETS -> ParameterSets.decode(message.payload)?.let(video::parameterSets)
                Kind.THUMBNAIL -> {
                    val t = ImageBlob.decodeThumbnail(message.payload) ?: return
                    val image = MacImages.decode(t.jpeg, ImageLimits.Kind.THUMBNAIL)?.asImageBitmap() ?: return
                    scope.launch { thumbnail(l, t.windowID, image) }
                }
                // Decoded here, as a thumbnail is: a hundred or so come at once when a session starts.
                Kind.APP_ICON -> {
                    val icon = ImageBlob.decodeIcon(message.payload) ?: return
                    val image = MacImages.decode(icon.png, ImageLimits.Kind.ICON)?.asImageBitmap() ?: return
                    scope.launch { appIcon(l, icon.bundleID, image) }
                }
                Kind.CURSOR_SHAPE -> {
                    val shape = CursorShapeUi.decode(message.payload) ?: return
                    scope.launch { if (live === l) pointerController.onCursorShape(shape) }
                }
                else -> scope.launch { handle(l, message) }
            }
        }

        override fun onSecond(second: LinkSecond) {
            if (++l.seconds % 5 == 0) Log.i(TAG, "link: ${second.fps} fps, frame age ${second.frameAgeMs} ms, rtt ${second.rttMs} ms")
            // A second without a pong keeps the last figure, as LiveSession's worst round trip does.
            if (second.rttMaxMs >= 0) scope.launch { rtt(l, second.rttMaxMs) }
        }

        override fun onEnded(error: Throwable?) {
            scope.launch { ended(l, error) }
        }
    }

    private fun handle(l: Live, m: MessageReader.Message) {
        if (live !== l) return
        when (m.header.kind) {
            Kind.WINDOW_LIST -> WireJson.decode<WindowList>(m.payload)?.let { windowList(l, it) }
            // Judged here, on the main thread where input is sent and counted (sendInput), against the
            // count as it stands now: a report the Mac built before reading this device's latest input is stale.
            Kind.MAC_POINTER -> WireJson.decode<MacPointer>(m.payload)?.let { pointerController.onMacPointer(it, l.session?.inputsSent ?: 0) }
            Kind.GOODBYE -> l.goodbye = WireJson.decode<Goodbye>(m.payload) ?: Goodbye("")
            Kind.APP_LIST -> WireJson.decode<List<AppInfo>>(m.payload)?.let { appList(it) }
            Kind.HOST_SETTINGS -> WireJson.decode<HostSettingsState>(m.payload)?.let(hostSettings::receive)
            else -> Unit // kind 18: plan 4
        }
    }

    private fun windowList(l: Live, list: WindowList) {
        val previous = l.windowList?.active
        val first = l.windowList == null
        l.windowList = list
        val macName = SafeText.label(list.macName).ifEmpty { l.target.name }
        if (first) connected(l, macName, list)
        val listed = list.windows.map { it.id }.toSet()
        _state.update { s ->
            val stream = s.stream ?: StreamUi(macName, settings = hostSettings.ui)
            s.copy(
                stream = stream.copy(
                    macName = macName, windows = list.windows, active = list.active,
                    thumbnails = stream.thumbnails.filterKeys { it in listed }, reconnectLine = null,
                    // A new session's route, and no round trip until it has measured one.
                    routeWord = l.routeWord, rttMs = if (first) null else stream.rttMs,
                ),
            )
        }
        // Connected: the reconnect is over, and the browser rests while the stream shows.
        if (first) {
            stopReconnect()
            updateBrowsing()
        }
        pointerController.setStreaming(list.active != StreamSource.None)
        scheduleDesktop(l, list.active, previous)
    }

    private fun connected(l: Live, macName: String, list: WindowList) {
        l.noAnswer?.cancel()
        suspicion.connected()
        val t = l.target
        t.mac?.let { mac ->
            save(saved.updated(mac.macID) { it.reachedAt(t.label).copy(name = macName, lastConnectedAt = now(), bonjourName = t.rowName ?: it.bonjourName) })
        }
        _state.update { it.copy(status = null, pairing = null) }
        l.routeWord = routeWord()
        hostSettings.sessionStarted()
        Log.i(TAG, "session: connected to $macName, ${list.windows.size} windows, active ${list.active}")
        sendViewport()
    }

    private fun thumbnail(l: Live, windowID: Long, image: ImageBitmap) {
        if (live !== l) return
        // The latest list's windows' thumbnails, and at most ImageLimits.MAX_UNLISTED_THUMBNAILS others.
        val listed = l.windowList?.windows?.mapTo(HashSet()) { it.id }.orEmpty()
        _state.update { s ->
            s.stream?.let { st -> s.copy(stream = st.copy(thumbnails = ImageLimits.thumbnails(st.thumbnails, windowID, image, listed))) } ?: s
        }
    }

    private fun appIcon(l: Live, bundleID: String, image: ImageBitmap) {
        if (live !== l) return
        // At most ImageLimits.MAX_ICONS: the one that came longest ago goes first.
        _state.update { s -> s.stream?.let { st -> s.copy(stream = st.copy(icons = KeepNewest.plus(st.icons, bundleID, image, ImageLimits.MAX_ICONS))) } ?: s }
    }

    /**
     * The Mac's installed apps, in its order (the drawer sorts them); `handle` has already dropped a
     * message from an older session. The host sends them after the session's icons, so the line counts
     * both, as the host's "Catalog →" line does.
     */
    private fun appList(apps: List<AppInfo>) {
        _state.update { s -> s.stream?.let { st -> s.copy(stream = st.copy(apps = apps)) } ?: s }
        Log.i(TAG, "catalog: ${apps.size} apps, ${_state.value.stream?.icons?.size ?: 0} icons")
    }

    /** The Settings panel's round trip: posted once a second, kept only when it changed. */
    private fun rtt(l: Live, ms: Int) {
        if (live !== l) return
        _state.update { s -> s.stream?.takeIf { it.rttMs != ms }?.let { s.copy(stream = it.copy(rttMs = ms)) } ?: s }
    }

    /**
     * "Wi‑Fi" when this device's network is Wi‑Fi as the session connects, else null: the panel's
     * connection line. It is the device's network, not the session's own path (iOS reads the
     * connection's interface): a session through adb reverse still says Wi‑Fi.
     */
    private fun routeWord(): String? {
        val cm = connectivity ?: return null
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return null
        return if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) res.getString(R.string.route_wifi) else null
    }

    /** Nothing streams: the Desktop, by AutoDesktop's rule. A list that repeats while it waits does not cut the wait short. */
    private fun scheduleDesktop(l: Live, active: StreamSource, previous: StreamSource?) {
        if (active != StreamSource.None) {
            l.desktopAsk?.cancel()
            l.desktopAsk = null
            return
        }
        // iOS's autoDesktop leaves alone a window that is still listed after a pick.
        if (previous is StreamSource.Window && l.windowList?.windows?.any { it.id == previous.id } == true) return
        if (l.desktopAsk?.isActive == true) return
        val scheduledAt = SystemClock.elapsedRealtime()
        val wait = autoDesktop.onList(active, previous, scheduledAt, l.session?.worstRoundTripMs ?: 0L) ?: return
        l.desktopAsk = scope.launch {
            delay(wait)
            if (live !== l || l.windowList?.active != StreamSource.None) return@launch
            if (autoDesktop.due(scheduledAt, SystemClock.elapsedRealtime())) {
                Log.i(TAG, "session: nothing streams; asking for the Desktop")
                l.session?.send(Kind.SELECT_SOURCE, StreamSourceSerializer, StreamSource.Desktop)
            }
        }
    }

    /** Aa (spec §11): the Mac fits a streamed window to the picture divided by [scale]; it goes with the viewport, now or when a session starts. */
    fun setScale(scale: Double) {
        if (_state.value.stream?.scale == scale) return
        _state.update { s -> s.stream?.let { s.copy(stream = it.copy(scale = scale)) } ?: s }
        sendViewport()
    }

    private fun sendViewport() {
        val (w, h) = viewport ?: return
        val l = live ?: return
        if (l.windowList == null) return
        val v = Viewport(w, h, scale = _state.value.stream?.scale, fps = device.wantedFps())
        l.session?.send(Kind.VIEWPORT, Viewport.serializer(), v)
        Log.i(TAG, "session: viewport ${w.roundToInt()}×${h.roundToInt()} dp, ${v.fps} fps, scale ${v.scale?.let(TextScale::label) ?: "none"}")
    }

    private fun ended(l: Live, error: Throwable?) {
        if (live !== l) return
        live = null
        l.noAnswer?.cancel()
        l.desktopAsk?.cancel()
        l.session?.stop()
        video.reset()
        pointerController.reset()
        hostSettings.reset()
        val t = l.target
        val connected = l.windowList != null
        val why = error?.let { "${it::class.simpleName}: ${it.message}" } ?: l.goodbye?.let { "goodbye ${it.reason}" } ?: "closed by the Mac"
        Log.i(TAG, "session: ended ($why)")
        val r = reconnect
        if (error is PinMismatchException) {
            stopReconnect()
            return when (OpenDoorKeys.pinRefused(t.door)) {
                // A typed address answered with a key no trusted saved Mac has: it asks, as an unknown Mac's address always has (spec §6).
                OpenDoorKeys.PinRefused.ASK -> {
                    Log.i(TAG, "session: no saved Mac's key answered at ${t.label}; asking")
                    ask(t.copy(byKey = false))
                }
                // An open door's redial, pinned to the key its last session saw, met another key: whatever took the
                // Mac's name or address gets nothing, and a tap on the row connects with any key, as a tap always has.
                OpenDoorKeys.PinRefused.OTHER_KEY -> {
                    Log.i(TAG, "reconnect: another key answered as ${t.name}; not reconnected")
                    toConnect(res.getString(R.string.status_other_key, _state.value.stream?.macName ?: t.name))
                }
                OpenDoorKeys.PinRefused.NOT_THAT_MAC -> toConnect(res.getString(R.string.status_not_that_mac, t.name))
                // Another key answered as the guest's Mac: the guest session is over; nothing is saved, so nothing is marked.
                OpenDoorKeys.PinRefused.GUEST_ENDED -> toConnect(res.getString(R.string.guest_ended, t.name))
            }
        }
        val dropped = !connected && l.goodbye == null && t.mac != null &&
            (error is ClosedAfterHandshakeException || (l.session != null && error !is NoAnswerException))
        if (dropped) {
            if (suspicion.dropped(t.mac.macID)) {
                stopReconnect()
                suspected.add(t.mac.macID)
                return toConnect(res.getString(R.string.status_may_not_know, t.name))
            }
            return if (r != null) dialFailed(r) else open(t)
        }
        if (!connected && l.goodbye == null) {
            if (r != null) return dialFailed(r)
            // A saved Mac's address that is a name the network no longer knows, as the lookup before the dial said.
            if (error is UnknownHostException) return toConnect(res.getString(R.string.status_no_such_host, t.address.hostString))
            return toConnect(res.getString(if (error is NoAnswerException) R.string.status_no_answer else R.string.status_unreachable, t.name))
        }
        val outcome = GoodbyePolicy.outcome(l.goodbye, saved = t.mac != null, guest = t.guest)
        t.mac?.let { mac -> if (outcome.revoke) save(saved.updated(mac.macID) { it.copy(revoked = true) }) }
        val words = outcome.message ?: goodbyeWords(outcome, _state.value.stream?.macName ?: t.name)
        // Removed, or asked to pair: "Pair" taps the Mac's row again, which asks.
        val action = RowStatuses.actionAfter(outcome.words, t.rowName?.let(RowKeys::lan) ?: t.mac?.let { RowKeys.remote(it.macID) })
        if (outcome.reconnect) {
            // A goodbye before the first window list on a reconnect's dial (busy, a notice that asks to come back)
            // continues the reconnect's schedule; starting it over would dial again at once, every time.
            if (!connected && r != null) return dialFailed(r)
            // The plain loss says "Reconnecting…"; a goodbye's own words stay over the picture.
            // A dial made from the connect screen stays there: no empty stream screen.
            if (!connected && r == null && _state.value.stream == null) {
                stopReconnect()
                return toConnect(words, action)
            }
            return startReconnect(t, outcome.firstDialDelayMs, if (outcome.words == GoodbyePolicy.Words.DISCONNECTED) null else words)
        }
        stopReconnect()
        toConnect(words, action)
    }

    private fun goodbyeWords(o: GoodbyePolicy.Outcome, mac: String): String = when (o.words) {
        GoodbyePolicy.Words.DISCONNECTED -> res.getString(R.string.end_disconnected, mac)
        GoodbyePolicy.Words.QUIT -> res.getString(R.string.end_quit, mac)
        GoodbyePolicy.Words.REMOVED -> res.getString(R.string.end_removed, mac)
        GoodbyePolicy.Words.REMOTE_OFF -> res.getString(R.string.end_remote_off, mac)
        GoodbyePolicy.Words.INTERNET_OFF -> res.getString(R.string.end_internet_off, mac)
        GoodbyePolicy.Words.BUSY -> res.getString(R.string.end_busy, mac)
        GoodbyePolicy.Words.PAIRING_REQUIRED -> res.getString(R.string.end_pairing_required, mac)
        GoodbyePolicy.Words.UPDATE -> o.minimumVersion?.let { res.getString(R.string.end_update_version, mac, it) } ?: res.getString(R.string.end_update, mac)
        GoodbyePolicy.Words.GUEST_ENDED -> res.getString(R.string.guest_ended, mac)
        GoodbyePolicy.Words.CLOSED -> res.getString(if (o.reconnect) R.string.end_closed_reconnect else R.string.end_closed, mac)
    }

    private fun stopLive() {
        val l = live ?: return
        live = null
        l.cancelDial()
        l.noAnswer?.cancel()
        l.desktopAsk?.cancel()
        l.session?.stop()
        video.reset()
        pointerController.reset()
        hostSettings.reset()
    }

    // Reconnect (spec §12, ReconnectPolicy).

    private fun startReconnect(target: Target, firstDelayMs: Long, line: String? = null) {
        stopReconnect()
        val r = Reconnect(target)
        reconnect = r
        r.listed = found.any { sameMac(it, target) }
        Log.i(TAG, "reconnect: to ${target.name}")
        val words = line ?: res.getString(R.string.reconnect_line, target.name)
        _state.update { s -> s.copy(status = null, pairing = null, stream = (s.stream ?: StreamUi(target.name)).copy(reconnectLine = words)) }
        updateBrowsing()
        if (foreground) scheduleDial(r, firstDelayMs)
    }

    private fun scheduleDial(r: Reconnect, delayMs: Long) {
        r.job?.cancel()
        r.job = scope.launch {
            delay(delayMs)
            reconnectDial(r)
        }
    }

    private fun reconnectDial(r: Reconnect) {
        if (reconnect !== r || live != null || !foreground) return
        val row = currentTarget(r.target)
        // Never with any key once a session under the row's name saw one (OpenDoorKeys): another key ends the reconnect.
        val target = row.copy(pin = openKeys.redial(row.door, row.pin, row.rowName))
        r.dials++
        r.lastDialAt = SystemClock.elapsedRealtime()
        val pinned = if (target.door == OpenDoorKeys.Door.OPEN && target.pin != null) ", pinned to the key its last session saw" else ""
        Log.i(TAG, "reconnect: dial ${r.dials} to ${target.name} at ${target.label}$pinned")
        open(target, reconnecting = true)
    }

    /** A reconnect dial that did not connect: the next one, or the end. */
    private fun dialFailed(r: Reconnect) {
        if (reconnect !== r) return
        val name = r.target.name
        when (ReconnectPolicy.line(r.dials)) {
            ReconnectPolicy.Line.STOPPED -> return stoppedTrying(r)
            ReconnectPolicy.Line.QUIET -> reconnectLine(res.getString(R.string.reconnect_quiet, name))
            ReconnectPolicy.Line.RECONNECTING -> reconnectLine(res.getString(R.string.reconnect_line, name))
        }
        val wait = ReconnectPolicy.delayAfter(r.dials) ?: return stoppedTrying(r)
        if (foreground) scheduleDial(r, maxOf(0L, r.lastDialAt + wait - SystemClock.elapsedRealtime()))
    }

    private fun stoppedTrying(r: Reconnect) {
        stopReconnect()
        Log.i(TAG, "reconnect: stopped after ${r.dials} dials")
        toConnect(res.getString(R.string.reconnect_stopped, r.target.name))
    }

    private fun stopReconnect() {
        reconnect?.job?.cancel()
        reconnect = null
    }

    private fun reconnectLine(words: String) {
        _state.update { s -> s.stream?.let { s.copy(stream = it.copy(reconnectLine = words)) } ?: s }
    }

    /**
     * Where the reconnect dials now: the Mac's row while this network lists it, else each address the
     * saved Mac was reached at in turn (the newest first: where the session that dropped ran), else
     * where it was reached last.
     */
    private fun currentTarget(t: Target): Target {
        val row = found.firstOrNull { sameMac(it, t) }
        if (row != null) {
            val address = dialAddress(row)
            return t.copy(address = address, label = hostPort(address.address.hostAddress ?: row.name, address.port), rowName = row.name, fallbacks = emptyList())
        }
        val mac = t.mac?.let { saved.byMacID(it.macID) } ?: return t
        val to = ConnectRows.dialList(mac)
        return if (to.isEmpty()) t else savedTarget(mac, to, t.rowName).copy(name = t.name)
    }

    /** A row of [t]'s Mac: a saved Mac's by its tag, an unsaved one by its row's name. */
    private fun sameMac(f: NsdBrowser.Found, t: Target): Boolean {
        val mac = t.mac ?: return f.name == t.rowName
        val tag = f.txt[RecognitionTag.TXT_KEY] ?: return false
        return mac.matchesTag(tag)
    }

    // Rows (spec §6, §12).

    private fun refreshRows() {
        val browsingFor = browsingSince?.let { SystemClock.elapsedRealtime() - it } ?: 0L
        val rows = ConnectRows.rows(found.map { FoundRow(it.name, it.txt) }, saved, browsingFor)
        _state.update { it.copy(rows = rows.map(::rowUi)) }
    }

    private fun rowUi(row: ConnectRows.Row): RowUi = when (row) {
        is ConnectRows.Row.Lan -> {
            val word = when (row.label) {
                is RowLabel.Paired -> R.string.row_paired
                is RowLabel.NotPaired -> R.string.row_not_paired
                RowLabel.Open -> R.string.row_open
                RowLabel.NeedsUpdate -> R.string.row_needs_update
                is RowLabel.Guest -> R.string.row_guest
            }
            RowUi(key = RowKeys.lan(row.found.serviceName), name = row.found.serviceName, word = res.getString(word), status = RowStatuses.of(row.label))
        }
        is ConnectRows.Row.Remote ->
            RowUi(key = RowKeys.remote(row.mac.macID), name = row.mac.name, word = res.getString(R.string.row_remote), status = RowStatus.REMOTE, kind = RowUi.Kind.REMOTE)
    }

    /** The rows changed: a reconnect whose Mac is listed again dials now; Sill check taps its row. */
    private fun rowsChanged() {
        val r = reconnect
        if (r != null) {
            val listed = found.any { sameMac(it, r.target) }
            // Only once the first scheduled dial has run: the quit wait and the back-off stand until then.
            if (listed && !r.listed && r.dials > 0 && live == null && foreground) {
                Log.i(TAG, "reconnect: ${r.target.name} is listed again")
                r.dials = 0 // a row listed afresh starts the schedule again, as iOS does
                scheduleDial(r, 0)
            }
            r.listed = listed
        }
        val prefix = tapRowHook ?: return
        val row = found.firstOrNull { it.name.startsWith(prefix) } ?: return
        tapRowHook = null
        tapRow(RowKeys.lan(row.name))
    }

    private fun dialAddress(f: NsdBrowser.Found): InetSocketAddress =
        if (dialLoopback) InetSocketAddress(InetAddress.getLoopbackAddress(), f.port) else InetSocketAddress(f.host, f.port)

    /**
     * The browser runs while the connect screen shows or a reconnect waits, and only in front. Its
     * start is when the saved rows' 3 s begin; one refresh when they are up shows the saved rows even
     * if the browser never reports anything.
     */
    private fun updateBrowsing() {
        val wanted = foreground && (_state.value.stream == null || reconnect != null)
        if (wanted) browser.start() else browser.stop()
        if (wanted == (browsingSince != null)) return
        savedRowsJob?.cancel()
        savedRowsJob = null
        browsingSince = if (wanted) SystemClock.elapsedRealtime() else null
        if (wanted) {
            savedRowsJob = scope.launch {
                delay(ConnectRows.REMOTE_AFTER_MS)
                refreshRows()
            }
        }
        refreshRows()
    }

    private fun toConnect(words: String?, action: StatusAction? = null) {
        _state.update { UiState(rows = it.rows, status = words, statusAction = action) }
        updateBrowsing()
    }

    private fun status(words: String?) {
        _state.update { it.copy(status = words, statusAction = null) }
    }

    private fun save(macs: SavedMacs) {
        saved = macs
        refreshRows()
        scope.launch(storeQueue) {
            try {
                store.save(macs)
            } catch (e: IOException) {
                Log.w(TAG, "saved Macs not written: ${e.message}")
            }
        }
    }

    private fun now(): Double = System.currentTimeMillis() / 1000.0

    companion object {
        /** An address typed without a port: the remote door's (the home door's port is Bonjour's to tell). */
        const val DEFAULT_PORT = 7455

        /** A session is connected at its first window list; none in this long and the Mac "didn't answer". */
        const val FIRST_LIST_MS = 10_000L

        /** A saved Mac's address that has not connected and shaken hands in this long gives way to the next (the last keeps the usual 10 s). */
        const val WALK_HANDSHAKE_MS = 5_000

        /** A saved row's key: this, then the Mac's ID. */
    }
}
