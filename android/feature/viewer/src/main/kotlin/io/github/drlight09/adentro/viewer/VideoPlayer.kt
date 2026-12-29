package io.github.drlight09.adentro.viewer

import android.annotation.SuppressLint
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/** Reproductor con controles: posición, velocidad, pistas de audio y subtítulos. */
@Composable
fun VideoPlayer(uri: Uri, modifier: Modifier, onControls: (Boolean) -> Unit, onZoom: (Boolean) -> Unit) {
    val zoomed by rememberUpdatedState(onZoom)
    val controls by rememberUpdatedState(onControls)
    val context = LocalContext.current
    var position by rememberSaveable(uri.toString()) { mutableLongStateOf(0L) }
    val player = remember(uri) {
        ExoPlayer.Builder(context)
            .setUsePlatformDiagnostics(false)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(uri))
                seekTo(position)
                prepare()
                playWhenReady = true
            }
    }
    // Se guarda mientras avanza: al girar el teléfono el estado se salva antes de soltar el reproductor.
    LaunchedEffect(player) {
        while (true) {
            delay(250)
            position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(context, "No se puede reproducir: ${error.errorCodeName}", Toast.LENGTH_LONG).show()
            }
        }
        player.addListener(listener)
        onDispose {
            position = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleStartEffect(player) {
        onStopOrDispose { player.pause() }
    }
    AndroidView(
        factory = {
            PlayerView(it).apply {
                setShowSubtitleButton(true)
                setShowNextButton(false)
                setShowPreviousButton(false)
                keepScreenOn = true
                zoomGestures(this) { zoomed(it) }
                setControllerVisibilityListener(
                    PlayerView.ControllerVisibilityListener { controls(it == View.VISIBLE) },
                )
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

/**
 * Pellizco para acercar y arrastrar; doble toque a los lados salta 10 s y en el centro acerca.
 * Solo se escala la imagen: los controles se quedan en su sitio.
 */
@SuppressLint("ClickableViewAccessibility")
private fun zoomGestures(view: PlayerView, onZoom: (Boolean) -> Unit) {
    var scale = 1f
    var x = 0f
    var y = 0f
    fun apply(next: Float, focusX: Float, focusY: Float, dx: Float = 0f, dy: Float = 0f) {
        val surface = view.videoSurfaceView ?: return
        val target = next.coerceIn(1f, 6f)
        val k = target / scale
        val fx = focusX - view.width / 2f
        val fy = focusY - view.height / 2f
        val maxX = maxOf(0f, (surface.width * target - view.width) / 2)
        val maxY = maxOf(0f, (surface.height * target - view.height) / 2)
        x = (fx - (fx - x) * k + dx).coerceIn(-maxX, maxX)
        y = (fy - (fy - y) * k + dy).coerceIn(-maxY, maxY)
        scale = target
        surface.scaleX = scale
        surface.scaleY = scale
        surface.translationX = x
        surface.translationY = y
        onZoom(scale > 1f)
    }
    val pinch = ScaleGestureDetector(view.context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            apply(scale * detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    }).apply { isQuickScaleEnabled = false }
    val taps = GestureDetector(view.context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (view.isControllerFullyVisible) view.hideController() else view.showController()
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val player = view.player ?: return true
            when {
                e.x < view.width / 3f -> player.seekBack()
                e.x > view.width * 2 / 3f -> player.seekForward()
                else -> apply(if (scale > 1f) 1f else 2.5f, e.x, e.y)
            }
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (scale > 1f && e2.pointerCount == 1) apply(scale, view.width / 2f, view.height / 2f, -distanceX, -distanceY)
            return true
        }
    })
    view.setOnTouchListener { _, event ->
        // Con la imagen acercada o con dos dedos, el gesto no pasa al video siguiente.
        if (scale > 1f || event.pointerCount > 1) view.parent?.requestDisallowInterceptTouchEvent(true)
        pinch.onTouchEvent(event)
        taps.onTouchEvent(event)
        true
    }
    view.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
            apply(1f, view.width / 2f, view.height / 2f)
        }
    }
}
