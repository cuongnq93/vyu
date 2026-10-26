package app.sill.android.ui

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import app.sill.android.video.HevcDecoder

/**
 * The SurfaceView the decoder draws on; its Surface goes to [decoder] as it comes and goes. Another
 * arrangement's view can hand over its own Surface before this one's goes (a turn, a fold), so a
 * Surface that goes is let go only while it is still the decoder's (HevcDecoder.surfaceGone).
 */
@Composable
fun VideoSurface(decoder: HevcDecoder, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context ->
            SurfaceView(context).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) = decoder.setSurface(holder.surface)
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = decoder.setSurface(holder.surface)
                    override fun surfaceDestroyed(holder: SurfaceHolder) = decoder.surfaceGone(holder.surface)
                })
            }
        },
        modifier = modifier,
    )
}
