package io.github.cuongnq93.vyu.android.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.delay
import io.github.cuongnq93.vyu.protocol.policy.LinkCopy
import io.github.cuongnq93.vyu.protocol.policy.LinkLine
import io.github.cuongnq93.vyu.protocol.policy.StreamLine
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import io.github.cuongnq93.vyu.android.ui.theme.VyuMotion
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.android.ui.theme.vyuTween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.android.TestHooks
import android.os.SystemClock
import io.github.cuongnq93.vyu.android.input.KeyboardSink
import io.github.cuongnq93.vyu.android.input.MainScheduler
import io.github.cuongnq93.vyu.android.session.DevicePrefs
import io.github.cuongnq93.vyu.android.ui.deck.VyuBarActions
import io.github.cuongnq93.vyu.android.ui.theme.Haptic
import io.github.cuongnq93.vyu.android.ui.theme.haptic
import io.github.cuongnq93.vyu.protocol.input.DeckFeedback
import io.github.cuongnq93.vyu.protocol.input.DeckKeys
import io.github.cuongnq93.vyu.protocol.input.DeckTarget
import io.github.cuongnq93.vyu.protocol.input.PointerSpeed
import io.github.cuongnq93.vyu.protocol.input.ModifierLatch
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import androidx.compose.runtime.mutableFloatStateOf
import io.github.cuongnq93.vyu.android.input.TouchSender
import io.github.cuongnq93.vyu.android.input.macTouch
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.video.HevcDecoder
import io.github.cuongnq93.vyu.protocol.layout.StreamLayout
import io.github.cuongnq93.vyu.protocol.video.FrameMapping
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** TEST ONLY: how long after the Mac's first window list the vyuOpen hook acts. */
private const val OPEN_HOOK_DELAY_MS = 1_500L

/** The trackpad's hint shows for this many uses of the stream screen (DevicePrefs.trackpadHints). */
private const val TRACKPAD_HINT_USES = 3

/** The book's hint shows for this many uses of the stream screen (DevicePrefs.bookHints). */
private const val BOOK_HINT_USES = 3

/** Which panel hangs over the picture: one at a time. */
enum class Panel { SETTINGS, APPS }

/**
 * What every arrangement of the stream screen shares: the screen's own state (the open panel, the
 * latched modifiers, what the vyuOpen hook opened), kept in StreamScreen so a turn or a fold keeps
 * it, and the actions on it. A thumbnail's lights and the Aa ruler are ThumbnailStrip's and
 * AaButton's own (Tasks 6 and 7); only the hook's word comes down here.
 */
internal class StreamControls(
    val panel: Panel?,
    val openPanel: (Panel?) -> Unit,
    val keyboardShown: Boolean,
    val toggleKeyboard: () -> Unit,
    /** ⇧ ⌃ ⌥ ⌘ in three states (tap latches, double tap locks), shared by the deck, the key row, the trackpad and the keyboard sink. */
    val modifiers: ModifierLatch,
    val setModifiers: (ModifierLatch) -> Unit,
    /** A click, a character or a key used the latched modifiers: they let go (the locked stay). */
    val spendModifiers: () -> Unit,
    /** The one DeckKeys of the stream screen (the Mac keyboard's keys, the bar's esc and F-keys). */
    val deck: DeckKeys,
    /** fn is held: the Vyu bar shows F1 to F12. */
    val fnHeld: Boolean,
    /** Caps lock, by this device's guess. */
    val capsOn: Boolean,
    val windowOrder: List<Long>,
    val setWindowOrder: (List<Long>) -> Unit,
    /** What the Vyu bar does, made once here for every arrangement. */
    val barActions: VyuBarActions,
    /** The first few uses of the trackpad show its hint (DevicePrefs.trackpadHints < 3). */
    val trackpadHint: Boolean,
    val onTrackpadHintShown: () -> Unit,
    /** The Apps button's centre in the window's pixels, written by the bar; NaN before it is laid out. */
    val appsCenterPx: Float,
    val setAppsCenterPx: (Float) -> Unit,
    /** TEST ONLY (vyuOpen): what the hook opened that a control opens by itself, "lights" or "aa"; null without it. */
    val hookOpened: String?,
    /**
     * Where the arrangement's picture pane is, in the window's pixels: the session's one SurfaceView
     * (StreamScreen's, under every arrangement) is fitted into it, so a turn or a fold only moves it.
     */
    val onPane: (FrameMapping.Rect) -> Unit,
    /** The book's Mac keyboard, anchored at the bottom, is showing (it hides while a panel is open). Not the system keyboard. */
    val macKeyboardShown: Boolean,
    val toggleMacKeyboard: () -> Unit,
    /** The first few uses of the book show its hint (DevicePrefs.bookHints < 3). */
    val bookHint: Boolean,
    val onBookHintShown: () -> Unit,
    /** This device's own settings (Settings › This device), which the panels change and the arrangements read. */
    val prefs: DevicePrefs,
    val touchPicture: Boolean,
    val hapticsTyping: Boolean,
    /** PointerSpeed.factor of the setting. */
    val pointerSpeed: Float,
    /** The Apps drawer's search text: here so the deck's keys can fill it; cleared when the drawer closes. */
    val drawerQuery: String,
    val setDrawerQuery: (String) -> Unit,
    /** The drawer is open over the laptop posture: the deck types into its search field. */
    val drawerDeckTyping: Boolean,
    /** The slow link's line while it shows (LinkLine), already in words; null when it does not. */
    val linkLine: String?,
) {
    /** A bar button's panel: opened, or closed when it is the one open. */
    fun toggle(p: Panel) = openPanel(if (panel == p) null else p)

    /** ThumbnailStrip's hookLights: the first window's lights show as after a long press. */
    val hookLights: Boolean get() = hookOpened == "lights"

    /** AaButton's hookRuler: the Aa ruler shows with no finger on it. */
    val hookRuler: Boolean get() = hookOpened == "aa"
}

