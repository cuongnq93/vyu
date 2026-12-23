package io.github.cuongnq93.vyu.android.ui

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.cuongnq93.vyu.android.video.HevcDecoder

/**
 * The SurfaceView the decoder draws on, one for the whole session (StreamScreen's, under every
 * arrangement); its Surface goes to [decoder] as it comes and goes. A turn or a fold only moves and
 * resizes the view: surfaceChanged hands over the same Surface, which HevcDecoder.setSurface keeps
 * without touching the codec, so its last frame stays on screen. The Surface goes only with the stream
 * screen (the session ended, the app in the background), and then the codec goes with it
 * (HevcDecoder.surfaceGone).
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
