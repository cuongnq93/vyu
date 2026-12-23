package io.github.cuongnq93.vyu.android.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.cuongnq93.vyu.android.R
import io.github.cuongnq93.vyu.android.session.RowUi
import io.github.cuongnq93.vyu.protocol.policy.RowStatus

/**
 * One Mac on the connect screen (design/android/components/MacRow.md; preview.css .sl-item): its glyph
 * in a round `secondary-container` (a laptop for a Mac that said it is one, else a desktop Mac: spec Q9),
 * its name with its second line under it, and a chip that always says in words what a tap does.
 * [connecting]: the row is `primary-container`. The row is at least 72 dp tall and one touch target.
 */
@Composable
fun MacRow(row: RowUi, connecting: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .background(if (connecting) colors.primaryContainer else Color.Transparent)
            .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(row.name, row.subtitle, row.word).joinToString(", ") }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(if (row.laptop) R.drawable.ms_laptop_mac else R.drawable.ms_desktop_mac, colors.onSecondaryContainer, 24.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(
                row.name, style = MaterialTheme.typography.titleMedium,
                color = if (connecting) colors.onPrimaryContainer else colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            row.subtitle?.let {
                Text(
                    it, style = MaterialTheme.typography.bodyMedium,
                    color = if (connecting) colors.onPrimaryContainer else colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        StatusChip(row.status, row.word)
    }
}

/** The five looks of the chip (MacRow.md's table): fill or outline, ink, glyph. */
@Composable
private fun StatusChip(status: RowStatus, word: String) {
    val colors = MaterialTheme.colorScheme
    @DrawableRes val glyph = when (status) {
        RowStatus.PAIRED -> R.drawable.ms_link
        RowStatus.NOT_PAIRED -> R.drawable.ms_link_off
        RowStatus.OPEN -> R.drawable.ms_public
        RowStatus.NEEDS_UPDATE -> R.drawable.ms_system_update
        RowStatus.REMOTE -> R.drawable.ms_vpn_lock
    }
    val fill = when (status) {
        RowStatus.PAIRED, RowStatus.OPEN -> colors.secondaryContainer
        RowStatus.NEEDS_UPDATE -> colors.tertiaryContainer
        RowStatus.NOT_PAIRED, RowStatus.REMOTE -> Color.Transparent
    }
    val ink = when (status) {
        RowStatus.PAIRED, RowStatus.OPEN -> colors.onSecondaryContainer
        RowStatus.NEEDS_UPDATE -> colors.onTertiaryContainer
        RowStatus.NOT_PAIRED, RowStatus.REMOTE -> colors.onSurfaceVariant
    }
    val shape = MaterialTheme.shapes.small
    val outlined = fill == Color.Transparent
    Row(
        Modifier.widthIn(max = 168.dp).heightIn(min = 28.dp)
            .background(fill, shape).then(if (outlined) Modifier.border(1.dp, colors.outline, shape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Glyph(glyph, ink, 16.dp)
        Text(word, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}