/**
 * The stream screen (spec §11): StreamLayout picks the arrangement from the window's size and the
 * fold across it, and each arrangement draws the same parts. The picture's SurfaceView and the
 * keyboard's sink sit outside them: a turn or a fold keeps the decoder on the same Surface (its last
 * frame stays on screen, a still window included: the Mac sends no keyframe for a new viewport), the
 * keyboard and the keys held. Back closes a panel, else disconnects.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamScreen(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, prefs: DevicePrefs, hooks: TestHooks) {
    Immersive()
    var keyboard by remember { mutableStateOf<KeyboardSink?>(null) }
    val keyboardShown = WindowInsets.isImeVisible
    var panel by remember { mutableStateOf<Panel?>(null) }
    // A panel takes the keyboard down while it is open, and puts back one it took (iOS's Settings panel).
    var keyboardBeforePanel by remember { mutableStateOf(false) }
    var modifiers by remember { mutableStateOf(ModifierLatch()) }
    var fnHeld by remember { mutableStateOf(hooks.fnHeld) }
    var capsOn by remember { mutableStateOf(false) }
    var appsCenterPx by remember { mutableFloatStateOf(Float.NaN) }
    val view = LocalView.current
    // One DeckKeys for the whole stream screen: MacKeyboardView's touch handler is not keyed on it.
    val touchPicture by prefs.touchPicture.collectAsStateWithLifecycle()
    val hapticsTyping by prefs.hapticsTyping.collectAsStateWithLifecycle()
    val pointerSpeed by prefs.pointerSpeed.collectAsStateWithLifecycle()
    val typingHaptics by rememberUpdatedState(hapticsTyping)
    val deck = remember {
        DeckKeys(MainScheduler, SystemClock::uptimeMillis) { f ->
            // "Haptics when typing" turns off the key's feel only; a latch still feels like a switch.
            when (f) {
                DeckFeedback.KEY -> if (typingHaptics) view.haptic(Haptic.KEY)
                DeckFeedback.LATCH -> view.haptic(Haptic.LATCH)
                DeckFeedback.UNLATCH -> view.haptic(Haptic.UNLATCH)
            }
        }
    }
    // The latch lives in two places that must agree at once (a second click before a recomposition
    // must not see the old one), so every change goes through here.
    fun setModifiers(m: ModifierLatch) {
        modifiers = m
        deck.setLatch(m)
    }
    var windowOrder by remember(stream.macName) { mutableStateOf(prefs.windowOrder(stream.macName)) }
    val trackpadHint = remember { prefs.trackpadHints < TRACKPAD_HINT_USES }
    var hintCounted by remember { mutableStateOf(false) }
    val bookHint = remember { prefs.bookHints < BOOK_HINT_USES }
    var bookHintCounted by remember { mutableStateOf(false) }
    // The book's Mac keyboard: wanted by the person; it shows only while no panel is open, as the system keyboard does.
    var macKeyboardWanted by remember { mutableStateOf(false) }
    var inBook by remember { mutableStateOf(false) }
    var drawerQuery by remember { mutableStateOf("") }
    // The laptop posture shows the deck's keys; the book's drawer searches with the system keyboard.
    var layoutHasKeys by remember { mutableStateOf(false) }
    // TEST ONLY (vyuOpen): what the hook opened that a control opens by itself: the first window's lights, the Aa ruler.
    var hookOpened by remember { mutableStateOf<String?>(null) }

    fun openPanel(p: Panel?) {
        if (p == panel) return
        val was = panel
        // A key still held on the deck (a repeating return or delete) is let go as the panel changes.
        deck.releaseAll()
        if (was == null) keyboardBeforePanel = keyboardShown
        // Down on every change: the stream's keyboard, or the drawer's search field's.
        if (keyboardShown) keyboard?.hideKeyboard()
        // The drawer's search field had the focus: the sink takes it back.
        if (was == Panel.APPS) keyboard?.requestFocus()
        if (p == null && keyboardBeforePanel) {
            keyboardBeforePanel = false
            keyboard?.showKeyboard()
        }
        // While a panel shows no hardware key reaches the Mac (iOS's panel takes the keyboard): what is
        // held on the Mac comes up as the panel opens, and the sink forwards nothing until it closes.
        if (p != null) {
            keyboard?.releaseHeld()
            deck.releaseAll()
        }
        if (p != Panel.APPS) drawerQuery = ""
        panel = p
    }

    // The Keyboard button: a panel open closes without putting a keyboard back, then the keyboard flips.
    fun toggleKeyboard() {
        val show = !keyboardShown
        keyboardBeforePanel = false
        openPanel(null)
        if (show) keyboard?.showKeyboard() else keyboard?.hideKeyboard()
    }

    // The book's Keyboard button: a panel open closes and the keyboard comes up, else it flips.
    fun toggleMacKeyboard() {
        if (panel != null) {
            openPanel(null)
            macKeyboardWanted = true
        } else {
            macKeyboardWanted = !macKeyboardWanted
        }
    }

    // While the drawer is open over the deck, its keys fill the search field and nothing typed reaches the Mac.
    val deckTyping = panel == Panel.APPS && layoutHasKeys
    val streamNow by rememberUpdatedState(stream)
    // One instance: DeckKeys lets a held key go when its target is replaced by another.
    val macTarget = remember(client) { DeckTarget.Mac(client::sendInput) }
    val deckField = remember {
        object : DeckTarget.Field {
            override fun type(c: Char) { drawerQuery += c }
            override fun delete() { drawerQuery = drawerQuery.dropLast(1) }
            override fun submit() {
                if (openFirstApp(streamNow, client, drawerQuery)) openPanel(null)
            }
            override fun escape() = openPanel(null)
        }
    }
    SideEffect {
        deck.target = if (deckTyping) deckField else macTarget
        deck.onLatch = { modifiers = it }
        deck.onCaps = { capsOn = it }
        deck.onFn = { fnHeld = it }
        deck.onFnTap = { toggleKeyboard() }
    }
    // Made once; each action reads the screen's state as it is when it runs.
    val panelNow by rememberUpdatedState(panel)
    val openPanelNow by rememberUpdatedState<(Panel?) -> Unit> { openPanel(it) }
    val toggleKeyboardNow by rememberUpdatedState<() -> Unit> { toggleKeyboard() }
    val toggleMacKeyboardNow by rememberUpdatedState<() -> Unit> { toggleMacKeyboard() }
    val inBookNow by rememberUpdatedState(inBook)
    val orderPrefs by rememberUpdatedState(stream.macName)
    val barActions = remember(client, deck, stream.macName) {
        VyuBarActions(
            onEsc = { if (panelNow != null) openPanelNow(null) else deck.escape() },
            onDesktop = { client.select(StreamSource.Desktop) },
            onWindow = { client.select(StreamSource.Window(it)) },
            onWindowCommand = client::windowCommand,
            onReorder = { ids ->
                windowOrder = ids
                prefs.setWindowOrder(orderPrefs, ids)
            },
            onApps = { openPanelNow(if (panelNow == Panel.APPS) null else Panel.APPS) },
            onScale = client::setScale,
            onKeyboard = { if (inBookNow) toggleMacKeyboardNow() else toggleKeyboardNow() },
            onSettings = { openPanelNow(if (panelNow == Panel.SETTINGS) null else Panel.SETTINGS) },
            onFunctionKey = deck::functionKey,
        )
    }

    BackHandler(onBack = client::disconnect)
    // Composed after the one above, so it goes first while a panel is open.
    BackHandler(enabled = panel != null) { openPanel(null) }
    // The Apps drawer's search field may take the focus from the keyboard's sink while the drawer is open;
    // once it closes, the sink takes it back, so a hardware keyboard reaches the Mac again.
    LaunchedEffect(keyboard, panel) {
        val sink = keyboard ?: return@LaunchedEffect
        if (panel != Panel.APPS && !sink.hasFocus()) sink.requestFocus()
    }
    OpenHook(hooks.open, stream) { what ->
        when (what) {
            "settings" -> openPanel(Panel.SETTINGS)
            "apps" -> openPanel(Panel.APPS)
            "lights", "aa" -> { hookOpened = what }
        }
    }
    // TEST ONLY (vyuLayout, vyuLayoutAfter): the arrangement the hooks force, which may change mid-session (a fold).
    var forced by remember { mutableStateOf(hooks.layout) }
    val activity = LocalActivity.current
    // TEST ONLY (vyuSystemKeyboard): the Keyboard key's action, once, as a finger would.
    AfterWindowList(if (hooks.systemKeyboard) OPEN_HOOK_DELAY_MS else null, stream) {
        Log.i(TAG, "hook: system keyboard")
        toggleKeyboard()
    }
    AfterWindowList(hooks.turnAfterMs, stream) {
        val a = activity ?: return@AfterWindowList
        val portrait = when (a.requestedOrientation) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> true
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE -> false
            else -> a.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        }
        Log.i(TAG, "hook: turn to ${if (portrait) "landscape" else "portrait"}")
        a.requestedOrientation = if (portrait) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    AfterWindowList(hooks.layoutAfter?.let { hooks.layoutAfterMs }, stream) {
        Log.i(TAG, "hook: layout to ${hooks.layoutAfter}")
        forced = hooks.layoutAfter
    }
    // The arrangement's picture pane in the window's pixels, and this screen's origin there: null until
    // the first arrangement lays its pane out, then the last one's, kept while a turn swaps arrangements.
    var pane by remember { mutableStateOf<FrameMapping.Rect?>(null) }
    // The kind of arrangement last shown in this session: a different one next comes after a fold or a turn.
    var shownKind by remember { mutableStateOf<Any?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // The slow link's line over time: shows at once, lingers 2 s, announced once a spell (iOS's LinkLine).
    val linkWords = remember { LinkLine<StreamLine>() }
    var linkTick by remember { mutableIntStateOf(0) }
    // Snapshot state: LinkLine's own vars are not, so what it shows is copied here after each update, which recomposes.
    var linkShown by remember { mutableStateOf<StreamLine?>(null) }
    val host = stream.settings.host
    val linkAllowed = panel == null
    LaunchedEffect(host, linkAllowed, linkTick) {
        val now = SystemClock.uptimeMillis() / 1000.0
        val say = linkWords.update(LinkCopy.streamLine(host?.link, host?.away), linkAllowed, now)
        linkShown = if (linkWords.visible) linkWords.text else null
        if (say != null) view.announceForAccessibility(linkSentence(view.context, say, stream.macName))
        linkWords.recheckAt?.let { at ->
            delay(((at - SystemClock.uptimeMillis() / 1000.0) * 1000).toLong().coerceAtLeast(0) + 1)
            linkTick++
        }
    }
    val linkLine = linkShown?.let { linkSentence(view.context, it, stream.macName) }
    // A guest's session says so for its first GUEST_PILL_MS after its window list, under any reconnect's line or the link's.
    val guestPill = rememberGuestPill(stream)
    val controls = StreamControls(
        panel = panel,
        openPanel = { openPanel(it) },
        keyboardShown = keyboardShown,
        toggleKeyboard = { toggleKeyboard() },
        modifiers = modifiers,
        setModifiers = { setModifiers(it) },
        spendModifiers = { setModifiers(deck.latch.spent()) },
        deck = deck,
        fnHeld = fnHeld,
        capsOn = capsOn,
        windowOrder = windowOrder,
        setWindowOrder = { ids ->
            windowOrder = ids
            prefs.setWindowOrder(stream.macName, ids)
        },
        barActions = barActions,
        trackpadHint = trackpadHint,
        onTrackpadHintShown = {
            if (!hintCounted) {
                hintCounted = true
                prefs.trackpadHintShown()
            }
        },
        appsCenterPx = appsCenterPx,
        setAppsCenterPx = { appsCenterPx = it },
        hookOpened = hookOpened,
        onPane = { pane = it },
        macKeyboardShown = macKeyboardWanted && panel == null,
        toggleMacKeyboard = { toggleMacKeyboard() },
        bookHint = bookHint,
        onBookHintShown = {
            if (!bookHintCounted) {
                bookHintCounted = true
                prefs.bookHintShown()
            }
        },
        prefs = prefs,
        touchPicture = touchPicture,
        hapticsTyping = hapticsTyping,
        pointerSpeed = PointerSpeed.factor(pointerSpeed),
        drawerQuery = drawerQuery,
        setDrawerQuery = { drawerQuery = it },
        drawerDeckTyping = deckTyping,
        linkLine = linkLine ?: guestPill?.takeIf { stream.reconnectLine == null },
    )
    val fold = rememberFoldInfo()
    LaunchedEffect(fold) { fold?.let { Log.i(TAG, "fold: $it") } }
    Box(Modifier.fillMaxSize().background(LocalDeckColors.current.streamBg).onGloballyPositioned { origin = it.positionInWindow() }) {
        // First, so under everything: the SurfaceView punches through what is drawn before it, and an
        // arrangement drawn after it paints no background over its pane.
        pane?.let { SessionPicture(decoder, FrameMapping.Rect(it.left - origin.x, it.top - origin.y, it.width, it.height)) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val widthDp = maxWidth.value
            val heightDp = maxHeight.value
            val layout = forcedLayout(forced, widthDp, heightDp) ?: StreamLayout.choose(widthDp, heightDp, fold)
            // The cover's landscape bar has neither a trackpad nor a key row; the book has a key row
            // (the Mac keyboard) when it is up, but no trackpad. The device draws its own pointer only
            // where it has a trackpad (PointerPresence), and a latch left from another arrangement goes
            // where there are no keys: unseen, it would turn the next character typed into a shortcut.
            val kind: Any = layout::class
            // The cover's controls fade in when this arrangement follows another (Task 13); a session's first does not.
            val fadeIn = shownKind != null && shownKind != kind
            LaunchedEffect(kind) { shownKind = kind }
            val barOnly = layout is StreamLayout.CoverLandscape
            val noTrackpad = barOnly || layout is StreamLayout.Book
            SideEffect {
                inBook = layout is StreamLayout.Book
                layoutHasKeys = layout is StreamLayout.Laptop
            }
            LaunchedEffect(noTrackpad) { client.setPortraitPointer(!noTrackpad) }
            LaunchedEffect(barOnly) { if (barOnly) setModifiers(modifiers.cleared()) }
            LaunchedEffect(layout, widthDp, heightDp) {
                Log.i(TAG, "layout: $layout at ${widthDp.roundToInt()}×${heightDp.roundToInt()} dp")
            }
            when (layout) {
                is StreamLayout.Laptop -> LaptopScreen(stream, client, decoder, controls, layout)
                is StreamLayout.Book -> BookScreen(stream, client, decoder, controls, layout)
                StreamLayout.CoverPortrait -> PhonePortraitScreen(stream, client, decoder, controls, fadeIn)
                StreamLayout.CoverLandscape -> LandscapeLayout(stream, client, decoder, controls, fadeIn)
            }
        }
        // The keyboard's sink: 1 dp, focused from the start, so a hardware keyboard reaches the Mac with
        // or without the soft one. It leaves the focus to the drawer's search field, types with the
        // key row's latched modifiers, and forwards nothing while a panel is open.
        AndroidView(
            factory = { context ->
                KeyboardSink(context, client::sendInput).also { sink ->
                    sink.takesFocusBack = { panel != Panel.APPS }
                    sink.forwarding = { panel == null }
                    sink.latched = { modifiers.active }
                    sink.onLatchSpent = { setModifiers(deck.latch.spent()) }
                    keyboard = sink
                    sink.post { sink.requestFocus() }
                }
            },
            modifier = Modifier.size(1.dp),
        )
    }
}

/**
 * TEST ONLY (Vyu check's vyuLayout): an arrangement the hook asks for, whatever the size; null for
 * the size's own. `laptop` goes through StreamLayout.choose with a stand-in hinge across the middle,
 * `book` with a stand-in fold down it. Plan 3's names still work: tabletop and halves are laptop,
 * phone is cover, landscape is coverland.
 */
