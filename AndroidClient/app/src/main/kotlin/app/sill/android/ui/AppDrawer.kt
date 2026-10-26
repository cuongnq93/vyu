package app.sill.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sill.android.R
import app.sill.android.session.StreamClient
import app.sill.android.session.StreamUi
import app.sill.protocol.model.StreamSource
import app.sill.protocol.policy.AppDrawerModel
import kotlin.math.sqrt

private val DRAWER = Color(0xFF16181C)        // iOS Palette.bar
private val CONTROL = Color(0xFF23262C)       // Palette.control: the search field, the streaming app's row
private val TEXT = Color(0xFFEEF0F3)          // Palette.text
private val MUTED = Color(0xFFA4ABB5)         // Palette.muted: headers, window counts, the placeholder
private val ICON_FALLBACK = Color(0xFF3A3D44) // Palette.iconFallback

/**
 * The Apps drawer (spec §11, iOS's AppDrawer): what runs on the Mac, grouped from its window list in
 * front-to-back order ("Open now"), then every installed app with no window, by name ("All apps"); a
 * search narrows both (AppDrawerModel). An open app streams its first window, or its next one when it
 * already shows; a closed one launches on the Mac, which then streams its first window itself. Either
 * closes the drawer. While the search field has the focus, the stream screen's KeyboardSink leaves it
 * there (StreamScreen sets the sink's takesFocusBack). Its height follows its list up to the room it
 * is given, as the Settings panel's does.
 */
@Composable
fun AppDrawer(stream: StreamUi, client: StreamClient, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val open = remember(stream.windows, query) { AppDrawerModel.openApps(stream.windows, query) }
    val closed = remember(stream.apps, stream.windows, query) { AppDrawerModel.closedApps(stream.apps, stream.windows, query) }
    val streaming = AppDrawerModel.activeBundleID(stream.windows, stream.active)

    // A pick takes the search field's keyboard down first: the drawer goes, its keyboard would stay.
    fun pick(action: () -> Unit) {
        if (searchFocused) focus.clearFocus()
        action()
        onClose()
    }

    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .imePadding()
            .wrapContentHeight(Alignment.Top)
            .padding(8.dp)
            .shadow(24.dp, shape)
            .background(DRAWER, shape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            // A tap on the drawer's own background stops here: the clear catcher under it would close it.
            .pointerInput(Unit) {}
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SearchField(
            query,
            onQuery = { query = it },
            placeholder = stringResource(R.string.apps_search, stream.macName),
            onFocus = { searchFocused = it },
            onSearch = { focus.clearFocus() },
        )
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (open.isNotEmpty()) {
                item(key = "open") { Header(stringResource(R.string.apps_open_now)) }
                items(open, key = { "open:${it.bundleID}" }) { app ->
                    DrawerRow(
                        app.name, stream.icons[app.bundleID], highlighted = app.bundleID == streaming,
                        trailing = pluralStringResource(R.plurals.apps_windows, app.windows.size, app.windows.size), height = 50.dp,
                    ) {
                        pick { AppDrawerModel.windowToShow(app, stream.active)?.let { client.select(StreamSource.Window(it)) } }
                    }
                }
            }
            if (closed.isNotEmpty()) {
                item(key = "all") { Header(stringResource(R.string.apps_all), Modifier.padding(top = 2.dp)) }
                items(closed, key = { "app:${it.bundleID}" }) { app ->
                    DrawerRow(app.name, stream.icons[app.bundleID], highlighted = false, trailing = null, height = 46.dp) {
                        pick { client.launch(app.bundleID) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, placeholder: String, onFocus: (Boolean) -> Unit, onSearch: () -> Unit) {
    val description = stringResource(R.string.apps_search_description)
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) }.semantics { contentDescription = description },
        textStyle = TextStyle(color = TEXT, fontSize = 15.sp),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        singleLine = true,
        cursorBrush = SolidColor(TEXT),
        decorationBox = { field ->
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(CONTROL, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Magnifier(Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(placeholder, color = MUTED, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            }
        },
    )
}

/** The search glyph, drawn: no icon library (Global Constraints). */
@Composable
private fun Magnifier(modifier: Modifier) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.12f
        val radius = size.minDimension * 0.32f
        val centre = Offset(radius + stroke, radius + stroke)
        drawCircle(MUTED, radius = radius, center = centre, style = Stroke(stroke))
        val rim = radius / sqrt(2f) // the handle leaves the ring at 45°
        drawLine(
            MUTED, Offset(centre.x + rim, centre.y + rim), Offset(size.width - stroke / 2, size.height - stroke / 2),
            strokeWidth = stroke, cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun Header(title: String, modifier: Modifier = Modifier) {
    Text(
        title, modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 2.dp),
        color = MUTED, fontSize = 13.sp, fontWeight = FontWeight.Medium,
    )
}

/** One app: its icon, its name, and how many windows it has open (Open now only); the streaming app's row is lit. */
@Composable
private fun DrawerRow(name: String, icon: ImageBitmap?, highlighted: Boolean, trailing: String?, height: Dp, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) CONTROL else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppIcon(icon, name, Modifier.size(32.dp))
        Text(name, Modifier.weight(1f), color = TEXT, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Whole, on one line, whatever the name's length: the name truncates instead.
        trailing?.let { Text(it, color = MUTED, fontSize = 13.sp, maxLines = 1, softWrap = false) }
    }
}

/** An app's icon, or the first letter of its name on a rounded square while the Mac has sent none. */
@Composable
private fun AppIcon(image: ImageBitmap?, name: String, modifier: Modifier) {
    val shape = RoundedCornerShape(9.dp)
    if (image != null) {
        Image(image, contentDescription = null, modifier = modifier.clip(shape), contentScale = ContentScale.Crop)
    } else {
        // The row reads its name already: the letter is for the eye only.
        Box(modifier.background(ICON_FALLBACK, shape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Text(firstLetter(name), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The first letter of [name], whole when it takes two chars, upper-cased. */
private fun firstLetter(name: String): String {
    val n = name.trim()
    return if (n.isEmpty()) "" else n.substring(0, n.offsetByCodePoints(0, 1)).uppercase()
}
