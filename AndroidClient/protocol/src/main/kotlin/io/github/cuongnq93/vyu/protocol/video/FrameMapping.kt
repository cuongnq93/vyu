package io.github.cuongnq93.vyu.protocol.video

/** Where the picture sits in its view (fitted whole and centred: the letterbox), and a point in the view as a fraction of the frame (spec §9). */
object FrameMapping {
    data class Rect(val left: Float, val top: Float, val width: Float, val height: Float)

    data class Fraction(val x: Double, val y: Double)

    /** The picture's rectangle in a view of [viewWidth] × [viewHeight]; null until both sizes are known. */
    fun fit(viewWidth: Float, viewHeight: Float, videoWidth: Int, videoHeight: Int): Rect? {
        if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) return null
        val scale = minOf(viewWidth / videoWidth, viewHeight / videoHeight)
        val w = videoWidth * scale
        val h = videoHeight * scale
        return Rect((viewWidth - w) / 2, (viewHeight - h) / 2, w, h)
    }

    /**
     * ([x], [y]) in the view as a fraction of the frame. Outside the picture: clamped to its edge with
     * [clamp] (a drag that goes past it), else null (a tap on the black bars clicks nothing).
     */
    fun toFrame(x: Float, y: Float, rect: Rect, clamp: Boolean): Fraction? {
        val fx = (x - rect.left) / rect.width
        val fy = (y - rect.top) / rect.height
        if (fx < 0f || fx > 1f || fy < 0f || fy > 1f) {
            if (!clamp) return null
            return Fraction(fx.coerceIn(0f, 1f).toDouble(), fy.coerceIn(0f, 1f).toDouble())
        }
        return Fraction(fx.toDouble(), fy.toDouble())
    }
}
