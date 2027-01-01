package io.github.drlight09.adentro.duplicates.ui

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay

/** Dos reproductores con un solo reloj: A manda y B va en A + [offset]. */
internal class Sync(context: Context, first: Item, second: Item, offset: Long, private val durations: Pair<Long, Long>) {
    var offset by mutableLongStateOf(offset)
        private set
    val start get() = maxOf(0L, -offset)
    val end get() = maxOf(start, minOf(durations.first, durations.second - offset))
    var time by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
    var ratioA by mutableFloatStateOf(16f / 9f)
        private set
    var ratioB by mutableFloatStateOf(16f / 9f)
        private set
    /** Píxeles de cada video, 0 × 0 hasta que se conocen. */
    var sizeA by mutableStateOf(0 to 0)
        private set
    var sizeB by mutableStateOf(0 to 0)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var scrubbing = false
    private var soundB = false

    // Solo A pide el foco de audio; si lo pidieran los dos, se pausarían entre sí.
    val a = player(context, first, true, { sizeA = it }) { ratioA = it }
    val b = player(context, second, false, { sizeB = it }) { ratioB = it }

    private fun player(context: Context, item: Item, focus: Boolean, pixels: (Pair<Int, Int>) -> Unit, ratio: (Float) -> Unit) =
        ExoPlayer.Builder(context).setUsePlatformDiagnostics(false).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), focus,
            )
            setHandleAudioBecomingNoisy(focus)
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(size: VideoSize) {
                    pixels(size.width to size.height)
                    if (size.height > 0) ratio(size.width * size.pixelWidthHeightRatio / size.height)
                }
                override fun onPlayerError(e: PlaybackException) {
                    error = "No se puede reproducir ${item.name}: ${e.errorCodeName}"
                    playing = false
                }
                override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                    ) playing = false
                }
            })
            setMediaItem(MediaItem.fromUri(item.uri))
            prepare()
        }

    fun seek(to: Long) {
        time = to.coerceIn(start, end)
        a.seekTo(time)
        b.seekTo(maxOf(0L, time + offset))
    }

    fun scrub(to: Long) {
        if (!scrubbing) {
            scrubbing = true
            a.setScrubbingModeEnabled(true)
            b.setScrubbingModeEnabled(true)
        }
        seek(to)
    }

    fun endScrub() {
        scrubbing = false
        a.setScrubbingModeEnabled(false)
        b.setScrubbingModeEnabled(false)
    }

    fun toggle() {
        if (!playing) seek(if (time >= end - 100) start else time)
        playing = !playing
    }

    fun pause() { playing = false }

    /** Deja A quieto y muestra el instante [at] de B: así se fija el desfase. */
    fun showB(at: Long) {
        playing = false
        offset = at.coerceIn(0L, durations.second) - time
        b.seekTo(time + offset)
    }

    /** Fija a la vez el instante de A y el de B. */
    fun seekFree(atA: Long, atB: Long) {
        playing = false
        offset = atB - atA
        seek(atA)
    }

    fun hearSecond(value: Boolean) { soundB = value }

    /** Se llama cada poco: arranca y para los dos a la vez y corrige la deriva de B. */
    fun tick() {
        a.volume = if (muted || soundB) 0f else 1f
        b.volume = if (muted || !soundB) 0f else 1f
        val run = playing && !scrubbing
        a.playWhenReady = run && b.playbackState != Player.STATE_BUFFERING
        b.playWhenReady = run && a.playbackState != Player.STATE_BUFFERING
        if (!run) {
            b.setPlaybackSpeed(1f)
            return
        }
        time = a.currentPosition.coerceIn(start, end)
        if (a.currentPosition >= end) {
            playing = false
            return
        }
        if (!a.isPlaying || !b.isPlaying) return
        // Deriva pequeña: se ajusta la velocidad, que no da tirones; grande: se salta.
        val drift = b.currentPosition - (a.currentPosition + offset)
        if (kotlin.math.abs(drift) > 300) b.seekTo(a.currentPosition + offset)
        else b.setPlaybackSpeed(if (drift > 40) 0.97f else if (drift < -40) 1.03f else 1f)
    }

    fun release() {
        a.release()
        b.release()
    }
}

@Composable
internal fun rememberSync(a: Item, b: Item, offset: Long): Sync {
    val context = LocalContext.current
    var saved by rememberSaveable(a.uri.toString(), b.uri.toString()) { mutableLongStateOf(0L) }
    val sync = remember(a.uri, b.uri) { Sync(context, a, b, offset, a.durationMs to b.durationMs).apply { seek(saved) } }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(sync, owner) {
        // Con la app en segundo plano no corre; en pausa revisa mucho menos.
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                sync.tick()
                saved = sync.time
                delay(if (sync.playing) 50L else 250L)
            }
        }
    }
    DisposableEffect(sync) { onDispose { sync.release() } }
    LifecycleStartEffect(sync) {
        onStopOrDispose { sync.pause() }
    }
    return sync
}