private fun forcedLayout(name: String?, widthDp: Float, heightDp: Float): StreamLayout? = when (name) {
    "laptop", "tabletop", "halves" -> StreamLayout.choose(widthDp, heightDp, StreamLayout.standInHinge(widthDp, heightDp))
    "book" -> StreamLayout.choose(widthDp, heightDp, StreamLayout.standInFold(widthDp, heightDp))
    "cover", "phone" -> StreamLayout.CoverPortrait
    "coverland", "landscape" -> StreamLayout.CoverLandscape
    else -> null
}

/**
 * The session's one SurfaceView, the decoder's (VideoSurface), fitted into [pane] (in this screen's
 * pixels) by the picture's size; before the size is known it fills the pane, so the decoder has a
 * Surface when the first keyframe comes. A turn or a fold moves and resizes it: the same Surface
 * (HevcDecoder.setSurface's fast path), the codec running, its last frame scaled to the new size.
 */
@Composable
private fun SessionPicture(decoder: HevcDecoder, pane: FrameMapping.Rect) {
    val density = LocalDensity.current
    val videoSize by decoder.size.collectAsStateWithLifecycle()
    val fitted = videoSize?.let { FrameMapping.fit(pane.width, pane.height, it.width, it.height) }
    val rect = fitted?.let { FrameMapping.Rect(pane.left + it.left, pane.top + it.top, it.width, it.height) } ?: pane
    VideoSurface(
        decoder,
        Modifier
            .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() }),
    )
}

