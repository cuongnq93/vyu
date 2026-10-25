package app.sill.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.sill.android.R
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.protocol.model.StreamSource

private val BAR = Color(0xFF141414)
private val TILE = Color(0xFF2A2A2A)

/** The stream screen. For now the bar alone over black; Task 8 puts the picture under it. */
@Composable
fun StreamScreen(stream: StreamUi, client: StreamClient) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        StreamBar(stream, client)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            stream.reconnectLine?.let { Text(it, color = Color.White) }
        }
    }
}

/** The bar over the picture: the Desktop and the Mac's windows to pick from, [extra] buttons, then Disconnect. */
@Composable
internal fun StreamBar(stream: StreamUi, client: StreamClient, extra: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().background(BAR)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "desktop") {
                SourceTile(stringResource(R.string.desktop), null, stream.active == StreamSource.Desktop) { client.select(StreamSource.Desktop) }
            }
            items(stream.windows, key = { it.id }) { w ->
                SourceTile(w.appName, stream.thumbnails[w.id], stream.active == StreamSource.Window(w.id)) { client.select(StreamSource.Window(w.id)) }
            }
        }
        extra()
        TextButton(onClick = client::disconnect) { Text(stringResource(R.string.disconnect), color = Color.White) }
    }
}

@Composable
private fun SourceTile(title: String, image: ImageBitmap?, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.width(96.dp).clip(shape)
            .border(2.dp, if (active) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
            .clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(48.dp).background(TILE, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            if (image != null) Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Text(
            title, color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
