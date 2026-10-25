package app.sill.android.session

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.sill.android.R
import app.sill.android.TAG
import app.sill.protocol.Outcome
import app.sill.protocol.client.ClosedAfterHandshakeException
import app.sill.protocol.client.LinkSecond
import app.sill.protocol.client.LiveSession
import app.sill.protocol.client.PairingClient
import app.sill.protocol.model.Goodbye
import app.sill.protocol.model.InputEvent
import app.sill.protocol.model.InputEventSerializer
import app.sill.protocol.model.PairResult
import app.sill.protocol.model.StreamSource
import app.sill.protocol.model.StreamSourceSerializer
import app.sill.protocol.model.Viewport
import app.sill.protocol.model.WindowList
import app.sill.protocol.model.WireJson
import app.sill.protocol.pairing.AddressParser
import app.sill.protocol.pairing.Base64Url
import app.sill.protocol.pairing.PairingCode
import app.sill.protocol.pairing.SafeText
import app.sill.protocol.policy.AutoDesktop
import app.sill.protocol.policy.GoodbyePolicy
import app.sill.protocol.policy.RefusalSuspicion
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
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The app's one connection to a Mac, for the life of the process (spec §3, §6–§8): it dials, pairs,
 * runs the session and says on [state] what the screens show. Every public function and every change
 * of state runs on the main thread; blocking work runs on Dispatchers.IO; the session's reader thread
 * hands video straight to [video] and posts everything else here.
 */