/**
 * The picture's pane in an arrangement, touched directly (spec §10) unless [touch] is off (Touch the picture), with the Mac's pointer over the
 * picture, the decoder's notice and the reconnect line. The picture itself is StreamScreen's
 * SurfaceView, fitted into this pane, which [onPane] reports in the window's pixels; the pane draws no
 * background, so the picture shows through it. Its size, in dp, is the session's viewport (a phone's
 * 16:10 pane, the rest under the landscape bar, a split's top).
 */
@Composable
internal fun Picture(stream: StreamUi, client: StreamClient, decoder: HevcDecoder, onPane: (FrameMapping.Rect) -> Unit, modifier: Modifier, touch: Boolean = true, linkLine: String? = null) {
    val density = LocalDensity.current
    val videoSize by decoder.size.collectAsStateWithLifecycle()
    var panel by remember { mutableStateOf(IntSize.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sender = remember(client) {
        TouchSender(client::sendInput, density.density) { view.haptic(Haptic.LONG_PRESS) }
    }
    var coastJob by remember { mutableStateOf<Job?>(null) }
    Box(
        modifier
            .onSizeChanged { size ->
                panel = size
                client.viewport(size.width / density.density.toDouble(), size.height / density.density.toDouble())
            }
            .onGloballyPositioned {
                origin = it.positionInWindow()
                if (it.size.width > 0 && it.size.height > 0) {
                    onPane(FrameMapping.Rect(origin.x, origin.y, it.size.width.toFloat(), it.size.height.toFloat()))
                }
            },
    ) {
        val fitted = videoSize?.let { FrameMapping.fit(panel.width.toFloat(), panel.height.toFloat(), it.width, it.height) }
        if (fitted != null) {
            LaunchedEffect(fitted, origin) {
                Log.i(
                    TAG,
                    "stream: picture on screen at ${(origin.x + fitted.left).roundToInt()},${(origin.y + fitted.top).roundToInt()} " +
                        "${fitted.width.roundToInt()}x${fitted.height.roundToInt()} px",
                )
            }
        }
        SideEffect { sender.rect = fitted }
        // "Touch the picture" off (the laptop posture): the pane takes no touch, so nothing is sent; the pointer and the pill still draw.
        if (touch) {
            Box(
                Modifier.matchParentSize().macTouch(sender) {
                    if (coastJob?.isActive != true) {
                        coastJob = scope.launch {
                            var last = withFrameNanos { it }
                            while (true) {
                                val now = withFrameNanos { it }
                                if (!sender.step((now - last) / 1e9)) break
                                last = now
                            }
                        }
                    }
                },
            )
        }
        PointerSprite(client, fitted, Modifier.matchParentSize())
        DecoderNotice(decoder, stream, client, Modifier.align(Alignment.Center))
        // Reconnecting: the last frame stays, under a translucent dim (not a solid fill: the SurfaceView shows through).
        val reconnect = stream.reconnectLine
        val reduce = rememberReduceMotion()
        val dim by animateFloatAsState(if (reconnect != null) 1f else 0f, vyuTween(if (reconnect != null) VyuMotion.PANEL_IN else VyuMotion.PANEL_OUT, LinearEasing, reduce), label = "streamDim")
        if (dim > 0f) Box(Modifier.matchParentSize().background(LocalDeckColors.current.streamDim.copy(alpha = LocalDeckColors.current.streamDim.alpha * dim)))
        val pillText = reconnect ?: linkLine
        StatusPillHost(pillText, waiting = reconnect != null, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp, start = 16.dp, end = 16.dp))
    }
}

/**
 * Under an open panel (iOS's clear catcher, Task 4), where [modifier] puts it: over the picture, or a
 * phone's dim rectangles. It stays clear, so the picture stays in view; a tap closes the panel, and no
 * touch under it reaches the Mac. The bar stays live.
 */
@Composable
internal fun PanelScrim(modifier: Modifier = Modifier, onClose: () -> Unit) {
    val close by rememberUpdatedState(onClose)
    Box(modifier.pointerInput(Unit) { detectTapGestures { close() } })
}

/**
 * TEST ONLY (Vyu check's `vyuOpen`, TestHooks; Task 4's, unchanged): [apply] with [open], once per
 * stream screen, [OPEN_HOOK_DELAY_MS] after the session's window list is in (the stream screen shows
 * from the first one; a screen that comes up under a reconnect's line waits for its session), so a
 * photograph finds what it opens. Nothing without the extra.
 */
@Composable
internal fun OpenHook(open: String?, stream: StreamUi, apply: (String) -> Unit) {
    val current by rememberUpdatedState(stream)
    val act by rememberUpdatedState(apply)
    LaunchedEffect(Unit) {
        val what = open ?: return@LaunchedEffect
        snapshotFlow { current.reconnectLine == null }.first { it }
        delay(OPEN_HOOK_DELAY_MS)
        Log.i(TAG, "hook: open $what")
        act(what)
    }
}

/**
 * TEST ONLY (Vyu check's vyuTurnAfterMs, vyuLayoutAfter): [act] once per stream screen, [delayMs]
 * after the session's window list is in, as [OpenHook]; nothing when [delayMs] is null.
 */
@Composable
private fun AfterWindowList(delayMs: Long?, stream: StreamUi, act: () -> Unit) {
    val current by rememberUpdatedState(stream)
    val action by rememberUpdatedState(act)
    LaunchedEffect(Unit) {
        val wait = delayMs ?: return@LaunchedEffect
        snapshotFlow { current.reconnectLine == null }.first { it }
        delay(wait)
        action()
    }
}

/**
 * "Guest session" for [GUEST_PILL_MS] once a guest's session has its window list (spec Q10), once per
 * stream screen; null otherwise.
 */
@Composable
private fun rememberGuestPill(stream: StreamUi): String? {
    val current by rememberUpdatedState(stream)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { current.guest && current.reconnectLine == null }.first { it }
        shown = true
        delay(GUEST_PILL_MS)
        shown = false
    }
    return if (shown && stream.guest) stringResource(R.string.guest_session) else null
}

/** How long a guest's session says "Guest session" over the picture. */
private const val GUEST_PILL_MS = 4_000L

/** The system bars hide while the picture shows; a swipe from the edge brings them back for a moment. */
@Composable
private fun Immersive() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** The stream screen's slow-link line in words (res/values/strings.xml). */
internal fun linkSentence(context: android.content.Context, line: StreamLine, macName: String): String = when (line) {
    is StreamLine.CantKeepUp -> context.getString(R.string.link_cant_keep_up, line.quality)
    StreamLine.TooSlow -> context.getString(R.string.link_too_slow, macName)
}
