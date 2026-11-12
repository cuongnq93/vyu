package app.sill.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.sill.android.R
import app.sill.android.session.LinkOfferUi
import app.sill.android.session.StreamClient

/**
 * A sill://pair link from another app (spec Q8): the only thing it ever opens. It names the Mac and the
 * address and never the link's secret; Pair is the only way to a dial, and the session it would end is said (judged as drawn, from [ending]).
 */
@Composable
fun LinkConfirm(offer: LinkOfferUi, client: StreamClient, ending: String?) {
    AlertDialog(
        onDismissRequest = client::dismissLink,
        title = { Text(stringResource(R.string.link_confirm_title, offer.name)) },
        text = {
            Column {
                Text(stringResource(R.string.link_confirm_text, offer.name))
                offer.address?.let { Text(stringResource(R.string.link_confirm_at, it)) }
                ending?.let { Text(stringResource(R.string.link_confirm_ends, it)) }
            }
        },
        confirmButton = { TextButton(onClick = client::confirmLink) { Text(stringResource(R.string.pair)) } },
        dismissButton = { TextButton(onClick = client::dismissLink) { Text(stringResource(R.string.cancel)) } },
    )
}
