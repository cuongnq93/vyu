package io.github.cuongnq93.vyu.android.session

import androidx.compose.ui.graphics.ImageBitmap
import io.github.cuongnq93.vyu.protocol.model.AppInfo
import io.github.cuongnq93.vyu.protocol.model.HostSettingsState
import io.github.cuongnq93.vyu.protocol.model.StreamSettings
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.model.WindowInfo
import io.github.cuongnq93.vyu.protocol.policy.PairingTab
import io.github.cuongnq93.vyu.protocol.policy.RowStatus
import io.github.cuongnq93.vyu.protocol.policy.SettingsField
import io.github.cuongnq93.vyu.protocol.policy.StatusAction

/** Everything the screens show, from StreamClient. A non-null [stream] means the stream screen. */
data class UiState(
    /** The connect screen's status line. */
    val status: String? = null,
    /** A button beside [status] ("Pair"); cleared by the next tap on a row or connection. */
    val statusAction: StatusAction? = null,
    /** The Macs on this network, then the saved Macs it does not list (ConnectRows). */
    val rows: List<RowUi> = emptyList(),
    val pairing: PairingUi? = null,
    val stream: StreamUi? = null,
    /** The Add a Mac sheet; null while it is closed. */
    val addMac: AddMacUi? = null,
    /** A vyu://pair link from another app, waiting for the person's confirmation; never dialed before it. */
    val linkOffer: LinkOfferUi? = null,
)

/**
 * What the confirmation shows of a link from another app: the Mac's name, the first address it names.
 * Never the link's secret.
 */
data class LinkOfferUi(val name: String, val address: String? = null)

/**
 * The Add a Mac sheet (spec Q6): an address, then a password or the code, or a pasted vyu://pair link.
 * [tab]: the one shown; [step] CHECKING while a password or a code is being checked (its fields locked);
 * [error] under the fields; [retryAtMs]: until when the action stays off after a pause or a busy
 * (SystemClock.elapsedRealtime). What was typed is the sheet's own, never here.
 */
data class AddMacUi(
    val step: Step = Step.EDITING,
    val error: String? = null,
    val tab: PairingTab = PairingTab.PASSWORD,
    val retryAtMs: Long? = null,
) {
    enum class Step { EDITING, CHECKING }
}

/**
 * The pairing card. [tabs]: Password and Code for a Mac that takes a password, else Code alone; [tab]
 * the one shown. [note]: why there is no password (a Mac with a new key, another Mac under a saved
 * name). [retryAtMs]: until when Pair stays off after a pause or a busy (SystemClock.elapsedRealtime).
 */
data class PairingUi(
    val macName: String,
    val step: Step,
    val error: String? = null,
    val tabs: List<PairingTab> = listOf(PairingTab.CODE),
    val tab: PairingTab = PairingTab.CODE,
    val note: String? = null,
    val retryAtMs: Long? = null,
) {
    enum class Step {
        /** The Password tab: nothing sent yet, Pair once something is typed. */
        PASSWORD,

        /** The Code tab before the Mac was asked: "Ask ‹Mac› for a Code". */
        ASK,
        ASKING,
        CODE,
        CHECKING,
        CHECKING_PASSWORD,
    }
}

data class StreamUi(
    val macName: String,
    val windows: List<WindowInfo> = emptyList(),
    val active: StreamSource = StreamSource.None,
    val thumbnails: Map<Long, ImageBitmap> = emptyMap(),
    /** Over the picture while the session is being made again (Task 10). */
    val reconnectLine: String? = null,
    val settings: SettingsUi = SettingsUi(),
    /**
     * How the session reaches the Mac: from afar its way in ("through Tailscale", "over the internet",
     * "by address"); at home "Wi‑Fi" when this device's network was Wi‑Fi as it connected; else null.
     */
    val routeWord: String? = null,
    /** The worst round trip of the last second that measured one, in ms; null until the session has one. */
    val rttMs: Int? = null,
    /** The Mac's installed apps (kind 5), in its order: the Apps drawer's "All apps". */
    val apps: List<AppInfo> = emptyList(),
    /** App icons (kind 4) by bundle ID. */
    val icons: Map<String, ImageBitmap> = emptyMap(),
    /** Aa (kind 9's scale): null until the first pick, which leaves the Mac window alone. Kept across a reconnect. */
    val scale: Double? = null,
    /** A guest's session (the one-time password): saved nowhere, over 60 s after it is lost. */
    val guest: Boolean = false,
    /** A session from afar (RemoteConnector's): the Settings panel's lock glyph. */
    val remote: Boolean = false,
)

/** The Settings panel's data (HostSettingsController). */
data class SettingsUi(
    /** The Mac's last kind 16 on this session, `answering` stripped; null before one. */
    val host: HostSettingsState? = null,
    /** `host.settings` with this device's unanswered picks laid over it. */
    val displayed: StreamSettings? = null,
    /** Fields with a pick waiting for its answer. */
    val pending: Set<SettingsField> = emptySet(),
    /** No kind 16 within 2 s of the first window list: the Mac's Vyu is too old to be changed from here. */
    val unsupported: Boolean = false,
    /** A pick that went back: "‹Mac› kept its setting." or "‹Mac› didn’t answer. Try again." Cleared by the next pick. */
    val notice: String? = null,
)

/**
 * [kind]: a row of the Macs on this network, or a saved Mac this network does not list. [subtitle]: a
 * second line under the name (a Remote row's "Away from home"). [laptop]: the row's glyph is a laptop
 * (a saved Mac whose kind 18 said so), else a desktop Mac.
 */
data class RowUi(
    val key: String,
    val name: String,
    val word: String,
    val status: RowStatus,
    val kind: Kind = Kind.LAN,
    val subtitle: String? = null,
    val laptop: Boolean = false,
) {
    enum class Kind { LAN, REMOTE }
}
