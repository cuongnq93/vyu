package io.github.cuongnq93.vyu.android.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.cuongnq93.vyu.android.BuildConfig
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.discovery.NsdBrowser
import io.github.cuongnq93.vyu.protocol.Outcome
import io.github.cuongnq93.vyu.protocol.client.ClosedAfterHandshakeException
import io.github.cuongnq93.vyu.protocol.client.LinkSecond
import io.github.cuongnq93.vyu.protocol.client.LiveSession
import io.github.cuongnq93.vyu.protocol.client.PairingClient
import io.github.cuongnq93.vyu.protocol.client.RemoteConnector
import io.github.cuongnq93.vyu.protocol.input.PadAnchor
import io.github.cuongnq93.vyu.protocol.input.PointerSprite
import io.github.cuongnq93.vyu.protocol.input.TextScale
import io.github.cuongnq93.vyu.protocol.model.AppInfo
import io.github.cuongnq93.vyu.protocol.model.Goodbye
import io.github.cuongnq93.vyu.protocol.model.HostSettingsChange
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.InputEvent
import io.github.cuongnq93.vyu.protocol.model.InputEventSerializer
import io.github.cuongnq93.vyu.protocol.model.LaunchApp
import io.github.cuongnq93.vyu.protocol.model.MacAddress
import io.github.cuongnq93.vyu.protocol.model.MacPointer
import io.github.cuongnq93.vyu.protocol.model.PairRequest
import io.github.cuongnq93.vyu.protocol.model.PairResult
import io.github.cuongnq93.vyu.protocol.model.SignedMacInfo
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.StreamSourceSerializer
import io.github.cuongnq93.vyu.protocol.model.Viewport
import io.github.cuongnq93.vyu.protocol.model.WindowCommand
import io.github.cuongnq93.vyu.protocol.model.WindowList
import io.github.cuongnq93.vyu.protocol.model.WireJson
import io.github.cuongnq93.vyu.protocol.pairing.AddressParser
import io.github.cuongnq93.vyu.protocol.pairing.Base64Url
import io.github.cuongnq93.vyu.protocol.pairing.PairLink
import io.github.cuongnq93.vyu.protocol.pairing.PairingCode
import io.github.cuongnq93.vyu.protocol.pairing.PasswordPairing
import io.github.cuongnq93.vyu.protocol.pairing.PasswordTxt
import io.github.cuongnq93.vyu.protocol.pairing.RecognitionTag
import io.github.cuongnq93.vyu.protocol.pairing.SafeText
import io.github.cuongnq93.vyu.protocol.policy.AddMacPlan
import io.github.cuongnq93.vyu.protocol.policy.AddMacPlans
import io.github.cuongnq93.vyu.protocol.policy.AddMacStep
import io.github.cuongnq93.vyu.protocol.policy.LinkOffers
import io.github.cuongnq93.vyu.protocol.policy.LinkPairing
import io.github.cuongnq93.vyu.protocol.policy.AutoDesktop
import io.github.cuongnq93.vyu.protocol.policy.CodeOnlyReason
import io.github.cuongnq93.vyu.protocol.policy.ConnectRows
import io.github.cuongnq93.vyu.protocol.policy.FoundRow
import io.github.cuongnq93.vyu.protocol.policy.GoodbyePolicy
import io.github.cuongnq93.vyu.protocol.policy.GuestMac
import io.github.cuongnq93.vyu.protocol.policy.GuestPolicy
import io.github.cuongnq93.vyu.protocol.policy.ImageLimits
import io.github.cuongnq93.vyu.protocol.policy.KeepNewest
import io.github.cuongnq93.vyu.protocol.policy.LanSightings
import io.github.cuongnq93.vyu.protocol.policy.MacInfoAcceptance
import io.github.cuongnq93.vyu.protocol.policy.OpenDoorKeys
import io.github.cuongnq93.vyu.protocol.policy.PairingOpening
import io.github.cuongnq93.vyu.protocol.policy.PairingTab
import io.github.cuongnq93.vyu.protocol.policy.PairingTabs
import io.github.cuongnq93.vyu.protocol.policy.PasswordCopy
import io.github.cuongnq93.vyu.protocol.policy.PasswordPin
import io.github.cuongnq93.vyu.protocol.policy.PasswordRefusal
import io.github.cuongnq93.vyu.protocol.policy.RowStatus
import io.github.cuongnq93.vyu.protocol.policy.RowStatuses
import io.github.cuongnq93.vyu.protocol.policy.StatusAction
import io.github.cuongnq93.vyu.protocol.policy.ReconnectPolicy
import io.github.cuongnq93.vyu.protocol.policy.RefusalSuspicion
import io.github.cuongnq93.vyu.protocol.policy.RemoteDialPolicy
import io.github.cuongnq93.vyu.protocol.policy.RemoteRoute
import io.github.cuongnq93.vyu.protocol.policy.RowKey
import io.github.cuongnq93.vyu.protocol.policy.RowKeys
import io.github.cuongnq93.vyu.protocol.policy.RowLabel
import io.github.cuongnq93.vyu.protocol.policy.RowPolicy
import io.github.cuongnq93.vyu.protocol.policy.Wait
import io.github.cuongnq93.vyu.protocol.saved.PinSet
import io.github.cuongnq93.vyu.protocol.saved.SavedAddresses
import io.github.cuongnq93.vyu.protocol.saved.SavedMac
import io.github.cuongnq93.vyu.protocol.saved.SavedMacs
import io.github.cuongnq93.vyu.protocol.saved.SavedMacsFile
import io.github.cuongnq93.vyu.protocol.saved.applying
import io.github.cuongnq93.vyu.protocol.saved.hostPort
import io.github.cuongnq93.vyu.protocol.tls.DeviceCredentials
import io.github.cuongnq93.vyu.protocol.tls.PinMismatchException
import io.github.cuongnq93.vyu.protocol.tls.VyuTls
import io.github.cuongnq93.vyu.protocol.wire.ImageBlob
import io.github.cuongnq93.vyu.protocol.wire.Kind
import io.github.cuongnq93.vyu.protocol.wire.MessageReader
import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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

    private var offered: PairLink? = null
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
        /**
         * A saved Mac's dial from afar: its addresses in RemoteDialPolicy's order, raced by RemoteConnector,
         * each pinned to [pin], the Mac's own key ([address] is the first). Empty for every other dial.
         */
        val candidates: List<RemoteDialPolicy.Candidate> = emptyList(),
        /** The guest's Mac (GuestMac): pinned to its key, saved nowhere. */
        val guest: Boolean = false,
        /**
         * Its session reached the Mac from afar (ReconnectPolicy.wasAway, set as it connects): its reconnect never
         * dials that address by itself once remote dials are off, and waits for a row instead.
         */
        val away: Boolean = false,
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
        private var dial: VyuTls.Dial? = null
        private var cancelled = false
        var session: LiveSession? = null
        var windowList: WindowList? = null
        var goodbye: Goodbye? = null
        var noAnswer: Job? = null
        var desktopAsk: Job? = null
        var seconds = 0

        /** How this device reaches the Mac, read as the session connects (the Settings panel's connection line). */
        var routeWord: String? = null

        /** A session from afar: its way in, as the winning address and its socket's interface say; null at home. Set on the dial's thread. */
        @Volatile var remoteRoute: RemoteRoute? = null

        private var connector: RemoteConnector<LiveSession>? = null

        /** The dial's own; after [cancelDial], one that fails at once. */
        fun newDial(): VyuTls.Dial = synchronized(dialLock) { VyuTls.Dial().also { d -> dial = d; if (cancelled) d.cancel() } }

        /** The remote dial's race, kept so [cancelDial] stops it; after [cancelDial], cancelled at once (as [newDial]). */
        fun useConnector(c: RemoteConnector<LiveSession>) = synchronized(dialLock) {
            connector = c
            if (cancelled) c.cancel()
        }

        /** Thread-safe: the dial under way fails at once (a remote dial's whole race: Disconnect, the background, another dial). */
        fun cancelDial() = synchronized(dialLock) {
            cancelled = true
            dial?.cancel()
            connector?.cancel()
        }
    }

    /** What a session dial came to: its session or why not, and its target as far as it got. */
    private class Dialed(val target: Target, val session: LiveSession? = null, val error: Throwable? = null)

    /** A Mac showing its code for [target]: the key that answered the ask, which the code's connection pins. */
    private class Asked(val target: Target, val macKey: ByteArray)

    /**
     * The automatic reconnect to one Mac (ReconnectPolicy), while the app is in front. [lostAtMs]: when
     * its session was lost (elapsedRealtime), from which a guest's 60 s run (GuestPolicy).
     */
    private class Reconnect(
        val target: Target,
        val lostAtMs: Long,
        /**
         * A saved Mac whose session ended without a word that rules it out (GoodbyePolicy.Outcome.remoteAllowed): it
         * may be dialed from afar; off for good once the Mac answers for good, or the 120 s are over (ReconnectPolicy.next).
         */
        var remoteAllowed: Boolean,
        /** The network in use at the loss (NetworkFacts.pathKey): another one since, and the remote dial need not wait for the row's 10 s. */
        val pathAtLoss: String,
        /**
         * Where the remote dials' 3 s and 120 s count from: the loss, or the return to the front for a session
         * the background closed (the person is back now; a guest's 60 s still count from [lostAtMs]).
         */
        val remoteFromMs: Long = lostAtMs,
    ) {
        /** Dials at home (the Mac's row, or its last address) that did not connect, the last started at [lastRowDialAt]: the line and the stop count these alone (Swift's rowDials). */
        var rowDials = 0
        var lastRowDialAt: Long? = null
        var listed = false
        var job: Job? = null

        /** The first look has run (a goodbye "quit" holds it 3 s): from then on a row listed afresh is looked at at once. */
        var looked = false

        /** The last dial was from afar; [remoteFailures] of them failed, and the next may go at [nextRemoteAt] (2, 4, 8, 10 s). */
        var lastWasRemote = false
        var remoteFailures = 0
        var nextRemoteAt = 0L
    }

    private class NoAnswerException : IOException("no window list within 10 s")

    /** A remote dial that reached no address: the worst of its ends (RemoteDialPolicy.worst), and the address that ended so. */
    private class RemoteDialFailed(val failure: RemoteDialPolicy.Failure, val candidate: RemoteDialPolicy.Candidate?) :
        IOException("remote dial failed: $failure")

    /**
     * A pairing card that has not asked the Mac yet (its Password tab, or its Code tab before "Ask ‹Mac›
     * for a Code"): where it dials and the key a password may go to. [fromSheet]: the Add a Mac sheet's
     * password or code, whose steps and words go to the sheet ([UiState.addMac]) rather than the card.
     */
    private class Pending(
        val target: Target,
        val pin: PasswordPin,
        val fromSheet: Boolean = false,
        /** The sheet's: what the pin rules say at the address a typed name resolves to ([recheck]). */
        val recheck: ((InetSocketAddress) -> Recheck)? = null,
    )

    /** The pin rules at a looked-up address: its pin, the one saved Mac there (for the words), the suspected record a code there replaces. */
    private class Recheck(val pin: PasswordPin, val mac: String?, val replaces: String?)

    /** A typed name's address left no key a password may go to: nothing was sent. */
    private class CodeOnlyHere(val why: CodeOnlyReason, val mac: String) : Exception("no key to pin at this address")

    private class SheetCodeAnswer(val address: InetSocketAddress, val answer: PairingClient.Answer, val replaces: String?)

    @Volatile private var live: Live? = null
    private var asked: Asked? = null
    private var pairingJob: Job? = null
    private var pairingDial: VyuTls.Dial? = null
    private var pending: Pending? = null

    /** The Password tab's last refusal, shown again when the person comes back to the tab. */
    private var passwordError: String? = null

    /**
     * The guest's Mac (the one-time password, GuestPolicy), in memory alone: never saved, never in PinSet,
     * a Remote row or `worked`, never given a kind 18. Forgotten [GuestPolicy.GRACE_MS] after its last session.
     */
    private var guest: GuestMac? = null
    private var guestForget: Job? = null
    private var viewport: Pair<Double, Double>? = null
    private val autoDesktop = AutoDesktop()
    private val suspicion = RefusalSuspicion()
    private val connectivity: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)
    private val facts = NetworkFacts(connectivity)

    /** When each saved Mac's row left the network: when a lost Mac may be dialed from afar (ReconnectPolicy.next). */
    private val sightings = LanSightings()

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

    /** When [resume]'s session was lost (elapsedRealtime): a guest's 60 s count from it, in the background too. */
    private var resumeLostAtMs = 0L
    private var foreground = false
    private var found: List<NsdBrowser.Found> = emptyList()

    /** When the browser last started (elapsedRealtime), while it runs: the saved rows wait for the network's first 3 s (ConnectRows). */
    private var browsingSince: Long? = null
    private var savedRowsJob: Job? = null

    // TEST ONLY (Vyu check, useTestHooks).
    private var dialLoopback = false
    private var tapRowHook: String? = null
    private var tapRemoteHook = false
    private var holdCommands = false

    init {
        scope.launch {
            browser.found.collect { list ->
                found = list
                // Only a running browser's list says who is listed; a stopped one's is browserStopped's (updateBrowsing).
                if (browsingSince != null) {
                    sightings.update(list.mapNotNull { f -> f.txt[RecognitionTag.TXT_KEY]?.let(saved::byTag)?.macID }.toSet(), SystemClock.elapsedRealtime())
                }
                refreshRows()
                rowsChanged()
            }
        }
        // A reconnect waiting for its remote dial dials once this device's path changes (it left home).
        facts.watch { scope.launch { pathChanged() } }
    }

    // The screens call these, on the main thread.

    /**
     * An address as text (Vyu check's connect hook; the Add a Mac sheet goes through [addMac]): host[:port],
     * always TLS (spec §6). An address a saved Mac was reached at opens its session pinned; any other is dialed taking any trusted saved Mac's key, and asks only
     * when another key answers.
     */
    fun connectAddress(text: String) {
        val parsed = when (val r = AddressParser.parse(text.trim())) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> return status(res.getString(R.string.status_bad_address))
        }
        dialHost(parsed.host, parsed.port ?: RemoteDialPolicy.DEFAULT_PORT, macID = null)
    }

    /**
     * A row (spec §6–§7, §12): a network row's paired Mac's session, an ask, an open door's session,
     * or why not; a Remote row ("remote:‹macID›") dials its saved Mac from afar (RemoteDialPolicy's
     * order, raced, pinned to its own key).
     */
    fun tapRow(key: String) {
        _state.update { it.copy(statusAction = null) }
        val parsed = RowKeys.parse(key) ?: return
        if (parsed is RowKey.Remote) {
            val mac = saved.byMacID(parsed.macID) ?: return
            val candidates = RemoteDialPolicy.candidatesFor(mac, facts.localIPv4())
            val first = candidates.firstOrNull() ?: return status(res.getString(R.string.status_unreachable, mac.name))
            // One that may no longer know this device asks at its first address, pinned to its saved key, as before.
            if (mac.revoked || mac.macID in suspected) {
                Log.i(TAG, "rows: ${mac.name} is not on this network; asking at ${first.key}")
                return dialHost(first.host, first.port, mac.macID)
            }
            stopReconnect()
            cancelPairing(quietly = true)
            return open(remoteTarget(mac, candidates))
        }
        val name = (parsed as? RowKey.Lan)?.serviceName ?: return
        val f = found.firstOrNull { it.name == name } ?: return
        stopReconnect()
        cancelPairing(quietly = true)
        val address = dialAddress(f)
        val label = hostPort(address.address.hostAddress ?: f.name, address.port)
        when (val l = RowPolicy.label(FoundRow(f.name, f.txt), saved, guest)) {
            is RowLabel.Paired -> {
                val mac = l.mac
                if (mac.macID in suspected) {
                    pairRow(f, l, Target(address, label, f.name, mac, mac.fingerprintBytes, f.name))
                } else {
                    open(Target(address, label, mac.name, mac, mac.fingerprintBytes, f.name))
                }
            }
            is RowLabel.NotPaired -> pairRow(f, l, Target(address, label, f.name, l.revoked, l.revoked?.fingerprintBytes, f.name))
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
        val dial = VyuTls.Dial().also { pairingDial = it }
        pairingJob = scope.launch {
            val answer = withContext(Dispatchers.IO) { runCatching { pairing.pairWithCode(a.target.address, a.macKey, code, dial) } }
            if (pairingDial !== dial) return@launch
            pairingDial = null
            answer.fold({ onCodeAnswer(a, it) }, { onPairingError(a.target, it) })
        }
    }

    /** The card's Cancel: the Mac takes its code down if it showed one (spec §7 step 6). */
    fun cancelPairing() = cancelPairing(quietly = false)

    /**
     * The Password tab's Pair (password spec §6): [typed] is zeroed here, whatever happens. Taken only on
     * the Password tab, with a key to pin and once a pause or a busy's wait is over; never retried by itself.
     */
    fun submitPassword(typed: CharArray) {
        try {
            val p = pending ?: return
            val card = _state.value.pairing ?: return
            if (card.step != PairingUi.Step.PASSWORD) return
            if (!PasswordCopy.mayTry(p.pin, card.retryAtMs, SystemClock.elapsedRealtime())) return
            passwordPairing(p, PasswordPairing.classify(typed))
        } finally {
            typed.fill('\u0000')
        }
    }

    /**
     * The card's tabs. Code before the Mac was asked: "Ask ‹Mac› for a Code" ([askForCode]); after, its
     * code field. Password: the field again; a code the Mac shows stays up (Cancel takes it down).
     */
    fun selectPairingTab(tab: PairingTab) {
        val card = _state.value.pairing ?: return
        if (tab !in card.tabs || card.tab == tab) return
        // Nothing switches under a check or an ask in flight.
        if (card.step in BUSY_STEPS) return
        val step = when (tab) {
            PairingTab.PASSWORD -> PairingUi.Step.PASSWORD
            PairingTab.CODE -> if (asked != null) PairingUi.Step.CODE else PairingUi.Step.ASK
        }
        if (card.tab == PairingTab.PASSWORD) passwordError = card.error
        val error = if (tab == PairingTab.PASSWORD) passwordError else null
        _state.update { s -> s.copy(pairing = s.pairing?.copy(tab = tab, step = step, error = error)) }
    }

    /** The Code tab's "Ask ‹Mac› for a Code": the Mac shows its code, as a tap on a Mac without a password asks at once. */
    fun askForCode() {
        val p = pending ?: return
        val card = _state.value.pairing ?: return
        if (card.step != PairingUi.Step.ASK) return
        ask(p.target, keepCard = true)
    }

    // Add a Mac (spec Q6).

    /** The connect screen's "Add a Mac…": the sheet, empty, on its Password tab. */
    fun openAddMac() {
        _state.update { it.copy(addMac = AddMacUi(), statusAction = null) }
    }

    /** The sheet's Cancel (or a swipe down): what it was checking stops, and its Mac takes down nothing it did not show for this device. */
    fun closeAddMac() {
        if (_state.value.addMac == null) return
        if (pending?.fromSheet == true) cancelPairing(quietly = true)
        _state.update { it.copy(addMac = null) }
    }

    /** The sheet's tabs; nothing switches under a check. */
    fun selectAddMacTab(tab: PairingTab) {
        val sheet = _state.value.addMac ?: return
        if (sheet.step == AddMacUi.Step.CHECKING || sheet.tab == tab) return
        _state.update { it.copy(addMac = sheet.copy(tab = tab, error = null)) }
    }

    /**
     * The sheet's button (spec Q6, R2, R4): [password] is zeroed here, whatever happens
     * ([AddMacPlans.consume]). What it does is [AddMacPlans.route]'s: a pasted link pairs through its
     * addresses (the button was the confirmation); an address alone connects; a password's proof goes only
     * to the key the rules pin (a known Mac's, the key a first try probed, else any key a probe sees), and
     * none where no key may be pinned; the code proves the Mac.
     */
    fun addMac(address: String, tab: PairingTab, password: CharArray, code: String) = AddMacPlans.consume(password) { typed ->
        val sheet = _state.value.addMac ?: return@consume
        if (sheet.step == AddMacUi.Step.CHECKING) return@consume
        val plan = AddMacPlans.decide(address, tab, typed, code, saved, suspected, guest)
        val probed = pending?.takeIf { it.fromSheet }?.let { p -> (p.pin as? PasswordPin.Key)?.let { AddMacPlans.Probed(p.target.label, it) } }
        when (val step = AddMacPlans.route(plan, sheet.retryAtMs, SystemClock.elapsedRealtime(), probed)) {
            is AddMacStep.PairByLink -> {
                closeAddMac()
                pairLink(step.link)
            }
            is AddMacStep.Connect -> {
                closeAddMac()
                dialHost(step.host, step.port, macID = null)
            }
            is AddMacStep.SendPassword -> sheetPassword(step, password)
            is AddMacStep.SendCode -> sheetCode(step)
            is AddMacStep.CodeOnly -> {
                val label = (plan as? AddMacPlan.Password)?.let { hostPort(it.host, it.port) }
                sheetToCode(step.why, label?.let { PasswordCopy.macAt(it, saved)?.name } ?: (plan as? AddMacPlan.Password)?.host.orEmpty())
            }
            is AddMacStep.Invalid -> sheetError(
                res.getString(
                    when (step.why) {
                        AddMacPlan.Why.ADDRESS -> R.string.status_bad_address
                        AddMacPlan.Why.LINK -> R.string.add_mac_bad_link
                        AddMacPlan.Why.CODE_LENGTH -> R.string.pair_code_length
                        AddMacPlan.Why.CODE_TYPO -> R.string.pair_code_typo
                    },
                ),
            )
            AddMacStep.Waiting -> Unit
        }
    }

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
        // The person ended the guest session: its Mac is forgotten now, not 60 s on.
        if (live?.target?.guest == true || reconnect?.target?.guest == true) forgetGuest("ended by this device")
        stopReconnect()
        stopLive()
        Log.i(TAG, "session: disconnected by this device")
        toConnect(name?.let { res.getString(R.string.status_disconnected, it) })
    }

    /**
     * The activity is in front (onStart): a session the background closed comes back under the stream
     * screen's line (spec §8); a dial the background held back goes from the connect screen. As on iOS,
     * a saved Mac's reconnect then waits for the network to list it (NSD, usually within a second), or
     * for the remote dial's 3 s, which count from this return (ReconnectPolicy.next); its last address is
     * never dialed at once.
     */
    fun onForeground() {
        foreground = true
        val t = resume
        resume = null
        when {
            t == null -> updateBrowsing()
            // A guest away longer than its 60 s: the Mac has forgotten it, so nothing is dialed.
            t.guest && GuestPolicy.fate(
                held(t), sessionUp = false, underWay = true, foreground = true, resumeLostAtMs, SystemClock.elapsedRealtime(),
            ) == GuestPolicy.Fate.END -> {
                Log.i(TAG, "lifecycle: in front again; the guest session on ${t.name} is over (away over 60 s)")
                endGuest(t.name)
            }
            _state.value.stream != null -> {
                Log.i(TAG, "lifecycle: in front again; reconnecting to ${t.name}")
                startReconnect(t, 0, lostAtMs = resumeLostAtMs, remoteFromMs = SystemClock.elapsedRealtime())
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
            // A reconnect under way keeps when its session was lost; a live session is lost now.
            resumeLostAtMs = reconnect?.lostAtMs ?: SystemClock.elapsedRealtime()
            if (_state.value.stream != null) resume = t else status(null)
            stopReconnect()
            stopLive()
            Log.i(TAG, "lifecycle: in the background; the session is closed")
        }
        updateBrowsing()
    }

    /**
     * TEST ONLY (Vyu check): browse another service type, dial rows on this device's loopback (adb
     * reverse), tap a row once it is listed (or the first Remote row once it shows), and hold back what a test host would do to this Mac's
     * real windows and apps (a window picked, a window's light, an app launched: logged, never sent).
     */
    fun useTestHooks(serviceType: String?, dialLoopback: Boolean, tapRow: String?, holdCommands: Boolean, tapRemote: Boolean = false) {
        serviceType?.let { browser.serviceType = it }
        this.dialLoopback = dialLoopback
        tapRowHook = tapRow
        tapRemoteHook = tapRemote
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

    /**
     * A row that needs pairing (spec §7, password spec §6): a Mac that takes a password (TXT `w`) and a key
     * to pin it to opens the card on its Password tab and sends nothing yet; any other asks the Mac for its
     * code at once, as before. A row with no key to pin (a Mac with a new key, another Mac under a saved
     * name) has the Code tab alone, and the card says why.
     */
    private fun pairRow(f: NsdBrowser.Found, label: RowLabel, target: Target) {
        // The row's own address weighed as the sheet weighs one: a known Mac's or the guest's pins its key, or the code alone.
        val at = hostPort(f.host.hostAddress ?: f.name, f.port)
        val pin = PasswordCopy.pinForRowAt(label, FoundRow(f.name, f.txt), at, saved, suspected, guest)
        val opening = PairingTabs.opening(PasswordTxt.takesPassword(f.txt), pin)
        openCard(target, pin, opening)
    }

    private fun openCard(target: Target, pin: PasswordPin, opening: PairingOpening) {
        val note = (pin as? PasswordPin.CodeOnly)?.let { codeOnlyWords(it.why, target.name) }
        if (opening.askNow) return ask(target, note = note)
        stopLive()
        cancelPairing(quietly = true)
        pending = Pending(target, pin)
        val olderMac = opening == PairingTabs.OLDER_MAC
        val step = if (opening.selected == PairingTab.PASSWORD) PairingUi.Step.PASSWORD else PairingUi.Step.ASK
        val card = PairingUi(
            target.name, step, error = if (olderMac) res.getString(R.string.pair_older_mac, target.name) else null,
            tabs = opening.tabs, tab = opening.selected, note = note,
        )
        _state.update { it.copy(status = null, pairing = card) }
        Log.i(TAG, "pairing: card for ${target.name} on its ${opening.selected.name.lowercase()} tab, nothing sent")
    }

    /** Why a card has no Password tab, in the words of PasswordCopy.passwordPin's reason; none for a door that takes no pairing. */
    private fun codeOnlyWords(why: CodeOnlyReason, mac: String): String? {
        val device = res.getString(R.string.device_noun)
        return when (why) {
            CodeOnlyReason.NEW_KEY -> res.getString(R.string.password_new_key, mac)
            CodeOnlyReason.OTHER_MAC -> res.getString(R.string.password_other_mac, mac, device)
            CodeOnlyReason.NO_KEY -> res.getString(R.string.password_no_key, mac, device)
            CodeOnlyReason.NOT_PAIRABLE -> null
        }
    }

    /**
     * Asks the Mac to show its code. [keepCard]: the card's Code tab's button, so the card keeps its tabs
     * (and the Password tab what was typed for it); else a card with the Code tab alone, and [note] on it.
     */
    private fun ask(target: Target, keepCard: Boolean = false, note: String? = null) {
        val card = if (keepCard) _state.value.pairing else null
        // A saved row's walk may still hold a dial: it must never open a session under this pairing card.
        stopLive()
        cancelPairing(quietly = true, keepPending = keepCard)
        val asking = card?.copy(step = PairingUi.Step.ASKING, tab = PairingTab.CODE, error = null)
            ?: PairingUi(target.name, PairingUi.Step.ASKING, note = note)
        _state.update { it.copy(status = null, pairing = asking) }
        Log.i(TAG, "pairing: asking ${target.name} at ${target.label}")
        val dial = VyuTls.Dial().also { pairingDial = it }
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
            PairResult.OPEN_ON_MAC -> askFailed(res.getString(R.string.pair_open_on_mac, target.name))
            PairResult.LOCKED -> askFailed(res.getString(R.string.pair_locked, target.name))
            else -> askFailed(refusal(target, answer))
        }
    }

    /** An ask that showed no code: a card with a Password tab stays, on its Code tab, with the words; any other ends. */
    private fun askFailed(words: String) {
        if (pending == null) return endPairing(words)
        pairingStep(PairingUi.Step.ASK, words)
    }

    private fun onCodeAnswer(a: Asked, answer: PairingClient.Answer) {
        when (answer) {
            is PairingClient.Answer.Paired -> paired(a.target, answer)
            // The 12-digit code never lets a guest in (only the one-time password does).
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

    /** Paired for good (the code, or the unattended password): saved, then its session, pinned to its key. */
    /**
     * [replaces]: the record of a Mac set up again (suspected at the address a code paired at), which this
     * pairing replaces (SavedMacs.pairing); what is still true of the Mac comes over, its suspicion goes.
     */
    private fun paired(
        target: Target,
        answer: PairingClient.Answer.Paired,
        remotePort: Int? = null,
        addresses: List<MacAddress> = emptyList(),
        replaces: String? = null,
    ) {
        val mac = SavedMac(
            macID = answer.macID,
            fingerprint = Base64Url.encode(answer.macFingerprint),
            name = answer.name,
            recognitionKey = Base64Url.encode(answer.recognitionKey),
            bonjourName = target.rowName,
            pairedAt = now(),
            // A link's: where the Mac said it may be reached from afar, until its first kind 18.
            remotePort = remotePort,
            addresses = addresses,
        ).reachedAt(target.label)
        // Pairing again (the Mac ID is its key's), or in place of a Mac set up again: what was known of it stays.
        val list = saved.pairing(mac, replaces)
        save(list)
        suspected.remove(mac.macID)
        if (replaces != null && replaces != mac.macID && list.byMacID(replaces) == null) {
            suspected.remove(replaces)
            Log.i(TAG, "pairing: ${mac.name} (${mac.macID}) replaces the record of $replaces, set up again")
        }
        // A guest of this very Mac is one no longer: it is saved now.
        if (guest?.macID == mac.macID) forgetGuest("paired for good")
        asked = null
        pending = null
        passwordError = null
        _state.update { it.copy(pairing = null, addMac = null) }
        Log.i(TAG, "pairing: paired with ${mac.name} (${mac.macID})")
        _paired.tryEmit(Unit)
        open(target.copy(name = mac.name, mac = list.byMacID(mac.macID) ?: mac, pin = answer.macFingerprint, guest = false))
    }

    /**
     * K, then the pinned exchange (password spec §6): a key known is pinned alone; none yet, and a probe
     * sees the key first (R11: that key is then the card's, so a second try neither probes nor drifts).
     * K is made on Dispatchers.Default before the sill-pair/1 connection opens (the Mac waits 4 s after
     * TLS for kind 19, and K takes longer than that on a slow phone). What was typed, K and the proofs
     * are zeroed; none is ever logged.
     */
    private fun passwordPairing(p: Pending, classified: PasswordPairing.Typed) {
        val method = classified.method ?: return classified.wipe()
        stepFor(p, PairingUi.Step.CHECKING_PASSWORD, null)
        val dial = VyuTls.Dial().also { pairingDial = it }
        pairingJob = scope.launch {
            val started = SystemClock.elapsedRealtime()
            // Set inside the NonCancellable block, so a cancel while PBKDF2 runs (withContext's prompt
            // cancellation drops what the block returns) still leaves K here to be zeroed.
            var key: ByteArray? = null
            val result = try {
                runCatching {
                    val address = withContext(Dispatchers.IO) { resolved(p.target.address) }
                    // A name typed in the sheet matches no saved address as text: its address decides the pin now.
                    val pin = p.recheck?.let { check -> recheckPin(p, check(address)) } ?: p.pin
                    val macKey = when (pin) {
                        is PasswordPin.Key -> pin.fingerprint.copyOf()
                        PasswordPin.AnyKey -> withContext(Dispatchers.IO) { pairing.probeKey(address, dial) }.also { probed ->
                            // The card's key from here on: the next try pins it and probes no more.
                            if (pending === p) pending = Pending(p.target, PasswordPin.Key(probed.copyOf()), p.fromSheet, p.recheck)
                        }
                        is PasswordPin.CodeOnly -> throw IllegalStateException("no key to pin")
                    }
                    withContext(Dispatchers.Default + NonCancellable) { key = PasswordPairing.key(classified, macKey) }
                    val k = key ?: throw IllegalArgumentException("nothing typed")
                    Log.i(TAG, "pairing: K made in ${SystemClock.elapsedRealtime() - started} ms")
                    ensureActive()
                    withContext(Dispatchers.IO) { pairing.pairWithPasswordKey(address, macKey, method, k, dial) } to address
                }
            } finally {
                // Every path, a cancel included.
                key?.fill(0)
                classified.wipe()
            }
            if (pairingDial !== dial) return@launch
            pairingDial = null
            // The password path is over, whichever way: a code the Code tab asked the Mac for comes down.
            dropAsked()
            result.fold(
                { (answer, address) -> onPasswordAnswer(p, method, answer, address) },
                { if (it is CodeOnlyHere) sheetToCode(it.why, it.mac) else onPairingError(p.target, it) },
            )
        }
    }

    /**
     * [p]'s pin once its address was looked up ([Pending.recheck]): a known Mac's key there is pinned (no probe),
     * and the code alone there (a suspected Mac's address, one the guest shares) ends the try before anything
     * is sent. Runs on the coroutine; the rules are pure, over a snapshot taken on main.
     */
    private fun recheckPin(p: Pending, there: Recheck): PasswordPin {
        val pin = PasswordCopy.afterResolve(p.pin, there.pin)
        if (pin is PasswordPin.CodeOnly) throw CodeOnlyHere(pin.why, there.mac ?: p.target.name)
        if (pin != p.pin) Log.i(TAG, "pairing: ${p.target.label} resolved to a known Mac's address; its key is pinned")
        return pin
    }

    /**
     * The sheet's password (spec Q6, R4): to [AddMacStep.SendPassword.pin], a known Mac's key, the key a first
     * try probed (R11), else the key a probe sees, unless the name typed resolves to an address whose rules
     * say otherwise ([recheckPin]). [typed] is the caller's to zero.
     */
    private fun sheetPassword(step: AddMacStep.SendPassword, typed: CharArray) {
        val label = hostPort(step.host, step.port)
        // The Mac the pin rule read at this host: its name and record go with the pin.
        val mac = PasswordCopy.macAt(label, saved)
        startSheet()
        val target = Target(InetSocketAddress.createUnresolved(step.host, step.port), label, mac?.name ?: step.host, mac, pin = null)
        val p = Pending(target, step.pin, fromSheet = true, recheck = recheck())
        pending = p
        passwordPairing(p, PasswordPairing.classify(typed))
    }

    /** What the sheet's pin rules say at a looked-up address, over this moment's saved Macs, suspicions and guest (a snapshot: read off main). */
    private fun recheck(): (InetSocketAddress) -> Recheck {
        val snapshot = saved
        val sus = suspected.toSet()
        val g = guest
        return { a ->
            val hp = hostPort(a.address?.hostAddress ?: a.hostString, a.port)
            Recheck(PasswordCopy.pinForAddress(hp, snapshot, sus, g), PasswordCopy.macAt(hp, snapshot)?.name, AddMacPlans.replacedAt(hp, snapshot, sus, g))
        }
    }

    /** Before the sheet sends anything: nothing else under way, no dial a row's tap left running (it must never open a session under the sheet), no old status line. */
    private fun startSheet() {
        cancelPairing(quietly = true)
        stopReconnect()
        stopLive()
        status(null)
    }

    /** No password may go to this Mac ([CodeOnlyReason]): nothing was sent; the sheet's Code tab, with why. */
    private fun sheetToCode(why: CodeOnlyReason, mac: String) {
        val words = codeOnlyWords(why, mac) ?: res.getString(R.string.status_bad_address)
        _state.update { s -> s.addMac?.let { s.copy(addMac = it.copy(step = AddMacUi.Step.EDITING, tab = PairingTab.CODE, error = words, retryAtMs = null)) } ?: s }
    }

    /**
     * The sheet's code (spec Q6, R2): the code proves the Mac, so it goes to a known Mac's key (also one the name
     * typed resolves to), else to the key a probe sees; its K is made before the pinned connection opens
     * (pairWithCode, off the main thread). Paired in place of a suspected Mac there, it replaces that record.
     */
    private fun sheetCode(step: AddMacStep.SendCode) {
        val label = hostPort(step.host, step.port)
        // The Mac the pin rule read at this host: its name and record go with the pin.
        val mac = PasswordCopy.macAt(label, saved)
        startSheet()
        val target = Target(InetSocketAddress.createUnresolved(step.host, step.port), label, mac?.name ?: step.host, mac, pin = null)
        val check = recheck()
        val p = Pending(target, step.pin, fromSheet = true, recheck = check)
        pending = p
        _state.update { s -> s.addMac?.let { s.copy(addMac = it.copy(step = AddMacUi.Step.CHECKING, tab = PairingTab.CODE, error = null, retryAtMs = null)) } ?: s }
        Log.i(TAG, "pairing: the code typed for ${target.label}")
        val snapshot = saved
        val dial = VyuTls.Dial().also { pairingDial = it }
        pairingJob = scope.launch {
            // The saved Mac whose key the code was pinned to, if any: suspected should another key answer there.
            var pinnedMac: String? = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val address = resolved(target.address)
                    val there = check(address)
                    // A name's address may be a known Mac's: its key, no probe; code-only there is any key (the code proves it).
                    val pin = AddMacPlans.codePin(PasswordCopy.afterResolve(p.pin, there.pin))
                    val replaces = step.replaces ?: there.replaces?.takeIf { p.pin == PasswordPin.AnyKey }
                    pinnedMac = AddMacPlans.suspectOnOtherKey(pin, snapshot)
                    val macKey = when (pin) {
                        is PasswordPin.Key -> pin.fingerprint.copyOf()
                        else -> pairing.probeKey(address, dial)
                    }
                    SheetCodeAnswer(address, pairing.pairWithCode(address, macKey, step.code, dial), replaces)
                }
            }
            if (pairingDial !== dial) return@launch
            pairingDial = null
            result.fold({ onSheetCodeAnswer(p, it.address, it.answer, it.replaces) }) { e ->
                // A known Mac's address answered with another key: set up again, or a look-alike. Suspected, so
                // the next code there pairs with any key in its place (AddMacPlan.Code.replaces).
                val mac = pinnedMac
                if (e is PinMismatchException && mac != null) {
                    Log.i(TAG, "pairing: another key answered at ${target.label}, the address of $mac; it may have been set up again")
                    suspected.add(mac)
                }
                onPairingError(target, e)
            }
        }
    }

    private fun onSheetCodeAnswer(p: Pending, address: InetSocketAddress, answer: PairingClient.Answer, replaces: String?) {
        val target = p.target.copy(address = address)
        when (answer) {
            is PairingClient.Answer.Paired -> paired(target, answer, replaces = replaces)
            // The 12-digit code never lets a guest in (only the one-time password does).
            is PairingClient.Answer.Guest -> endPairing(res.getString(R.string.pair_incomplete))
            is PairingClient.Answer.Refused -> if (answer.reason == PairResult.CODE) {
                val left = answer.triesLeft
                sheetError(if (left != null) res.getQuantityString(R.plurals.pair_wrong_code_tries, left, left) else res.getString(R.string.pair_wrong_code))
            } else {
                endPairing(refusal(target, answer))
            }
            is PairingClient.Answer.Invalid -> {
                Log.i(TAG, "pairing: incomplete (${answer.why})")
                endPairing(res.getString(R.string.pair_incomplete))
            }
        }
    }

    /** The sheet back to its fields, with [words] under them; [tab] when the next try belongs on the other one. */
    private fun sheetError(words: String, retryAtMs: Long? = null, tab: PairingTab? = null) {
        _state.update { s ->
            s.addMac?.let { s.copy(addMac = it.copy(step = AddMacUi.Step.EDITING, error = words, retryAtMs = retryAtMs, tab = tab ?: it.tab)) } ?: s
        }
    }

    /**
     * A link another app handed over (spec Q8): a confirmation, nothing more. A second link while one waits
     * replaces it (the newest is the one the person is looking at); a link that does not read is one status
     * line. Only the Mac's name is logged, never the link, which holds its secret.
     */
    fun offerLink(text: String?) {
        val link = LinkOffers.read(text) ?: return status(res.getString(R.string.add_mac_bad_link))
        val before = offered
        if (before != null && LinkOffers.same(link, before)) return link.secret.fill(0) // the same link again: no flicker, no second line
        before?.secret?.fill(0)
        offered = link
        Log.i(TAG, "link: offered for ${link.name}; waiting for the confirmation")
        _state.update { it.copy(linkOffer = LinkOfferUi(link.name, LinkOffers.address(link))) }
    }

    /** Pair, in the confirmation: the same path as the sheet's link, pinned to the link's key. */
    fun confirmLink() {
        val link = offered ?: return
        offered = null
        _state.update { it.copy(linkOffer = null, addMac = null) }
        // Pairing replaces a session that was streaming: back to the connect screen (discovery restarts), then the pairing.
        if (_state.value.stream != null) {
            stopLive()
            toConnect(null)
        }
        pairLink(link)
    }

    fun dismissLink() {
        offered?.secret?.fill(0)
        offered = null
        _state.update { it.copy(linkOffer = null) }
    }

    /**
     * A vyu://pair link, once the person confirmed it (Android spec §12, password spec §4): its addresses
     * in the dial order, one at a time (its secret is single-use), each pinned to the link's key and to no
     * other; the first that answers decides. Never an ask. Paired: saved with the link's addresses and port,
     * reached where it answered, then its session, pinned to that key.
     */
    private fun pairLink(link: PairLink) {
        stopReconnect()
        stopLive()
        cancelPairing(quietly = true)
        status(res.getString(R.string.status_pairing_link, link.name))
        val candidates = RemoteDialPolicy.linkCandidates(link, facts.localIPv4())
        Log.i(TAG, "pairing: by link with ${link.name} at ${candidates.joinToString { it.key }}")
        val dial = VyuTls.Dial().also { pairingDial = it }
        pairingJob = scope.launch {
            val result = try { withContext(Dispatchers.IO) {
                LinkPairing.run(candidates, link.fingerprint, { dial.isCancelled }) { c, pin ->
                    try {
                        val address = InetSocketAddress(InetAddress.getByName(c.host), c.port)
                        address to pairing.pairWithSecret(address, pin, link.secret, dial)
                    } catch (e: IOException) {
                        // Another key there (PinMismatchException) or nothing: the next address.
                        Log.i(TAG, "pairing: by link at ${c.key}: ${e::class.simpleName}")
                        throw e
                    }
                }
            } } finally {
                link.secret.fill(0) // single-use and spent (or never to be): not kept
            }
            if (pairingDial !== dial) return@launch
            pairingDial = null
            val answered = when (result) {
                is LinkPairing.Result.Answered -> result
                is LinkPairing.Result.None -> return@launch status(
                    res.getString(if (result.otherKey) R.string.status_not_that_mac else R.string.status_unreachable, link.name),
                )
            }
            val c = answered.candidate
            val (address, answer) = answered.answer
            val target = Target(address, c.key, link.name, null, link.fingerprint.copyOf())
            when (answer) {
                is PairingClient.Answer.Paired -> {
                    val addresses = SavedAddresses.filtered(link.addresses.map { RemoteDialPolicy.address(it.host, it.port) }, allowLoopback = BuildConfig.TEST_HOOKS)
                    paired(target, answer, remotePort = link.port, addresses = addresses)
                }
                is PairingClient.Answer.Refused -> status(refusal(target, answer))
                is PairingClient.Answer.Guest -> status(res.getString(R.string.pair_incomplete))
                is PairingClient.Answer.Invalid -> {
                    Log.i(TAG, "pairing: incomplete (${answer.why})")
                    status(res.getString(R.string.pair_incomplete))
                }
            }
        }
    }

    /** [a] looked up (blocking: Dispatchers.IO) when it is still a name. */
    private fun resolved(a: InetSocketAddress): InetSocketAddress =
        if (a.isUnresolved) InetSocketAddress(InetAddress.getByName(a.hostString), a.port) else a

    private fun onPasswordAnswer(p: Pending, method: String, answer: PairingClient.Answer, address: InetSocketAddress) {
        when (answer) {
            is PairingClient.Answer.Paired -> paired(p.target, answer)
            is PairingClient.Answer.Guest -> {
                val label = hostPort(address.address?.hostAddress ?: p.target.label, address.port)
                // Kept in memory alone: never saved, never in PinSet, a Remote row or `worked`. Its recognition
                // key is random (no tag) and is never kept.
                val g = GuestPolicy.of(answer, p.target.rowName, label)
                guest = g
                guestLost(SystemClock.elapsedRealtime()) // forgotten in 60 s unless its session comes
                pending = null
                passwordError = null
                asked = null
                _state.update { it.copy(pairing = null, addMac = null) }
                _paired.tryEmit(Unit)
                refreshRows()
                Log.i(TAG, "pairing: let in as a guest of ${answer.name} (${answer.macID}), kept in memory alone")
                open(Target(address, label, answer.name, mac = null, pin = g.fingerprint.copyOf(), rowName = p.target.rowName, guest = true))
            }
            is PairingClient.Answer.Refused -> {
                val name = p.target.name
                when (val r = PasswordCopy.refusal(answer.reason, answer.triesLeft, answer.retryAfter, oneTime = method == PairRequest.ONE_TIME)) {
                    null -> stepFor(p, PairingUi.Step.PASSWORD, refusal(p.target, answer))
                    // An older Mac: the code alone, asked for from the card's button.
                    PasswordRefusal.OlderMac -> {
                        Log.i(TAG, "pairing: ${p.target.name} takes no password; the code only")
                        // The sheet: its Code tab, where the code the Mac shows is typed.
                        if (p.fromSheet) return sheetError(res.getString(R.string.pair_older_mac, name), tab = PairingTab.CODE)
                        _state.update { s ->
                            s.copy(pairing = s.pairing?.copy(
                                tabs = PairingTabs.OLDER_MAC.tabs, tab = PairingTabs.OLDER_MAC.selected, step = PairingUi.Step.ASK,
                                error = res.getString(R.string.pair_older_mac, name), retryAtMs = null,
                            ))
                        }
                    }
                    else -> {
                        val words = passwordWords(r, name)
                        Log.i(TAG, "pairing: the password was refused (${answer.reason})")
                        stepFor(p, PairingUi.Step.PASSWORD, words, PasswordCopy.retryAtMs(r, SystemClock.elapsedRealtime()))
                    }
                }
            }
            is PairingClient.Answer.Invalid -> {
                Log.i(TAG, "pairing: incomplete (${answer.why})")
                endPairing(res.getString(R.string.pair_incomplete))
            }
        }
    }

    /** A refused password's words (PasswordCopy.swift's, password spec §7.1). */
    private fun passwordWords(r: PasswordRefusal, mac: String): String = when (r) {
        is PasswordRefusal.Wrong -> r.triesLeft?.let { res.getQuantityString(R.plurals.pair_wrong_password_tries, it, it) }
            ?: res.getString(R.string.pair_wrong_password)
        PasswordRefusal.WrongOneTimeLast -> res.getString(R.string.pair_wrong_one_time_last, mac)
        is PasswordRefusal.Paused -> res.getString(R.string.pair_paused, waitWords(r.wait))
        is PasswordRefusal.Off -> res.getString(if (r.oneTime) R.string.pair_off_one_time else R.string.pair_off_password, mac)
        PasswordRefusal.OlderMac -> res.getString(R.string.pair_older_mac, mac)
        is PasswordRefusal.Busy -> res.getString(R.string.pair_password_busy, mac, waitWords(r.wait))
    }

    private fun waitWords(w: Wait): String = res.getQuantityString(
        when (w.unit) {
            Wait.Unit.SECONDS -> R.plurals.wait_seconds
            Wait.Unit.MINUTES -> R.plurals.wait_minutes
            Wait.Unit.HOURS -> R.plurals.wait_hours
        },
        w.value, w.value,
    )

    /** The card of [p] at [step]; Add a Mac's sheet takes [Pending.fromSheet]'s: checking, or back to its fields. */
    private fun stepFor(p: Pending, step: PairingUi.Step, error: String?, retryAtMs: Long? = null) {
        if (pending !== p && pending?.target !== p.target) return
        if (p.fromSheet) {
            val checking = step == PairingUi.Step.CHECKING || step == PairingUi.Step.CHECKING_PASSWORD
            val tab = if (step == PairingUi.Step.PASSWORD || step == PairingUi.Step.CHECKING_PASSWORD) PairingTab.PASSWORD else PairingTab.CODE
            return _state.update { s ->
                s.addMac?.let { s.copy(addMac = it.copy(step = if (checking) AddMacUi.Step.CHECKING else AddMacUi.Step.EDITING, error = error, retryAtMs = retryAtMs, tab = tab)) } ?: s
            }
        }
        _state.update { s -> s.copy(pairing = s.pairing?.copy(step = step, error = error, retryAtMs = retryAtMs)) }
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
        passwordError = null
        // The sheet stays, with the words under its fields; its pending keeps a probed key for the next try (R11).
        if (pending?.fromSheet == true && _state.value.addMac != null) return sheetError(words)
        pending = null
        _state.update { it.copy(pairing = null, status = words) }
    }

    /** The Mac takes down the code it shows for this device's ask, if it shows one. */
    private fun dropAsked() {
        val a = asked ?: return
        asked = null
        scope.launch(Dispatchers.IO) { runCatching { pairing.cancel(a.target.address, a.macKey) } }
    }

    /** [keepPending]: the card stays up (its Code tab's ask); else the card goes, and what it waited for with it. */
    private fun cancelPairing(quietly: Boolean, keepPending: Boolean = false) {
        if (!keepPending) {
            pending = null
            passwordError = null
        }
        pairingDial?.cancel()
        pairingDial = null
        pairingJob?.cancel()
        pairingJob = null
        dropAsked()
        if (keepPending) return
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
            // A dial held back has no session yet: a guest's 60 s count from now (its own timer runs from when it was let in).
            resumeLostAtMs = SystemClock.elapsedRealtime()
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
            target.candidates.size > 1 -> " from afar (racing ${target.candidates.joinToString { it.key }})"
            target.candidates.isNotEmpty() -> " from afar"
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
     * Blocking, on Dispatchers.IO: [target]'s session at its address; a key-set dial ([Target.byKey]) takes
     * any of [keys] and names the Mac whose key answered; a dial from afar ([Target.candidates]) races its
     * addresses ([dialRemote]).
     */
    private fun dial(l: Live, target: Target, keys: List<SavedMac>): Dialed {
        if (target.candidates.isNotEmpty()) return dialRemote(l, target)
        // Never a key-set dial with no keys: a null pin takes any key.
        if (target.byKey && keys.isEmpty()) return Dialed(target, error = PinMismatchException(ByteArray(0), null))
        val pin = if (target.byKey) keys.first().fingerprintBytes else target.pin
        val alsoAccept = if (target.byKey) keys.drop(1).map { it.fingerprintBytes } else emptyList()
        var at = target
        return try {
            val address = resolved(target.address)
            at = target.copy(address = address)
            val s = LiveSession.open(address, credentials, pin, device.hello(), device.label, listener(l), l.newDial(), alsoAccept = alsoAccept)
            val named = named(at, keys, s.macFingerprint)
            if (named != null) {
                Dialed(named, s)
            } else {
                // The pin set takes no other key; were one to answer, it is no saved Mac's.
                s.stop()
                Dialed(at, error = PinMismatchException(s.macFingerprint, null))
            }
        } catch (e: Exception) {
            Dialed(if (e is ClosedAfterHandshakeException) named(at, keys, e.macFingerprint) ?: at else at, error = e)
        }
    }

    /**
     * Blocking, on Dispatchers.IO: a saved Mac from afar (spec §12): its [Target.candidates] raced by
     * RemoteConnector, each a second after the one before, every one pinned to the Mac's own key and none
     * other's (spec Q1); the winner's address and route, or the worst of every attempt's end. The race is
     * [Live.useConnector]'s, so Disconnect, the background or another dial stops it at any moment.
     */
    private fun dialRemote(l: Live, target: Target): Dialed {
        val pin = target.pin?.takeIf { it.size == 32 } ?: return Dialed(target, error = RemoteDialFailed(RemoteDialPolicy.Failure.WRONG_MAC, null))
        val connector = RemoteConnector(target.candidates, { c, d ->
            val address = InetSocketAddress(InetAddress.getByName(c.host), c.port)
            LiveSession.open(address, credentials, pin, device.hello(), device.label, listener(l), d, connectTimeoutMs = RemoteDialPolicy.ATTEMPT_MS)
        }, { it.stop() }, pin, { it.macFingerprint })
        l.useConnector(connector)
        return when (val r = connector.run()) {
            is RemoteConnector.Result.Won -> {
                val c = r.candidate
                l.remoteRoute = RemoteRoute.of(c, facts.usedTunnel(r.value.localAddress))
                Log.i(TAG, "remote: ${target.name} answered at ${c.key} (${l.remoteRoute})")
                // Looked up as it is dialed again (open's resolved): nothing here may throw with the session open.
                Dialed(target.copy(address = InetSocketAddress.createUnresolved(c.host, c.port), label = c.key, candidates = emptyList()), r.value)
            }
            is RemoteConnector.Result.Failed -> {
                val vpn = facts.vpnActive()
                val judged = r.ends.mapNotNull { (c, e) -> RemoteDialPolicy.classify(RemoteDialPolicy.End.of(e), c, vpn)?.let { it to c } }
                val worst = RemoteDialPolicy.worst(judged.map { it.first }) ?: RemoteDialPolicy.Failure.NO_ANSWER
                Log.i(TAG, "remote: ${target.name} not reached (${r.ends.joinToString { (c, e) -> "${c.key}: ${e::class.simpleName}" }}); $worst")
                Dialed(target, error = RemoteDialFailed(worst, judged.firstOrNull { it.first == worst }?.second))
            }
        }
    }

    /** [t] as the Mac whose key [fingerprint] is, for a key-set dial (null when none of [keys] has it); any other target as it is. */
    private fun named(t: Target, keys: List<SavedMac>, fingerprint: ByteArray): Target? {
        if (!t.byKey) return t
        val mac = PinSet.answering(keys, fingerprint) ?: return null
        return t.copy(name = mac.name, mac = mac, pin = mac.fingerprintBytes, byKey = false)
    }

    /** A saved Mac dialed from afar: its [candidates] (RemoteDialPolicy.candidatesFor, not empty), pinned to its own key. */
    private fun remoteTarget(mac: SavedMac, candidates: List<RemoteDialPolicy.Candidate>): Target {
        val first = candidates.first()
        return Target(InetSocketAddress.createUnresolved(first.host, first.port), first.key, mac.name, mac, mac.fingerprintBytes, candidates = candidates)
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
            Kind.MAC_INFO -> WireJson.decode<SignedMacInfo>(m.payload)?.let { macInfo(l, it) }
            else -> Unit
        }
    }

    /**
     * Kind 18: where the Mac says it can be found from afar, its name and its form, taken only as
     * MacInfoAcceptance says (a session pinned to a saved Mac's own key, signed by that key, newer than
     * the one kept; never a guest's, an open door's or an unsaved address's).
     */
    private fun macInfo(l: Live, signed: SignedMacInfo) {
        val s = l.session ?: return
        val t = l.target
        // The record as saved now (a kind 18 earlier in this session may have moved its issuedAt on).
        val mac = t.mac?.let { saved.byMacID(it.macID) }
        when (val v = MacInfoAcceptance.judge(signed, s.macFingerprint, t.pin, mac, t.guest, allowLoopback = BuildConfig.TEST_HOOKS)) {
            is MacInfoAcceptance.Verdict.Accepted -> {
                val m = mac ?: return
                save(saved.updated(m.macID) { it.applying(v) })
                Log.i(TAG, "macinfo: ${v.addresses.size} addresses from ${m.name}${v.info.form?.let { ", a $it" } ?: ""}")
            }
            is MacInfoAcceptance.Verdict.Refused -> Log.i(TAG, "macinfo: not taken (${v.why})")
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
                    routeWord = l.routeWord, rttMs = if (first) null else stream.rttMs, guest = l.target.guest,
                    remote = l.remoteRoute != null,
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
        // A guest's session is up: nothing is saved (t.mac is null), and its 60 s wait for none.
        if (t.guest) {
            guestForget?.cancel()
            guestForget = null
        }
        _state.update { it.copy(status = null, pairing = null) }
        // From afar, the way in ("through Tailscale"); at home, this device's network ("Wi‑Fi").
        l.routeWord = l.remoteRoute?.let(::remoteRouteWord) ?: routeWord()
        // Whether a reconnect may dial where this session ran by itself (ReconnectPolicy.next).
        l.target = l.target.copy(
            away = ReconnectPolicy.wasAway(l.remoteRoute != null, t.rowName != null, t.address.address, facts.localIPv4(), facts.localIPv6()),
        )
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

    /** A session from afar, in the panel's connection line ("Connected · through Tailscale · 48 ms"). */
    private fun remoteRouteWord(route: RemoteRoute): String = when (route) {
        is RemoteRoute.Vpn -> route.service?.let { res.getString(R.string.route_through, it) } ?: res.getString(R.string.route_through_vpn)
        RemoteRoute.Internet -> res.getString(R.string.route_internet)
        RemoteRoute.ByAddress -> res.getString(R.string.route_by_address)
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
        // Through a VPN or over the internet, at most 60 fps (iOS's away rule); by address, what the screen shows.
        val fps = if (l.remoteRoute?.capsFrameRate == true) minOf(device.wantedFps(), 60) else device.wantedFps()
        val v = Viewport(w, h, scale = _state.value.stream?.scale, fps = fps)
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
                OpenDoorKeys.PinRefused.GUEST_ENDED -> endGuest(t.name)
            }
        }
        if (error is RemoteDialFailed) return remoteDialEnded(l, t, error, r)
        // A guest closed right after its handshake, or its key refused, before a first list: the Mac has forgotten it.
        if (t.guest && !connected && l.goodbye == null &&
            (error is ClosedAfterHandshakeException || (error != null && VyuTls.peerRefusedOurKey(error)))
        ) {
            Log.i(TAG, "guest: ${t.name} no longer knows this device")
            return endGuest(t.name)
        }
        // A guest's session lost: its 60 s start now (a reconnect's dial that never connected keeps the first loss's).
        if (t.guest && connected) guestLost(SystemClock.elapsedRealtime())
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
        if (outcome.words == GoodbyePolicy.Words.GUEST_ENDED) return endGuest(_state.value.stream?.macName ?: t.name, outcome.message)
        // Any other goodbye that asks for no reconnect (pairing required, update, a notice): the guest is over now,
        // never a "Guest" row for 60 s that dials a Mac that refused it.
        if (t.guest && GuestPolicy.endedBy(outcome)) forgetGuest("the Mac ended the session: ${outcome.words.name.lowercase()}")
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
            return startReconnect(
                t, outcome.firstDialDelayMs, if (outcome.words == GoodbyePolicy.Words.DISCONNECTED) null else words,
                lostAtMs = SystemClock.elapsedRealtime(), remoteAllowed = outcome.remoteAllowed,
            )
        }
        stopReconnect()
        toConnect(words, action)
    }

    /**
     * A dial from afar that reached no address (ReconnectPolicy.afterRemoteFailure, Swift's remoteDialFailed):
     * a drop counts toward "may no longer know this device" (RefusalSuspicion), as one at home; the
     * reconnect's dial tries again after 2, 4, 8, then 10 s, or, when the Mac answered for good (another
     * key, this device removed, Remote Access off), dials from afar no more and keeps watching the rows;
     * a tap's says why.
     */
    private fun remoteDialEnded(l: Live, t: Target, e: RemoteDialFailed, r: Reconnect?) {
        val name = _state.value.stream?.macName ?: t.name
        val words = remoteWords(e.failure, name, e.candidate)
        val mac = t.mac
        val suspectedNow = e.failure == RemoteDialPolicy.Failure.DROPPED && mac != null && suspicion.dropped(mac.macID)
        when (ReconnectPolicy.afterRemoteFailure(e.failure, automatic = r != null, suspectedNow = suspectedNow)) {
            ReconnectPolicy.AfterRemoteFailure.SUSPECT -> {
                stopReconnect()
                mac?.let { suspected.add(it.macID) }
                toConnect(res.getString(R.string.status_may_not_know, t.name))
            }
            ReconnectPolicy.AfterRemoteFailure.RETRY -> r?.let(::dialFailed)
            ReconnectPolicy.AfterRemoteFailure.END_REMOTE -> {
                val rr = r ?: return
                rr.remoteAllowed = false
                Log.i(TAG, "reconnect: ${t.name} answered for good (${e.failure}); no more dials from afar, the rows still count")
                reconnectLine(words)
                if (foreground) reconnectDial(rr)
            }
            // Once more, as a drop at home is dialed once more (a second one makes it suspected).
            ReconnectPolicy.AfterRemoteFailure.DIAL_AGAIN -> open(l.target)
            ReconnectPolicy.AfterRemoteFailure.SAY_WHY -> toConnect(words)
        }
    }

    /** Why a dial from afar failed (iOS's RemoteCopy.dialFailure, "this ‹iPad›" as "this device"). */
    private fun remoteWords(f: RemoteDialPolicy.Failure, mac: String, c: RemoteDialPolicy.Candidate?): String = when (f) {
        RemoteDialPolicy.Failure.WRONG_MAC -> res.getString(R.string.remote_wrong_mac, mac)
        RemoteDialPolicy.Failure.REVOKED -> res.getString(R.string.remote_revoked, mac)
        RemoteDialPolicy.Failure.DROPPED -> res.getString(R.string.status_unreachable, mac)
        RemoteDialPolicy.Failure.REMOTE_OFF -> res.getString(R.string.remote_off, mac)
        RemoteDialPolicy.Failure.BUSY -> res.getString(R.string.remote_busy, mac)
        RemoteDialPolicy.Failure.REFUSED -> res.getString(R.string.remote_refused, mac)
        RemoteDialPolicy.Failure.VPN_OFF -> c?.let(RemoteDialPolicy::vpnLabel)?.let { res.getString(R.string.remote_vpn_off_named, it, mac) }
            ?: res.getString(R.string.remote_vpn_off, mac)
        RemoteDialPolicy.Failure.NAME_NOT_FOUND -> c?.host?.let {
            res.getString(if (RemoteDialPolicy.isTailscaleName(it)) R.string.remote_name_not_found_ts else R.string.remote_name_not_found, it)
        } ?: res.getString(R.string.status_unreachable, mac)
        RemoteDialPolicy.Failure.NOT_VYU -> res.getString(R.string.remote_not_vyu, c?.display ?: mac)
        RemoteDialPolicy.Failure.NO_ANSWER -> {
            val vpn = c?.let(RemoteDialPolicy::vpnLabel)
            when {
                c != null && c.kind == MacAddress.INTERNET && !c.isName -> res.getString(R.string.remote_no_answer_internet, mac, c.display)
                vpn != null -> res.getString(R.string.remote_no_answer_vpn, mac, vpn)
                else -> res.getString(R.string.remote_no_answer, mac)
            }
        }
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
        // A guest's session closed here (the background, another Mac's session): its 60 s start now.
        if (l.target.guest && l.windowList != null) guestLost(SystemClock.elapsedRealtime())
        l.cancelDial()
        l.noAnswer?.cancel()
        l.desktopAsk?.cancel()
        l.session?.stop()
        video.reset()
        pointerController.reset()
        hostSettings.reset()
    }

    // Reconnect (spec §12, ReconnectPolicy).

    /**
     * [remoteAllowed]: the reconnect may dial a saved Mac from afar (GoodbyePolicy.Outcome.remoteAllowed);
     * a session lost without a word (the background, the link), a saved Mac's. Never a guest's.
     */
    private fun startReconnect(
        target: Target, firstDelayMs: Long, line: String? = null, lostAtMs: Long = SystemClock.elapsedRealtime(),
        remoteAllowed: Boolean = target.mac != null && !target.guest, remoteFromMs: Long = lostAtMs,
    ) {
        stopReconnect()
        val r = Reconnect(target, lostAtMs, remoteAllowed && target.mac != null && !target.guest, facts.pathKey(), remoteFromMs)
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
        // The Mac forgets its guest 60 s after the guest's last session: never a dial past that.
        if (r.target.guest && GuestPolicy.fate(
                held(r.target), sessionUp = false, underWay = true, foreground = true, r.lostAtMs, SystemClock.elapsedRealtime(),
            ) == GuestPolicy.Fate.END
        ) {
            Log.i(TAG, "reconnect: the guest's 60 s are over; not dialing ${r.target.name}")
            return endGuest(r.target.name)
        }
        r.looked = true
        val row = found.firstOrNull { sameMac(it, r.target) }
        val mac = r.target.mac?.let { saved.byMacID(it.macID) }
        val now = SystemClock.elapsedRealtime()
        val candidates = if (row == null && r.remoteAllowed && mac != null) RemoteDialPolicy.candidatesFor(mac, facts.localIPv4()) else emptyList()
        val decision = ReconnectPolicy.next(
            ReconnectPolicy.Look(
                listed = row != null, rowDials = r.rowDials, lastRowDialAtMs = r.lastRowDialAt, remoteAllowed = r.remoteAllowed,
                saved = mac != null, revoked = mac?.revoked == true, guest = r.target.guest, hasCandidates = candidates.isNotEmpty(),
                suspected = mac != null && mac.macID in suspected,
                lastWasAway = r.target.away, remoteFromMs = r.remoteFromMs, nextRemoteAtMs = r.nextRemoteAt,
                pathChanged = facts.pathKey() != r.pathAtLoss, goneAtMs = mac?.let { sightings.goneAt(it.macID) }, nowMs = now,
            ),
        )
        if (r.remoteAllowed && !decision.remoteAllowed) {
            r.remoteAllowed = false
            Log.i(TAG, "reconnect: no more dials of ${r.target.name} from afar; its rows still count")
            // Away, with nothing left to dial but its row: Swift's "Stopped trying…", the rows still watched.
            if (decision.next == ReconnectPolicy.Next.WaitForRow) reconnectLine(res.getString(R.string.reconnect_stopped, r.target.name))
        }
        when (val next = decision.next) {
            ReconnectPolicy.Next.DialRow, ReconnectPolicy.Next.DialLast -> {
                val home = if (row != null) currentTarget(r.target, row) else r.target.copy(candidates = emptyList())
                // Never with any key once a session under the row's name saw one (OpenDoorKeys): another key ends the reconnect.
                val target = home.copy(pin = openKeys.redial(home.door, home.pin, home.rowName))
                r.rowDials++
                r.lastRowDialAt = now
                r.lastWasRemote = false
                val pinned = if (target.door == OpenDoorKeys.Door.OPEN && target.pin != null) ", pinned to the key its last session saw" else ""
                Log.i(TAG, "reconnect: dial ${r.rowDials} to ${target.name} at ${target.label}$pinned")
                open(target, reconnecting = true)
            }
            ReconnectPolicy.Next.DialRemote -> {
                val m = mac ?: return
                r.lastWasRemote = true
                Log.i(TAG, "reconnect: ${r.target.name} from afar, ${candidates.size} addresses (try ${r.remoteFailures + 1})")
                open(remoteTarget(m, candidates).copy(name = r.target.name), reconnecting = true)
            }
            is ReconnectPolicy.Next.WaitRow -> scheduleDial(r, next.atMs - now)
            is ReconnectPolicy.Next.WaitRemote -> {
                Log.i(TAG, "reconnect: ${r.target.name} is not listed; from afar in ${next.atMs - now} ms")
                scheduleDial(r, next.atMs - now)
            }
            ReconnectPolicy.Next.WaitForRow -> {
                r.job?.cancel()
                Log.i(TAG, "reconnect: ${r.target.name} was reached from afar; waiting for its row on this network")
            }
            ReconnectPolicy.Next.Stop -> stoppedTrying(r)
        }
    }

    /** This device's network changed: the reconnect looks again now (it may have left home, which lets a remote dial go). */
    private fun pathChanged() {
        val r = reconnect ?: return
        if (!r.looked || live != null || !foreground) return
        reconnectDial(r)
    }

    /**
     * A reconnect dial that did not connect: from afar, the next after 2, 4, 8, then every 10 s; at home,
     * the line for the dials at home so far and the next look (ReconnectPolicy.next's back-off), or the end.
     */
    private fun dialFailed(r: Reconnect) {
        if (reconnect !== r) return
        if (r.lastWasRemote) {
            r.remoteFailures++
            r.nextRemoteAt = SystemClock.elapsedRealtime() + ReconnectPolicy.remoteRetryMs(r.remoteFailures)
        } else {
            val name = r.target.name
            when (ReconnectPolicy.line(r.rowDials)) {
                ReconnectPolicy.Line.STOPPED -> return stoppedTrying(r)
                ReconnectPolicy.Line.QUIET -> reconnectLine(res.getString(R.string.reconnect_quiet, name))
                ReconnectPolicy.Line.RECONNECTING -> reconnectLine(res.getString(R.string.reconnect_line, name))
            }
        }
        if (foreground) reconnectDial(r)
    }

    private fun stoppedTrying(r: Reconnect) {
        stopReconnect()
        Log.i(TAG, "reconnect: stopped after ${r.rowDials} dials at home")
        toConnect(res.getString(R.string.reconnect_stopped, r.target.name))
    }

    private fun stopReconnect() {
        reconnect?.job?.cancel()
        reconnect = null
    }

    private fun reconnectLine(words: String) {
        _state.update { s -> s.stream?.let { s.copy(stream = it.copy(reconnectLine = words)) } ?: s }
    }

    /** The reconnect's dial of [t]'s Mac at its [row] on this network. */
    private fun currentTarget(t: Target, row: NsdBrowser.Found): Target {
        val address = dialAddress(row)
        return t.copy(address = address, label = hostPort(address.address.hostAddress ?: row.name, address.port), rowName = row.name, candidates = emptyList())
    }

    /** A row of [t]'s Mac: a saved Mac's by its tag, an unsaved one by its row's name. */
    private fun sameMac(f: NsdBrowser.Found, t: Target): Boolean {
        val mac = t.mac ?: return f.name == t.rowName
        val tag = f.txt[RecognitionTag.TXT_KEY] ?: return false
        return mac.matchesTag(tag)
    }

    // The guest (password spec §6.5, GuestPolicy).

    /**
     * The guest's session was lost at [atMs] (or it was let in and has none yet): once its 60 s are
     * over, a reconnect or a dial still waiting for it ends ([endGuest]), else its Mac is forgotten.
     */
    private fun guestLost(atMs: Long) {
        val g = guest ?: return
        guestForget?.cancel()
        guestForget = scope.launch {
            delay(GuestPolicy.forgetInMs(atMs, SystemClock.elapsedRealtime()))
            guestForget = null
            val current = guest
            val held = when {
                current === g -> GuestPolicy.Held.SAME
                current == null -> GuestPolicy.Held.NONE
                else -> GuestPolicy.Held.OTHER
            }
            val l = live
            val sessionUp = l?.target?.guest == true && l.windowList != null
            val underWay = reconnect?.target?.guest == true || (l?.target?.guest == true && l.windowList == null) || resume?.guest == true
            when (GuestPolicy.fate(held, sessionUp, underWay, foreground, atMs, SystemClock.elapsedRealtime())) {
                GuestPolicy.Fate.KEEP -> Unit
                GuestPolicy.Fate.END -> endGuest(g.name)
                GuestPolicy.Fate.FORGET -> forgetGuest("no session for 60 s")
            }
        }
    }

    /** Whether this device still holds the guest [t] dials: the same key, else none (another guest is not [t]'s). */
    private fun held(t: Target): GuestPolicy.Held {
        val g = guest ?: return GuestPolicy.Held.NONE
        return if (t.pin != null && g.fingerprint.contentEquals(t.pin)) GuestPolicy.Held.SAME else GuestPolicy.Held.NONE
    }

    /** The guest's Mac out of memory: its row is a plain one again. */
    private fun forgetGuest(why: String) {
        val g = guest ?: return
        guest = null
        guestForget?.cancel()
        guestForget = null
        Log.i(TAG, "guest: ${g.name} forgotten ($why)")
        refreshRows()
    }

    /** The guest session is over: its Mac forgotten, no reconnect, the connect screen with [message] or "Your guest session on ‹Mac› ended." */
    private fun endGuest(name: String, message: String? = null) {
        forgetGuest("the guest session ended")
        stopReconnect()
        stopLive()
        resume = null
        toConnect(message ?: res.getString(R.string.guest_ended, name))
    }

    // Rows (spec §6, §12).

    private fun refreshRows() {
        val browsingFor = browsingSince?.let { SystemClock.elapsedRealtime() - it } ?: 0L
        val rows = ConnectRows.rows(found.map { FoundRow(it.name, it.txt) }, saved, browsingFor, guest)
        _state.update { it.copy(rows = rows.map(::rowUi)) }
        // TEST ONLY (vyuTapRemote): the first Remote row, once, when it shows.
        if (tapRemoteHook) {
            val remote = rows.firstNotNullOfOrNull { it as? ConnectRows.Row.Remote } ?: return
            tapRemoteHook = false
            Log.i(TAG, "hook: tapping the Remote row of ${remote.mac.name}")
            scope.launch { tapRow(RowKeys.remote(remote.mac.macID)) }
        }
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
            // A paired Mac's glyph by what its kind 18 said; a guest's or an unpaired row's a desktop Mac.
            val laptop = (row.label as? RowLabel.Paired)?.let { ConnectRows.isLaptop(it.mac.form) } ?: false
            RowUi(key = RowKeys.lan(row.found.serviceName), name = row.found.serviceName, word = res.getString(word), status = RowStatuses.of(row.label), laptop = laptop)
        }
        is ConnectRows.Row.Remote -> RowUi(
            key = RowKeys.remote(row.mac.macID), name = row.mac.name, word = res.getString(R.string.row_remote),
            status = RowStatus.REMOTE, kind = RowUi.Kind.REMOTE, subtitle = res.getString(R.string.row_away), laptop = ConnectRows.isLaptop(row.mac.form),
        )
    }

    /** The rows changed: a reconnect whose Mac is listed again dials now; Vyu check taps its row. */
    private fun rowsChanged() {
        val r = reconnect
        if (r != null) {
            val listed = found.any { sameMac(it, r.target) }
            val l = live
            // A dial under way while a reconnect runs has no window list yet (its first ends the reconnect).
            val remoteDial = l != null && r.lastWasRemote && l.windowList == null
            if (ReconnectPolicy.rowTakesOver(listed && !r.listed, r.looked, foreground, dialUnderWay = l != null, dialIsRemote = remoteDial)) {
                Log.i(TAG, "reconnect: ${r.target.name} is listed again${if (remoteDial) "; its row takes over from the dial from afar" else ""}")
                // The race is cancelled; whatever it still returns meets open()'s `live !== l` and is stopped.
                if (remoteDial) stopLive()
                // A row listed afresh starts the home schedule again, as iOS does.
                r.rowDials = 0
                r.lastRowDialAt = null
                r.lastWasRemote = false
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
        // Stopped, or made again: NSD says nothing of what it listed, so every listed Mac went now (LanSightings).
        sightings.browserStopped(SystemClock.elapsedRealtime())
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

        /** A session is connected at its first window list; none in this long and the Mac "didn't answer". */
        const val FIRST_LIST_MS = 10_000L

        /** Steps with a check or an ask in flight: the card's tabs stay put. */
        private val BUSY_STEPS = setOf(PairingUi.Step.ASKING, PairingUi.Step.CHECKING, PairingUi.Step.CHECKING_PASSWORD)
    }
}