class StreamClient(
    context: Context,
    private val credentials: DeviceCredentials,
    private val store: SavedMacsFile,
    private val device: DeviceInfo,
    private val video: VideoSink,
) {
    private val res = context.resources
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val storeQueue = Dispatchers.IO.limitedParallelism(1)
    private val pairing = PairingClient(credentials, device.name, device.model)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var saved: SavedMacs = store.load()

    /** Where a dial goes, and what is known of the Mac there. */
    private data class Target(
        val address: InetSocketAddress,
        /** [hostPort] of the address: what [SavedMac.lastWorked] keeps. */
        val label: String,
        /** What the screens call the Mac until a window list names it. */
        val name: String,
        val mac: SavedMac?,
        /** The key to pin: a saved Mac's; null takes any P-256 key (an open door). */
        val pin: ByteArray?,
        val rowName: String? = null,
    )

    /** One session, from its dial to its end. */
    private class Live(val target: Target) {
        val dial = SillTls.Dial()
        var session: LiveSession? = null
        var windowList: WindowList? = null
        var goodbye: Goodbye? = null
        var noAnswer: Job? = null
        var desktopAsk: Job? = null
        var seconds = 0
    }

    /** A Mac showing its code for [target]: the key that answered the ask, which the code's connection pins. */
    private class Asked(val target: Target, val macKey: ByteArray)

    private class NoAnswerException : IOException("no window list within 10 s")

    @Volatile private var live: Live? = null
    private var asked: Asked? = null
    private var pairingJob: Job? = null
    private var pairingDial: SillTls.Dial? = null
    private var viewport: Pair<Double, Double>? = null
    private val autoDesktop = AutoDesktop()
    private val suspicion = RefusalSuspicion()

    /** Macs that may no longer know this device: the next connection to one asks first. */
    private val suspected = HashSet<String>()

    // The screens call these, on the main thread.

    /** "Connect by address": host[:port], always TLS (spec §6). An address a saved Mac was last reached at opens its session pinned. */
    fun connectAddress(text: String) {
        val parsed = when (val r = AddressParser.parse(text.trim())) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> return status(res.getString(R.string.status_bad_address))
        }
        val port = parsed.port ?: DEFAULT_PORT
        cancelPairing(quietly = true)
        status(res.getString(R.string.status_connecting, parsed.host))
        scope.launch {
            val address = withContext(Dispatchers.IO) {
                try {
                    InetSocketAddress(InetAddress.getByName(parsed.host), port)
                } catch (e: IOException) {
                    null
                }
            } ?: return@launch status(res.getString(R.string.status_no_such_host, parsed.host))
            val label = hostPort(parsed.host, port)
            val mac = saved.byAddress(label)
            if (mac != null && !mac.revoked && mac.macID !in suspected) {
                open(Target(address, label, mac.name, mac, mac.fingerprintBytes))
            } else {
                ask(Target(address, label, mac?.name ?: parsed.host, mac, mac?.fingerprintBytes))
            }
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
        autoDesktop.userPicked(SystemClock.elapsedRealtime())
        live?.session?.send(Kind.SELECT_SOURCE, StreamSourceSerializer, source)
    }

    fun sendInput(events: List<InputEvent>) {
        val s = live?.session ?: return
        for (e in events) s.send(Kind.INPUT, InputEventSerializer, e)
    }

    /** The picture's panel in dp (spec §10): sent now while a session runs, else when one starts. */
    fun viewport(widthDp: Double, heightDp: Double) {
        val v = widthDp to heightDp
        if (v == viewport) return
        viewport = v
        sendViewport()
    }

    /** Disconnect: no word to the Mac, and no reconnect. */
    fun disconnect() {
        val name = _state.value.stream?.macName
        stopLive()
        Log.i(TAG, "session: disconnected by this device")
        toConnect(name?.let { res.getString(R.string.status_disconnected, it) })
    }

    // Pairing (spec §7).

    private fun ask(target: Target) {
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
                    lastWorked = a.target.label,
                )
                save(saved.paired(mac))
                suspected.remove(mac.macID)
                asked = null
                _state.update { it.copy(pairing = null) }
                Log.i(TAG, "pairing: paired with ${mac.name} (${mac.macID})")
                open(a.target.copy(name = mac.name, mac = mac, pin = answer.macFingerprint))
            }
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

    private fun open(target: Target) {
        stopLive()
        val l = Live(target)
        live = l
        status(res.getString(R.string.status_connecting, target.name))
        Log.i(TAG, "session: dialing ${target.name} at ${target.label}")
        scope.launch {
            val opened = withContext(Dispatchers.IO) {
                runCatching { LiveSession.open(target.address, credentials, target.pin, device.hello(), device.label, listener(l), l.dial) }
            }
            if (live !== l) {
                opened.getOrNull()?.stop()
                return@launch
            }
            opened.fold(
                onSuccess = { s ->
                    l.session = s
                    s.start()
                    l.noAnswer = scope.launch {
                        delay(FIRST_LIST_MS)
                        if (live === l && l.windowList == null) ended(l, NoAnswerException())
                    }
                },
                onFailure = { e -> ended(l, e) },
            )
        }
    }

    private fun listener(l: Live) = object : LiveSession.Listener {
        override fun onMessage(message: MessageReader.Message) {
            if (live !== l) return
            when (message.header.kind) {
                Kind.FRAME -> video.frame(message.header, message.payload, message.length)
                Kind.PARAMETER_SETS -> ParameterSets.decode(message.payload)?.let(video::parameterSets)
                Kind.THUMBNAIL -> {
                    val t = ImageBlob.decodeThumbnail(message.payload) ?: return
                    val image = BitmapFactory.decodeByteArray(t.jpeg, 0, t.jpeg.size)?.asImageBitmap() ?: return
                    scope.launch { thumbnail(l, t.windowID, image) }
                }
                else -> scope.launch { handle(l, message) }
            }
        }

        override fun onSecond(second: LinkSecond) {
            if (++l.seconds % 5 == 0) Log.i(TAG, "link: ${second.fps} fps, frame age ${second.frameAgeMs} ms, rtt ${second.rttMs} ms")
        }

        override fun onEnded(error: Throwable?) {
            scope.launch { ended(l, error) }
        }
    }

    private fun handle(l: Live, m: MessageReader.Message) {
        if (live !== l) return
        when (m.header.kind) {
            Kind.WINDOW_LIST -> WireJson.decode<WindowList>(m.payload)?.let { windowList(l, it) }
            Kind.GOODBYE -> l.goodbye = WireJson.decode<Goodbye>(m.payload) ?: Goodbye("")
            else -> Unit // kinds 4, 5, 14, 16, 18 and 26: plans 3 and 4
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
            val stream = s.stream ?: StreamUi(macName)
            s.copy(
                stream = stream.copy(
                    macName = macName, windows = list.windows, active = list.active,
                    thumbnails = stream.thumbnails.filterKeys { it in listed }, reconnectLine = null,
                ),
            )
        }
        scheduleDesktop(l, list.active, previous)
    }

    private fun connected(l: Live, macName: String, list: WindowList) {
        l.noAnswer?.cancel()
        suspicion.connected()
        val t = l.target
        t.mac?.let { mac ->
            save(saved.updated(mac.macID) { it.copy(name = macName, lastConnectedAt = now(), lastWorked = t.label, bonjourName = t.rowName ?: it.bonjourName) })
        }
        _state.update { it.copy(status = null, pairing = null) }
        Log.i(TAG, "session: connected to $macName, ${list.windows.size} windows, active ${list.active}")
        sendViewport()
    }

    private fun thumbnail(l: Live, windowID: Long, image: ImageBitmap) {
        if (live !== l) return
        _state.update { s -> s.stream?.let { st -> s.copy(stream = st.copy(thumbnails = st.thumbnails + (windowID to image))) } ?: s }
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

    private fun sendViewport() {
        val (w, h) = viewport ?: return
        val l = live ?: return
        if (l.windowList == null) return
        val v = Viewport(w, h, scale = null, fps = device.wantedFps())
        l.session?.send(Kind.VIEWPORT, Viewport.serializer(), v)
        Log.i(TAG, "session: viewport ${w.roundToInt()}×${h.roundToInt()} dp, ${v.fps} fps")
    }

    private fun ended(l: Live, error: Throwable?) {
        if (live !== l) return
        live = null
        l.noAnswer?.cancel()
        l.desktopAsk?.cancel()
        l.session?.stop()
        video.reset()
        val t = l.target
        val connected = l.windowList != null
        val why = error?.let { "${it::class.simpleName}: ${it.message}" } ?: l.goodbye?.let { "goodbye ${it.reason}" } ?: "closed by the Mac"
        Log.i(TAG, "session: ended ($why)")
        if (error is PinMismatchException) return toConnect(res.getString(R.string.status_not_that_mac, t.name))
        // A saved Mac that closes right after a pinned handshake may no longer know this device: twice in a row says so.
        val dropped = !connected && l.goodbye == null && t.mac != null &&
            (error is ClosedAfterHandshakeException || (l.session != null && error !is NoAnswerException))
        if (dropped) {
            if (!suspicion.dropped()) return open(t)
            suspected.add(t.mac.macID)
            return toConnect(res.getString(R.string.status_may_not_know, t.name))
        }
        if (!connected && l.goodbye == null) {
            return toConnect(res.getString(if (error is NoAnswerException) R.string.status_no_answer else R.string.status_unreachable, t.name))
        }
        val outcome = GoodbyePolicy.outcome(l.goodbye, saved = t.mac != null)
        t.mac?.let { mac -> if (outcome.revoke) save(saved.updated(mac.macID) { it.copy(revoked = true) }) }
        toConnect(outcome.message ?: goodbyeWords(outcome, _state.value.stream?.macName ?: t.name))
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
        GoodbyePolicy.Words.CLOSED -> res.getString(if (o.reconnect) R.string.end_closed_reconnect else R.string.end_closed, mac)
    }

    private fun stopLive() {
        val l = live ?: return
        live = null
        l.dial.cancel()
        l.noAnswer?.cancel()
        l.desktopAsk?.cancel()
        l.session?.stop()
        video.reset()
    }

    private fun toConnect(words: String?) {
        _state.update { UiState(rows = it.rows, status = words) }
    }

    private fun status(words: String?) {
        _state.update { it.copy(status = words) }
    }

    private fun save(macs: SavedMacs) {
        saved = macs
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
    }
}
