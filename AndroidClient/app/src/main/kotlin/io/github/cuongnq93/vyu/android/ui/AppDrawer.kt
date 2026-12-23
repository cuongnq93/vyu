package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.android.session.StreamUi
import io.github.cuongnq93.vyu.android.ui.theme.rememberReduceMotion
import io.github.cuongnq93.vyu.protocol.model.StreamSource
import io.github.cuongnq93.vyu.protocol.policy.AppDrawerModel
import kotlinx.coroutines.delay

/** A row is at least this tall (design/android/README.md: touch targets). */
private val ROW_MIN_HEIGHT = 56.dp

/**
 * Opens the list's first row as return on the deck does: an open app streams its window (its next one
 * when it already shows), a closed one launches on the Mac. False when the search matches nothing.
 */
internal fun openFirstApp(stream: StreamUi, client: StreamClient, query: String): Boolean {
    AppDrawerModel.openApps(stream.windows, query).firstOrNull()?.let { app ->
        AppDrawerModel.windowToShow(app, stream.active)?.let { client.select(StreamSource.Window(it)) }
        return true
    }
    AppDrawerModel.closedApps(stream.apps, stream.windows, query).firstOrNull()?.let { client.launch(it.bundleID); return true }
    return false
}

/**
 * The Apps drawer (spec §11, iOS's AppDrawer): what runs on the Mac, grouped from its window list in
 * front-to-back order ("Open now"), then every installed app with no window, by name ("All apps"); a
 * search narrows both (AppDrawerModel). An open app streams its first window, or its next one when it
 * already shows; a closed one launches on the Mac, which then streams its first window itself. Either
 * closes the drawer. The query lives in StreamControls ([query], [onQuery]). With [deckTyping] the deck's
 * keys fill the field (StreamScreen makes them a DeckTarget.Field): the field shows a blinking cursor and
 * takes no focus, and the first row is marked as return's. Without a deck (the cover) the field takes
 * the focus and the system keyboard, and the stream screen's KeyboardSink leaves it there. Its height
 * follows its list up to the room it is given, as the Settings panel's does.
 */
@Composable
fun AppDrawer(
    stream: StreamUi, client: StreamClient, query: String, onQuery: (String) -> Unit, deckTyping: Boolean,
    onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    var searchFocused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val open = remember(stream.windows, query) { AppDrawerModel.openApps(stream.windows, query) }
    val closed = remember(stream.apps, stream.windows, query) { AppDrawerModel.closedApps(stream.apps, stream.windows, query) }
    val streaming = AppDrawerModel.activeBundleID(stream.windows, stream.active)
    val firstKey = if (open.isNotEmpty()) open.first().bundleID else closed.firstOrNull()?.bundleID

    // A pick takes the search field's keyboard down first: the drawer goes, its keyboard would stay.
    fun pick(action: () -> Unit) {
        if (searchFocused) focus.clearFocus()
        action()
        onClose()
    }

    Surface(
        modifier
            .imePadding()
            .wrapContentHeight(Alignment.Top)
            // A tap on the drawer's own background stops here: the clear catcher under it would close it.
            .pointerInput(Unit) {},
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(
                query, onQuery,
                placeholder = stringResource(R.string.apps_search, stream.macName),
                deckTyping = deckTyping,
                onFocus = { searchFocused = it },
                onSearch = { focus.clearFocus() },
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                if (open.isNotEmpty()) {
                    item(key = "open") { Header(stringResource(R.string.apps_open_now)) }
                    items(open, key = { "open:${it.bundleID}" }) { app ->
                        DrawerRow(
                            app.name, query, stream.icons[app.bundleID], current = app.bundleID == streaming,
                            returnMark = deckTyping && app.bundleID == firstKey,
                            trailing = pluralStringResource(R.plurals.apps_windows, app.windows.size, app.windows.size),
                        ) {
                            pick { AppDrawerModel.windowToShow(app, stream.active)?.let { client.select(StreamSource.Window(it)) } }
                        }
                    }
                }
                if (closed.isNotEmpty()) {
                    item(key = "all") { Header(stringResource(R.string.apps_all)) }
                    items(closed, key = { "app:${it.bundleID}" }) { app ->
                        DrawerRow(
                            app.name, query, stream.icons[app.bundleID], current = false,
                            returnMark = deckTyping && open.isEmpty() && app.bundleID == firstKey, trailing = null,
                        ) { pick { client.launch(app.bundleID) } }
                    }
                }
            }
        }
    }
}

