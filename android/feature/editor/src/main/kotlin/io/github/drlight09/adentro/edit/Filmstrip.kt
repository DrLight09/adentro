package io.github.drlight09.adentro.edit

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import io.github.drlight09.adentro.editor.Timeline
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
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
        Modifier.fillMaxWidth().height(56.dp).clipToBounds().pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                var time = now.toDouble()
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
                    if (!moving && !pinched) {
                        val at = now + (down.position.x - size.width / 2f) / (perSecond.dp.toPx() / 1000f)
                        if (at >= 0 && at <= project.durationMs) {
                            project.locate(at.toLong())?.let { select(project.clips[it.first].id) }
                        }
                    }
                } finally {
                    if (moving) { if (atStart != null) trimEnd() else end() }
                }
            }
        },
    ) {
        val width = constraints.maxWidth.toFloat()
        val perMs = with(density) { perSecond.dp.toPx() } / 1000f
        val slot = with(density) { 56.dp.toPx() }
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
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        image?.let {
                            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        if (clip.id == selected) {
                            val color = MaterialTheme.colorScheme.primary
                            Box(Modifier.fillMaxWidth().height(4.dp).background(color))
                            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(color))
                        }
                    }
                }
            }
        }
        val index = timeline.clips.indexOfFirst { it.id == selected }
        if (index >= 0) {
            val left = width / 2 + (timeline.startOf(index) - position) * perMs
            val right = left + timeline.clips[index].outputMs * perMs
            val handle = with(density) { 16.dp.toPx() }
            listOf(left - handle, right).forEach { x ->
                Box(Modifier.offset { IntOffset(x.roundToInt(), 0) }.width(16.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        }
        Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(Color.White))
    }
}
