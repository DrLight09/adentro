package io.github.drlight09.adentro.edit

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.editor.Borders
import io.github.drlight09.adentro.editor.contentBox
import io.github.drlight09.adentro.editor.Timeline
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/** Miniaturas en un solo hilo: MediaMetadataRetriever no admite usos a la vez. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class Frames {
    private val thread = Dispatchers.IO.limitedParallelism(1)
    private val readers = HashMap<Uri, MediaMetadataRetriever>()
    val cache = LruCache<Pair<Uri, Long>, Bitmap>(240)
    private var closed = false

    suspend fun load(context: android.content.Context, uri: Uri, ms: Long): Bitmap? = withContext(thread) {
        if (closed) return@withContext null
        cache.get(uri to ms) ?: runCatching {
            val reader = readers.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(context, uri) } }
            reader.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
        }.getOrNull()?.also { cache.put(uri to ms, it) }
    }

    /** Cuadro exacto y grande, para ver dónde queda un borde. Sin caché. */
    suspend fun exact(context: android.content.Context, uri: Uri, ms: Long): Bitmap? = withContext(thread) {
        if (closed) return@withContext null
        runCatching {
            val reader = readers.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(context, uri) } }
            reader.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 720, 720)
        }.getOrNull()
    }

    /** Busca franjas lisas en varios momentos del tramo, para no tomar por borde una escena oscura. */
    suspend fun borders(
        context: android.content.Context, uri: Uri, startMs: Long, endMs: Long, rotation: Int, mirror: Boolean,
    ): Borders? = withContext(thread) {
        if (closed) return@withContext null
        runCatching {
            val reader = readers.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(context, uri) } }
            var width = 0
            var height = 0
            val shots = (0 until 7).mapNotNull { n ->
                val us = (startMs + (endMs - startMs) * (n + 0.5) / 7).toLong() * 1000
                reader.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280)
                    ?.oriented(rotation, mirror)
                    ?.let { frame ->
                        width = frame.width
                        height = frame.height
                        IntArray(width * height).also { frame.getPixels(it, 0, width, 0, 0, width, height) }
                    }
            }
            if (shots.isEmpty()) null
            else Borders(contentBox(shots, width, height), contentBox(shots, width, height, text = true))
        }.getOrNull()
    }

    fun close() {
        thread.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {
            closed = true
            readers.values.forEach { it.release() }
            readers.clear()
        })
    }
}