/** The pill: a search glyph and the query, typed on the system keyboard, or (with [deckTyping]) by the deck behind a blinking cursor. */
@Composable
private fun SearchField(
    query: String, onQuery: (String) -> Unit, placeholder: String, deckTyping: Boolean, onFocus: (Boolean) -> Unit, onSearch: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.apps_search_description)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    val pill = Modifier.fillMaxWidth().heightIn(min = 48.dp).background(colors.surfaceContainerHighest, RoundedCornerShape(percent = 50)).padding(horizontal = 16.dp)
    if (deckTyping) {
        val reduce = rememberReduceMotion()
        var cursorOn by remember { mutableStateOf(true) }
        LaunchedEffect(reduce) {
            cursorOn = true
            while (!reduce) { delay(CURSOR_BLINK_MS); cursorOn = !cursorOn }
        }
        Row(
            pill.semantics { contentDescription = description; text = AnnotatedString(query) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Glyph(R.drawable.ms_search, colors.onSurfaceVariant, 20.dp)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(placeholder, style = textStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(query, style = textStyle, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f, fill = false))
                    Box(Modifier.size(2.dp, 22.dp).background(if (cursorOn) colors.primary else Color.Transparent))
                }
            }
        }
        return
    }
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) }.semantics { contentDescription = description },
        textStyle = textStyle,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        singleLine = true,
        cursorBrush = SolidColor(colors.primary),
        decorationBox = { field ->
            Row(pill, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glyph(R.drawable.ms_search, colors.onSurfaceVariant, 20.dp)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(placeholder, style = textStyle, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            }
        },
    )
}

private const val CURSOR_BLINK_MS = 530L

@Composable
private fun Header(title: String, modifier: Modifier = Modifier) {
    Text(
        title, modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall,
    )
}

/**
 * One app: its icon, its name with the part the search matched on `primary-container`, and how many
 * windows it has open (Open now only). The streaming app's row is lit; with [returnMark] the first row
 * is marked as the target of the deck's return.
 */
@Composable
private fun DrawerRow(name: String, query: String, icon: ImageBitmap?, current: Boolean, returnMark: Boolean, trailing: String?, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        returnMark -> colors.primaryContainer
        current -> colors.surfaceContainerHighest
        else -> Color.Transparent
    }
    val returnHint = stringResource(R.string.apps_return_hint)
    val ink = if (returnMark) colors.onPrimaryContainer else colors.onSurface
    val muted = if (returnMark) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = ROW_MIN_HEIGHT).clip(MaterialTheme.shapes.medium)
            .semantics(mergeDescendants = true) { if (returnMark) stateDescription = returnHint }
            .background(background).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(icon, name, Modifier.size(32.dp))
        Text(
            highlighted(name, query, if (returnMark) colors.primary else colors.primaryContainer, if (returnMark) colors.onPrimary else colors.onPrimaryContainer), Modifier.weight(1f),
            color = ink, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Whole, on one line, whatever the name's length: the name truncates instead.
        trailing?.let { Text(it, color = muted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
        // Said once, as the row's state: the word itself is for the eye.
        if (returnMark) Text(stringResource(R.string.apps_return), Modifier.clearAndSetSemantics {}, color = muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
    }
}

/** [name] with the first match of [query] on [background], as the preview's `.sl-hl`. */
private fun highlighted(name: String, query: String, background: Color, ink: Color): AnnotatedString {
    val range = AppDrawerModel.matchRange(name, query) ?: return AnnotatedString(name)
    return buildAnnotatedString {
        append(name.substring(0, range.first))
        withStyle(SpanStyle(background = background, color = ink)) { append(name.substring(range.first, range.last + 1)) }
        append(name.substring(range.last + 1))
    }
}

/** An app's icon, or the first letter of its name on a rounded square while the Mac has sent none. */
@Composable
private fun AppIcon(image: ImageBitmap?, name: String, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    if (image != null) {
        Image(image, contentDescription = null, modifier = modifier.clip(shape), contentScale = ContentScale.Crop)
    } else {
        // The row reads its name already: the letter is for the eye only.
        Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer, shape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Text(firstLetter(name), color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The first letter of [name], whole when it takes two chars, upper-cased. */
private fun firstLetter(name: String): String {
    val n = name.trim()
    return if (n.isEmpty()) "" else n.substring(0, n.offsetByCodePoints(0, 1)).uppercase()
}
