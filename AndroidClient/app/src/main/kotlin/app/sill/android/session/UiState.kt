package app.sill.android.session

import androidx.compose.ui.graphics.ImageBitmap
import app.sill.protocol.model.StreamSource
import app.sill.protocol.model.WindowInfo

/** Everything the screens show, from StreamClient. A non-null [stream] means the stream screen. */
data class UiState(
    /** The connect screen's status line. */
    val status: String? = null,
    /** The Macs on this network, then the saved Macs it does not list (ConnectRows). */
    val rows: List<RowUi> = emptyList(),
    val pairing: PairingUi? = null,
    val stream: StreamUi? = null,
)

data class PairingUi(val macName: String, val step: Step, val error: String? = null) {
    enum class Step { ASKING, CODE, CHECKING }
}

data class StreamUi(
    val macName: String,
    val windows: List<WindowInfo> = emptyList(),
    val active: StreamSource = StreamSource.None,
    val thumbnails: Map<Long, ImageBitmap> = emptyMap(),
    /** Over the picture while the session is being made again (Task 10). */
    val reconnectLine: String? = null,
)

/** [kind]: a row of the Macs on this network, or a saved Mac this network does not list. */
data class RowUi(val key: String, val name: String, val word: String, val kind: Kind = Kind.LAN) {
    enum class Kind { LAN, SAVED }
}
