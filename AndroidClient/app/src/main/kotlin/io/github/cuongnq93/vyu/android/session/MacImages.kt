package io.github.cuongnq93.vyu.android.session

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import io.github.cuongnq93.vyu.android.TAG
import io.github.cuongnq93.vyu.protocol.policy.ImageLimits
import java.util.concurrent.ConcurrentHashMap

/**
 * An image from the Mac (a thumbnail, an app icon, the cursor), decoded only when the size its header
 * gives is within its kind's cap (ImageLimits): the size first (inJustDecodeBounds), then the pixels.
 * Null for one with no size, a side over the cap, or that does not decode. Any thread: the session's
 * reader thread decodes them.
 */
internal object MacImages {
    /** The kinds an image too large was dropped of: the first of each is logged, the rest are not. */
    private val logged = ConcurrentHashMap.newKeySet<ImageLimits.Kind>()

    fun decode(bytes: ByteArray, kind: ImageLimits.Kind): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val (w, h) = bounds.outWidth to bounds.outHeight
        if (!ImageLimits.fits(kind, w, h)) {
            if (w > 0 && h > 0 && logged.add(kind)) {
                Log.i(TAG, "images: dropped a ${kind.name.lowercase()} of $w×$h px (at most ${kind.maxSide} px a side); any more are dropped without a line")
            }
            return null
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}
