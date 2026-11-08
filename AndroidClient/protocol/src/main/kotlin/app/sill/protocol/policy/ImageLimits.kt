package app.sill.protocol.policy

/**
 * How large an image from the Mac may be before it is decoded (the security review of 2026-11-08,
 * A2). Kinds 3, 4 and 14 carry a JPEG or a PNG, and a small, highly compressible one of 5200×5200
 * decodes to over 100 MB, which drawing then throws on ("Canvas: trying to draw too large bitmap")
 * on the main thread. So the image's size is read from its header first (BitmapFactory's
 * inJustDecodeBounds), and one with no size or a side over its kind's cap is dropped, never decoded
 * nor scaled down: no Mac sends anything near the caps (a thumbnail fits 208×132 px, an icon is
 * 64 px, a cursor twice its size in points), so one past them is no Sill's, and decoding even a
 * sampled copy of it would still read every pixel. A session keeps at most [MAX_THUMBNAILS]
 * thumbnails ([KeepNewest]).
 */
object ImageLimits {
    /** The images a Mac sends, each with the most pixels a side it may have. */
    enum class Kind(val maxSide: Int) {
        THUMBNAIL(1024),
        ICON(256),
        CURSOR(256),
    }

    /** The thumbnails a session keeps; past that, the one that came longest ago goes. */
    const val MAX_THUMBNAILS = 256

    /** Whether an image of [width] × [height] px, as its header gives them (-1: none), may be decoded as a [kind]. */
    fun fits(kind: Kind, width: Int, height: Int): Boolean = width in 1..kind.maxSide && height in 1..kind.maxSide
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