/** Tira de fotogramas: cursor fijo en el centro, cada tramo es un bloque. Pellizcar cambia la escala. */
@Composable
internal fun Filmstrip(
    frames: Frames,
    onTrimStart: (atStart: Boolean) -> Unit,
    onTrim: (sourceMs: Long) -> Unit,
    onTrimEnd: () -> Unit,
    playing: Boolean,
    onMuteAll: () -> Unit,
    sources: List<SourceInfo>,
    timeline: Timeline,
    position: Long,
    selected: Int,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var fling by remember { mutableStateOf<Job?>(null) }
    val isPlaying by rememberUpdatedState(playing)
    var perSecond by remember { mutableFloatStateOf(60f) }
    val now by rememberUpdatedState(position)
    val project by rememberUpdatedState(timeline)
    val start by rememberUpdatedState(onScrubStart)
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onScrubEnd)
    val select by rememberUpdatedState(onSelect)
    val chosen by rememberUpdatedState(selected)
    val trimStart by rememberUpdatedState(onTrimStart)
    val trim by rememberUpdatedState(onTrim)
    val trimEnd by rememberUpdatedState(onTrimEnd)

    BoxWithConstraints(
        Modifier.fillMaxWidth().height(86.dp).clipToBounds().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var time = now.toDouble()
                val tracker = VelocityTracker()
                tracker.addPointerInputChange(down)
                // Tocar detiene el impulso anterior.
                val wasFlinging = fling?.isActive == true
                if (wasFlinging) { fling?.cancel(); end() }
                var travelled = 0f
                var moving = false
                var pinched = false
                // ¿Se tocó un borde del tramo elegido?
                val perMsAtDown = perSecond.dp.toPx() / 1000f
                val index = project.clips.indexOfFirst { it.id == chosen }
                val clip = project.clips.getOrNull(index)
                var atStart: Boolean? = null
                if (clip != null) {
                    val left = size.width / 2f + (project.startOf(index) - now) * perMsAtDown
                    val right = left + clip.outputMs * perMsAtDown
                    val reach = 32.dp.toPx()
                    val inside = 4.dp.toPx()
                    if (down.position.x in (left - reach)..(left + inside)) atStart = true
                    else if (down.position.x in (right - inside)..(right + reach)) atStart = false
                }
                var dragged = 0f
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        event.changes.firstOrNull { it.id == down.id }?.let { tracker.addPointerInputChange(it) }
                        val pan = event.calculatePan().x
                        val zoom = event.calculateZoom()
                        travelled += abs(pan)
                        dragged += pan
                        if (zoom != 1f && !(moving && atStart != null)) {
                            atStart = null
                            pinched = true
                            perSecond = (perSecond * zoom).coerceIn(8f, 600f)
                        }
                        if (!moving && travelled > viewConfiguration.touchSlop) {
                            moving = true
                            val edge = atStart
                            if (edge != null) trimStart(edge) else start()
                        }
                        val edge = atStart
                        if (moving && edge != null && clip != null) {
                            val from = if (edge) clip.startMs else clip.endMs
                            trim(from + (dragged / perMsAtDown * clip.speed).toLong())
                        } else if (moving) {
                            time = (time - pan / (perSecond.dp.toPx() / 1000f)).coerceIn(0.0, project.durationMs.toDouble())
                            scrub(time.toLong())
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    if (!moving && !pinched && !wasFlinging) {
                        val at = now + (down.position.x - size.width / 2f) / (perSecond.dp.toPx() / 1000f)
                        if (at >= 0 && at <= project.durationMs) {
                            project.locate(at.toLong())?.let { select(project.clips[it.first].id) }
                        }
                    }
                } finally {
                    if (moving && atStart != null) trimEnd()
                    else if (moving) {
                        val speed = tracker.calculateVelocity().x
                        if (pinched || abs(speed) < 200f) end()
                        else {
                            val from = time.toFloat()
                            val velocity = -speed / (perSecond.dp.toPx() / 1000f)
                            fling = scope.launch {
                                AnimationState(from, velocity).animateDecay(exponentialDecay(frictionMultiplier = 1.2f)) {
                                    val max = project.durationMs.toFloat()
                                    if (isPlaying) cancelAnimation()
                                    else scrub(value.coerceIn(0f, max).toLong())
                                    if (value < 0f || value > max) cancelAnimation()
                                }
                                end()
                            }
                        }
                    }
                }
            }
        },
    ) {
        val width = constraints.maxWidth.toFloat()
        val perMs = with(density) { perSecond.dp.toPx() } / 1000f
        val slot = with(density) { 64.dp.toPx() }
        var clipStart = 0L
        timeline.clips.forEach { clip ->
            val left = width / 2 + (clipStart - position) * perMs
            val length = clip.outputMs * perMs
            clipStart += clip.outputMs
            // Solo se crean las casillas visibles.
            val first = floor(maxOf(0f, -left) / slot).toInt()
            val last = ceil(minOf(length, width - left) / slot).toInt()
            for (i in first until last) key(clip.id, i) {
                val px = minOf(slot, length - i * slot) - if ((i + 1) * slot >= length) 4f else 0f
                if (px > 0) {
                    val uri = sources[clip.source].uri
                    val at = clip.startMs + (i * slot / perMs * clip.speed).toLong()
                    val bucket = at / 500 * 500
                    val image by produceState(frames.cache.get(uri to bucket), uri, bucket) {
                        value = frames.load(context, uri, bucket)
                    }
                    Box(
                        Modifier
                            .offset { IntOffset((left + i * slot).roundToInt(), 0) }
                            .width(with(density) { px.toDp() })
                            .height(64.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        image?.let {
                            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
        fun at(x: Float) = Modifier.offset { IntOffset(x.roundToInt(), 0) }
        val index = timeline.clips.indexOfFirst { it.id == selected }
        if (index >= 0) {
            val clip = timeline.clips[index]
            val left = width / 2 + (timeline.startOf(index) - position) * perMs
            val length = clip.outputMs * perMs
            val tab = with(density) { 22.dp.toPx() }
            Box(at(left).width(with(density) { length.toDp() }).height(64.dp).border(3.dp, Color.White)) {
                Text(
                    "%.1f s".format(clip.outputMs / 1000.0), color = Color.White, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.TopEnd).background(Color(0x99000000)).padding(3.dp),
                )
            }
            // Pestañas por fuera del bloque, encima de los vecinos.
            listOf(left - tab to "❮", left + length to "❯").forEach { (x, mark) ->
                Box(at(x).width(22.dp).height(64.dp).background(Color.White, RoundedCornerShape(8.dp)), Alignment.Center) {
                    Text(mark, color = Color.Black)
                }
            }
        }
        val start = width / 2 - position * perMs
        TextButton(onClick = onMuteAll, modifier = at(start - with(density) { 110.dp.toPx() }).height(64.dp)) {
            Text(if (timeline.muted) "Activar\nsonido" else "Silenciar", color = Color.White, fontSize = 12.sp)
        }
        // Regla: una marca cada tantos segundos según la escala.
        val every = listOf(1, 2, 5, 10, 30, 60, 300).firstOrNull { it * perSecond >= 70 } ?: 600
        val firstMark = maxOf(0, ((position / 1000 - width / 2 / perMs / 1000) / every).toInt())
        for (n in firstMark..firstMark + (width / (every * 1000 * perMs)).toInt() + 1) {
            val ms = n * every * 1000L
            if (ms <= timeline.durationMs) Text(
                "%02d:%02d".format(ms / 60_000, ms / 1000 % 60), color = Color.Gray, fontSize = 11.sp,
                modifier = Modifier.offset { IntOffset((start + ms * perMs - 16.dp.toPx()).roundToInt(), 68.dp.roundToPx()) },
            )
        }
        Box(Modifier.align(Alignment.TopCenter).width(3.dp).height(68.dp).background(Color.White))
    }
}
