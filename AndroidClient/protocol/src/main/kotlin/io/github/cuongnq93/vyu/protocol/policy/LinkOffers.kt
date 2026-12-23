package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.Outcome
import io.github.cuongnq93.vyu.protocol.pairing.PairLink

/**
 * A vyu://pair link another app hands over (spec Q8): read, never acted on. Any app or web page can
 * send one, so the app only ever offers it behind a confirmation, and never dials because one came.
 */
object LinkOffers {
    /** A link longer than this is no Vyu link (one is about 200 characters with five addresses). */
    const val MAX_LENGTH = 2_048
    const val ACTION_VIEW = "android.intent.action.VIEW"

    /** The link of a VIEW intent; nothing for any other action. */
    fun fromIntent(action: String?, data: String?): String? = if (action == ACTION_VIEW) data else null

    fun read(text: String?): PairLink? {
        if (text == null || text.length > MAX_LENGTH) return null
        return (PairLink.parse(text) as? Outcome.Ok)?.value
    }

    /** The first address the link names, for the confirmation: never the secret. */
    fun address(link: PairLink): String? = link.addresses.firstOrNull()?.text

    /** Whether [b] is the very link [a] already is (same Mac, secret, name, port and addresses). */
    fun same(a: PairLink, b: PairLink?): Boolean = b != null && a.url == b.url
}
