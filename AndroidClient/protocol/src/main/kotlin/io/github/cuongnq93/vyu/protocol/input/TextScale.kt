package io.github.cuongnq93.vyu.protocol.input

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Aa's detents (iOSClient's TextScaleControl, spec §11): the Mac sizes a streamed window to the
 * picture divided by the scale, so 1.5× is a smaller Mac window and bigger text on this device. A
 * null scale means the Mac window has never been asked to fit; it reads as 1×.
 */
object TextScale {
    val DETENTS = listOf(0.5, 0.75, 1.0, 1.25, 1.5)

    /** The detent nearest [scale], an end for anything past it; null is 1×. */
    fun index(scale: Double?): Int {
        val s = scale ?: return DETENTS.indexOf(1.0)
        return DETENTS.indices.minBy { abs(DETENTS[it] - s) }
    }

    /** "0.5×", "0.75×", "1×", "1.25×", "1.5×": trailing zeros dropped, a dot in every locale; null is "1×". */
    fun label(scale: Double?): String =
        String.format(Locale.ROOT, "%.2f", scale ?: 1.0).trimEnd('0').trimEnd('.') + "×"

    /** The detent a drag of [offsetPx] reaches from [startIndex], [stepPx] to a detent, held at the ends. */
    fun detent(startIndex: Int, offsetPx: Float, stepPx: Float): Int {
        if (stepPx <= 0f) return startIndex
        return (startIndex + offsetPx / stepPx).roundToInt().coerceIn(0, DETENTS.size - 1)
    }
}
