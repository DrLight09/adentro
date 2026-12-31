@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package io.github.drlight09.adentro.edit

import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters

/**
 * Mientras se arrastra, un ExoPlayer en modo de arrastre muestra el archivo directamente, sin pasar por la
 * composición. Solo decodifica durante el arrastre (y hasta que [active] se apague).
 */
@Composable
internal fun ScrubLayer(uri: Uri, sourceMs: Long, active: Boolean, playing: Boolean, direct: Boolean, onRate: (Int) -> Unit) {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(false) }
    val player = remember {
        ExoPlayer.Builder(context).setUsePlatformDiagnostics(false).build().apply {
            volume = 0f
            setSeekParameters(SeekParameters.EXACT)
            setScrubbingModeEnabled(true)
        }
    }
    DisposableEffect(player) {
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { visible = true }
        })
        onDispose { player.release() }
    }
    val frames = remember { java.util.concurrent.atomic.AtomicInteger() }
    LaunchedEffect(uri, playing) {
        visible = false
        if (playing) player.stop() else {
            player.setMediaItem(MediaItem.fromUri(uri), sourceMs)
            player.prepare()
        }
    }
    LaunchedEffect(sourceMs, active) { if (active) player.seekTo(sourceMs) }
    // Medida para diagnosticar: cuadros realmente mostrados por segundo al arrastrar.
    DisposableEffect(player) {
        val listener = androidx.media3.exoplayer.video.VideoFrameMetadataListener { _, _, _, _ -> frames.incrementAndGet() }
        player.setVideoFrameMetadataListener(listener)
        onDispose { player.clearVideoFrameMetadataListener(listener) }
    }
    LaunchedEffect(active) {
        while (active) {
            frames.set(0)
            kotlinx.coroutines.delay(1000)
            onRate(frames.get())
        }
    }
    key(direct) {
        if (direct) AndroidView(
            factory = { android.view.SurfaceView(it).apply { setZOrderMediaOverlay(true) }.also(player::setVideoSurfaceView) },
            update = { it.visibility = if (active) android.view.View.VISIBLE else android.view.View.INVISIBLE },
            modifier = Modifier.fillMaxSize(),
        ) else AndroidView(
            // Nunca alfa 0: la superficie debe existir antes de empezar a arrastrar.
            factory = { TextureView(it).also(player::setVideoTextureView) },
            modifier = Modifier.fillMaxSize().alpha(if (active && visible) 1f else 0.005f),
        )
    }
}
