package io.github.drlight09.adentro.viewer

import android.annotation.SuppressLint
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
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
    var playing by remember(player) { mutableStateOf(false) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var speed by remember(player) { mutableFloatStateOf(1f) }
    var silent by remember(player) { mutableStateOf(quiet) }
    var tracks by remember(player) { mutableStateOf(Tracks.EMPTY) }
    var dragging by remember(player) { mutableStateOf<Float?>(null) }
    var visible by remember(player) { mutableStateOf(true) }
    var touches by remember(player) { mutableIntStateOf(0) }

    LaunchedEffect(player) {
        player.volume = if (quiet) 0f else 1f
        while (true) {
            playing = player.isPlaying
            duration = player.duration.coerceAtLeast(0)
            tracks = player.currentTracks
            delay(200)
        }
    }
    // Los controles se esconden solos mientras se reproduce.
    LaunchedEffect(playing, touches, dragging != null) {
        visible = true
        controls(true)
        if (playing && dragging == null) {
            delay(3000)
            visible = false
            controls(false)
        }
    }
    fun toggle() {
        touches++
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }
    val tap by rememberUpdatedState<() -> Unit>({ toggle() })
    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }

    Box(modifier) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    keepScreenOn = true
                    zoomGestures(this, onTap = { tap.invoke() }) { big -> zoomed(big) }
                }
            },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (visible) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 12.dp)) {
            val at = dragging?.toLong() ?: position
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(clock(at), color = Color.White)
                Slider(
                    value = at.toFloat().coerceIn(0f, maxOf(1f, duration.toFloat())),
                    valueRange = 0f..maxOf(1f, duration.toFloat()),
                    onValueChange = {
                        if (dragging == null) player.setScrubbingModeEnabled(true)
                        dragging = it
                        position = it.toLong()
                        player.seekTo(it.toLong())
                    },
                    onValueChangeFinished = {
                        player.setScrubbingModeEnabled(false)
                        dragging = null
                    },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(clock(duration), color = Color.White)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Control(if (playing) "Pausa" else "Ver") { toggle() }
                Control(if (silent) "Sin sonido" else "Con sonido") {
                    quiet = !quiet
                    silent = quiet
                    player.volume = if (quiet) 0f else 1f
                    touches++
                }
                Control("${speed}×") {
                    speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                    player.setPlaybackSpeed(speed)
                    touches++
                }
                if (audio.size > 1) Control("Audio ${audio.indexOfFirst { it.isSelected } + 1}/${audio.size}") {
                    val next = audio[(audio.indexOfFirst { it.isSelected } + 1) % audio.size]
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(next.mediaTrackGroup, 0)).build()
                    touches++
                }
                if (text.isNotEmpty()) {
                    val on = text.indexOfFirst { it.isSelected }
                    Control(if (on < 0) "Subtítulos" else "Subtítulos ${on + 1}") {
                        val next = text.getOrNull(on + 1)
                        val builder = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, next == null)
                        if (next != null) builder.setOverrideForType(TrackSelectionOverride(next.mediaTrackGroup, 0))
                        player.trackSelectionParameters = builder.build()
                        touches++
                    }
                }
            }
        }
    }
}

/** El silencio se mantiene al pasar de un video a otro. */
private var quiet = false
private val speeds = listOf(1f, 1.5f, 2f, 0.5f)

private fun clock(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

@Composable
private fun Control(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, color = Color.White) }
}

/**
 * Pellizco para acercar y arrastrar; doble toque a los lados salta 10 s y en el centro acerca.
 * Solo se escala la imagen: los controles se quedan en su sitio.
 */
@SuppressLint("ClickableViewAccessibility")
private fun zoomGestures(view: PlayerView, onTap: () -> Unit, onZoom: (Boolean) -> Unit) {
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
            onTap()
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
