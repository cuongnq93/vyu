package io.github.cuongnq93.vyu.protocol.policy

/**
 * How large an image from the Mac may be before it is decoded (the security review of 2026-11-08,
 * A2). Kinds 3, 4 and 14 carry a JPEG or a PNG, and a small, highly compressible one of 5200×5200
 * decodes to over 100 MB, which drawing then throws on ("Canvas: trying to draw too large bitmap")
 * on the main thread. So the image's size is read from its header first (BitmapFactory's
 * inJustDecodeBounds), and one with no size or a side over its kind's cap is dropped, never decoded
 * nor scaled down: no Mac sends anything near the caps (a thumbnail fits 208×132 px, an icon is
 * 64 px, a cursor twice its size in points), so one past them is no Vyu's, and decoding even a
 * sampled copy of it would still read every pixel. And what a session keeps is bounded in all: the
 * thumbnails of the windows in its latest window list and at most [MAX_UNLISTED_THUMBNAILS] more
 * ([thumbnails]), and at most [MAX_ICONS] app icons ([KeepNewest]).
 */
object ImageLimits {
    /** The images a Mac sends, each with the most pixels a side it may have. */
    enum class Kind(val maxSide: Int) {
        THUMBNAIL(512),
        ICON(256),
        CURSOR(256),
    }

    /** The thumbnails a session keeps of windows its latest window list does not name; past that, the one that came longest ago goes. */
    const val MAX_UNLISTED_THUMBNAILS = 64

    /** The thumbnails a session keeps of the windows its latest list names; past that, the one that came longest ago goes (the newest is always kept). */
    const val MAX_LISTED_THUMBNAILS = 256

    /** The app icons a session keeps; past that, the one that came longest ago goes. */
    const val MAX_ICONS = 512

    /** Whether an image of [width] × [height] px, as its header gives them (-1: none), may be decoded as a [kind]. */
    fun fits(kind: Kind, width: Int, height: Int): Boolean = width in 1..kind.maxSide && height in 1..kind.maxSide

    /**
     * [thumbnails] (unchanged) with [id]'s [image] as its newest entry: at most [MAX_LISTED_THUMBNAILS] of the windows [listed] in the
     * latest window list keep theirs, and of the rest (a thumbnail ahead of its window's list,
     * or one whose window has gone) at most [MAX_UNLISTED_THUMBNAILS] stay, the oldest going first.
     */
    fun <K, V> thumbnails(thumbnails: Map<K, V>, id: K, image: V, listed: Set<K>): Map<K, V> {
        val out = LinkedHashMap(thumbnails)
        out.remove(id)
        out[id] = image
        var unlisted = out.keys.count { it !in listed }
        var listedCount = out.size - unlisted
        val oldest = out.keys.iterator()
        while ((unlisted > MAX_UNLISTED_THUMBNAILS || listedCount > MAX_LISTED_THUMBNAILS) && oldest.hasNext()) {
            val key = oldest.next()
            if (key in listed) {
                if (listedCount > MAX_LISTED_THUMBNAILS && key != id) {
                    oldest.remove()
                    listedCount--
                }
            } else if (unlisted > MAX_UNLISTED_THUMBNAILS && key != id) {
                oldest.remove()
                unlisted--
            }
        }
        return out
    }
}

/** A map that keeps its newest entries: an entry set again moves to the end, and the oldest go first once there are more than a cap. */
object KeepNewest {
    /** [map] (unchanged) with [key] set to [value] as its newest entry, the oldest dropped while more than [max] remain. */
    fun <K, V> plus(map: Map<K, V>, key: K, value: V, max: Int): Map<K, V> {
        val out = LinkedHashMap(map)
        out.remove(key)
        out[key] = value
        trim(out, max)
        return out
    }

    private fun <K, V> trim(map: LinkedHashMap<K, V>, max: Int) {
        val oldest = map.entries.iterator()
        while (map.size > maxOf(max, 0) && oldest.hasNext()) {
            oldest.next()
            oldest.remove()
        }
    }
}
