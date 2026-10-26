package app.sill.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.sill.android.R
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.protocol.model.StreamSource
import app.sill.protocol.model.WindowCommand
import app.sill.protocol.model.WindowInfo

private val TILE = Color(0xFF2A2A2A)
private val LIGHTS = Color(0xFF23262C)      // iOS Palette.control
private val CLOSE = Color(0xFFFF5F57)       // macOS's three lights, as iOS draws them
private val MINIMIZE = Color(0xFFFEBC2E)
private val FULL_SCREEN = Color(0xFF28C840)

/**
 * The Desktop and the Mac's windows to pick from (spec §11): a tap streams one. A long press on a
 * window shows macOS's three lights over its tile (iOS's WindowLightsMenu): close, minimize, full
 * screen, which the Mac presses on the window through Accessibility. A touch anywhere else takes them
 * away and clicks nothing; so does the window leaving the list.
 * [hookLights]: TEST ONLY (sillOpen lights), the first window's lights show as after a long press.
 * [compact]: smaller pictures, so a tile fits the phone's 62 dp strip (PhonePortraitLayout.stripHeight).
 */
@Composable
fun WindowStrip(stream: StreamUi, client: StreamClient, modifier: Modifier = Modifier, hookLights: Boolean = false, compact: Boolean = false) {
    var lightsFor by remember { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState()
    // A window that closed or minimized takes its lights with it.
    LaunchedEffect(stream.windows) {
        if (stream.windows.none { it.id == lightsFor }) lightsFor = null
    }
    LaunchedEffect(hookLights) {
        val first = stream.windows.firstOrNull() ?: return@LaunchedEffect
        if (!hookLights) return@LaunchedEffect
        // Its tile comes into view first: the lights hang from it, and a tile off screen is not composed.
        list.scrollToItem(1)
        lightsFor = first.id
    }
    LazyRow(modifier, state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "desktop") {
            SourceTile(stringResource(R.string.desktop), null, stream.active == StreamSource.Desktop, compact = compact, onClick = { client.select(StreamSource.Desktop) })
        }
        items(stream.windows, key = { it.id }) { w ->
            WindowTile(
                w, stream.thumbnails[w.id], active = stream.active == StreamSource.Window(w.id), lightsShown = lightsFor == w.id, compact = compact,
                onSelect = { client.select(StreamSource.Window(w.id)) },
                onHold = { lightsFor = w.id },
                onLight = { action ->
                    lightsFor = null
                    client.windowCommand(w.id, action)
                },
                onDismiss = { lightsFor = null },
            )
        }
    }
}

@Composable
private fun WindowTile(
    window: WindowInfo,
    image: ImageBitmap?,
    active: Boolean,
    lightsShown: Boolean,
    compact: Boolean,
    onSelect: () -> Unit,
    onHold: () -> Unit,
    onLight: (WindowCommand.Action) -> Unit,
    onDismiss: () -> Unit,
) {
    Box {
        SourceTile(window.appName, image, active, compact = compact, onClick = onSelect, onLongClick = onHold, onLongClickLabel = stringResource(R.string.window_actions))
        // Focusable: the popup takes the next touch wherever it lands, and one outside the lights only takes them away.
        if (lightsShown) {
            Popup(alignment = Alignment.Center, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
                WindowLights(onLight)
            }
        }
    }
}

/**
 * A source's tile: its picture (the window's thumbnail; none for the Desktop) over its name, ringed while it streams.
 * [compact]: a 36 dp picture instead of 48, so the whole tile is 60 dp tall.
 */
@Composable
private fun SourceTile(
    title: String,
    image: ImageBitmap?,
    active: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.width(96.dp).clip(shape)
            .border(2.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            // combinedClickable gives the long press the system's timeout and its haptic.
            .combinedClickable(onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(if (compact) 36.dp else 48.dp).background(TILE, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Text(
            title, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun WindowLights(onLight: (WindowCommand.Action) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.background(LIGHTS, shape).border(1.dp, Color.White.copy(alpha = 0.1f), shape).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Light(stringResource(R.string.light_close), CLOSE, "✕") { onLight(WindowCommand.Action.CLOSE) }
        Light(stringResource(R.string.light_minimize), MINIMIZE, "–") { onLight(WindowCommand.Action.MINIMIZE) }
        Light(stringResource(R.string.light_full_screen), FULL_SCREEN, "↗") { onLight(WindowCommand.Action.FULL_SCREEN) }
    }
}

/** One light: a 26 dp circle in a 40 dp target, its symbol for the eye and [label] for TalkBack. */
@Composable
private fun Light(label: String, color: Color, symbol: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(26.dp).background(color, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Text(symbol, color = Color.Black.copy(alpha = 0.65f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}
