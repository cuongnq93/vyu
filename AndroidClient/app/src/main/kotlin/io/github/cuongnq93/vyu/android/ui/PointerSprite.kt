package io.github.cuongnq93.vyu.android.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import io.github.cuongnq93.vyu.android.ui.theme.LocalDeckColors
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cuongnq93.vyu.android.session.StreamClient
import io.github.cuongnq93.vyu.protocol.video.FrameMapping
import kotlin.math.roundToInt

/**
 * iOS's arrow (HEVCDisplayView.arrowPath), x and y pairs in dp, about 12 × 19: the tip at 0,0 is
 * the hotspot, so the path's origin goes on the point being pointed at.
 */
private val ARROW = floatArrayOf(0f, 0f, 0f, 16.8f, 4.0f, 12.8f, 6.8f, 19.2f, 9.6f, 18.0f, 6.9f, 12.0f, 12.0f, 12.0f)

private fun arrowPath(pxPerDp: Float) = Path().apply {
    moveTo(ARROW[0] * pxPerDp, ARROW[1] * pxPerDp)
    for (i in 2 until ARROW.size step 2) lineTo(ARROW[i] * pxPerDp, ARROW[i + 1] * pxPerDp)
    close()
}

/**
 * The pointer sprite (spec §10): the Mac's cursor (kind 14) with its hotspot on
 * [StreamClient.pointer], or the built-in arrow before the Mac sent one, over [picture], the fitted
 * picture in this composable's pixels, and never outside this composable (the picture's pane). The pointer is read while drawing, so a move redraws the
 * sprite and recomposes nothing (iOS keeps it off SwiftUI for the same reason). It has no pointer
 * input: every touch goes to the picture's touch layer under it.
 */
@Composable
fun PointerSprite(client: StreamClient, picture: FrameMapping.Rect?, modifier: Modifier = Modifier) {
    val pointer = client.pointer.collectAsStateWithLifecycle()
    val shape = client.cursorShape.collectAsStateWithLifecycle()
    val fill = LocalDeckColors.current.pointerFill
    val edge = LocalDeckColors.current.pointerStroke
    Spacer(
        // Clipped to the pane it covers: a cursor at the frame's edge never draws over the bar or row 1.
        modifier.clipToBounds().drawWithCache {
            val arrow = arrowPath(density)
            val outline = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round)
            onDrawBehind {
                val p = pointer.value ?: return@onDrawBehind
                val r = picture ?: return@onDrawBehind
                val x = r.left + p.x.coerceIn(0.0, 1.0).toFloat() * r.width
                val y = r.top + p.y.coerceIn(0.0, 1.0).toFloat() * r.height
                val s = shape.value
                if (s != null) {
                    drawImage(
                        s.image,
                        dstOffset = IntOffset((x - s.hotspotX.dp.toPx()).roundToInt(), (y - s.hotspotY.dp.toPx()).roundToInt()),
                        dstSize = IntSize(s.width.dp.toPx().roundToInt(), s.height.dp.toPx().roundToInt()),
                    )
                } else {
                    translate(x, y) {
                        drawPath(arrow, fill)
                        drawPath(arrow, edge, style = outline)
                    }
                }
            }
        },
    )
}
