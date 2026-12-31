package io.github.drlight09.adentro.edit

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.mutableIntStateOf
import java.util.TreeMap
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
import io.github.drlight09.adentro.editor.MIN_CLIP_MS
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
    private val exactThread = Dispatchers.IO.limitedParallelism(1)
    private val exactReaders = HashMap<Uri, MediaMetadataRetriever>()
    @Volatile private var closed = false

    /** Miniaturas de cada video completo; solo se tocan desde el hilo principal. */
    private val strips = HashMap<Uri, TreeMap<Long, ImageBitmap>>()
    var version by mutableIntStateOf(0)
        private set

    /** La miniatura más cercana que ya exista: la tira nunca espera. */
    fun nearest(uri: Uri, ms: Long): ImageBitmap? {
        val map = strips[uri] ?: return null
        val a = map.floorEntry(ms)
        val b = map.ceilingEntry(ms)
        return if (a == null || (b != null && b.key - ms < ms - a.key)) b?.value else a.value
    }

    /** Lee el video entero una sola vez, primero salteado para cubrirlo pronto. */
    suspend fun prepare(context: android.content.Context, uri: Uri, durationMs: Long) {
        val map = strips.getOrPut(uri) { TreeMap() }
        if (uri.path.orEmpty().endsWith(".png")) {
            withContext(thread) { android.graphics.BitmapFactory.decodeFile(uri.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) }
                ?.let { map[0L] = it.asImageBitmap(); version++ }
            return
        }
        val step = maxOf(500L, durationMs / 180)
        val folder = java.io.File(context.cacheDir, "miniaturas/${uri.toString().hashCode()}-$durationMs").apply { mkdirs() }
        for (stride in intArrayOf(16, 4, 1, 1, 1)) for (i in 0..(durationMs / step).toInt() step stride) {
            val ms = i * step
            if (ms in map) continue
            val frame = withContext(thread) {
                if (closed) null else runCatching {
                    val saved = java.io.File(folder, "$ms.jpg")
                    android.graphics.BitmapFactory.decodeFile(saved.path)?.let { return@runCatching it }
                    val reader = readers.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(context, uri) } }
                    reader.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160)
                        ?.also { bitmap -> saved.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) } }
                }.getOrNull()
            } ?: continue
            map[ms] = frame.asImageBitmap()
            version++
        }
    }

    /** Busca franjas lisas en varios momentos del tramo, para no tomar por borde una escena oscura. */
    suspend fun borders(
        context: android.content.Context, uri: Uri, startMs: Long, endMs: Long, rotation: Int, mirror: Boolean,
    ): Borders? = withContext(exactThread) {
        if (closed) return@withContext null
        runCatching {
            val reader = exactReaders.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(context, uri) } }
            var width = 0
            var height = 0
            val shots = (0 until 9).mapNotNull { n ->
                val us = (startMs + (endMs - startMs) * (n + 0.5) / 9).toLong() * 1000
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
        exactThread.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable {
            closed = true
            exactReaders.values.forEach { it.release() }
            exactReaders.clear()
        })
    }
}

/** Tira de fotogramas: cursor fijo en el centro, cada tramo es un bloque. Pellizcar cambia la escala. */
@Composable
internal fun Filmstrip(
    frames: Frames,
    onTrimStart: (atStart: Boolean) -> Unit,
    onTrim: (sourceMs: Long) -> Timeline?,
    onShift: (positionMs: Long) -> Unit,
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
    onOrder: (Int) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var fling by remember { mutableStateOf<Job?>(null) }
    val isPlaying by rememberUpdatedState(playing)
    var perSecond by remember { mutableFloatStateOf(30f) }
    val now by rememberUpdatedState(position)
    val project by rememberUpdatedState(timeline)
    val start by rememberUpdatedState(onScrubStart)
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onScrubEnd)
    val select by rememberUpdatedState(onSelect)
    val order by rememberUpdatedState(onOrder)
    val chosen by rememberUpdatedState(selected)
    val trimStart by rememberUpdatedState(onTrimStart)
    val trim by rememberUpdatedState(onTrim)
    val trimEnd by rememberUpdatedState(onTrimEnd)
    val shift by rememberUpdatedState(onShift)
    val files by rememberUpdatedState(sources)

    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.surface
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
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
                if (clip != null && clip.holdMs == 0L) {
                    val left = size.width / 2f + (project.startOf(index) - now) * perMsAtDown
                    val right = left + clip.outputMs * perMsAtDown
                    val reach = 32.dp.toPx()
                    val inside = 4.dp.toPx()
                    if (down.position.x in (left - reach)..(left + inside)) atStart = true
                    else if (down.position.x in (right - inside)..(right + reach)) atStart = false
                }
                var dragged = 0f
                // Topes de las pestañas mientras se arrastran: a la izquierda, después del botón «+».
                val center = size.width / 2f
                val leftStop = 96.dp.toPx()
                val rightStop = size.width - 30.dp.toPx()
                val from = now
                val edgeX = if (clip == null) 0f else
                    center + (project.startOf(index) + (if (atStart == false) clip.outputMs else 0L) - from) * perMsAtDown
                var fingerX = down.position.x
                var auto: Job? = null
                val autoSpeed = 240.dp.toPx() // por segundo

                /** Aplica el arrastre; si la pestaña pasaría el tope, lo que se mueve es la tira. */
                fun applyTrim() {
                    val atLeft = atStart ?: return
                    val c = clip ?: return
                    val total = files[c.source].durationMs
                    val low = if (atLeft) -c.startMs else c.startMs + MIN_CLIP_MS - c.endMs
                    val high = if (atLeft) c.endMs - MIN_CLIP_MS - c.startMs else total - c.endMs
                    val perSource = perMsAtDown / c.speed
                    dragged = dragged.coerceIn(minOf(low, 0L) * perSource, maxOf(high, 0L) * perSource)
                    val next = trim((if (atLeft) c.startMs else c.endMs) + (dragged / perSource).toLong()) ?: return
                    val moved = next.clips[index]
                    // Al mover el inicio, lo de la derecha se queda quieto en pantalla.
                    val base = if (atLeft) from + moved.outputMs - c.outputMs else from
                    val edgeMs = next.startOf(index) + if (atLeft) 0L else moved.outputMs
                    val x = center + (edgeMs - base) * perMsAtDown
                    val held = x.coerceIn(minOf(leftStop, edgeX), maxOf(rightStop, edgeX))
                    shift(edgeMs - ((held - center) / perMsAtDown).toLong())
                }

                var held = false
                val hold = scope.launch {
                    kotlinx.coroutines.delay(viewConfiguration.longPressTimeoutMillis)
                    if (!held && !moving && !pinched && !wasFlinging && atStart == null) {
                        val at = now + (down.position.x - size.width / 2f) / perMsAtDown
                        if (at >= 0 && at <= project.durationMs) project.locate(at.toLong())?.let {
                            held = true
                            order(project.clips[it.first].id)
                        }
                    }
                }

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
                            if (edge != null) {
                                trimStart(edge)
                                // Con el dedo en un tope, el borde sigue avanzando solo.
                                auto = scope.launch {
                                    var last = withFrameNanos { it }
                                    while (true) {
                                        val frame = withFrameNanos { it }
                                        val seconds = (frame - last) / 1e9f
                                        last = frame
                                        val push = when {
                                            fingerX > rightStop && dragged > 0 -> 1f
                                            fingerX < leftStop && dragged < 0 -> -1f
                                            else -> 0f
                                        }
                                        if (push != 0f) {
                                            dragged += push * autoSpeed * seconds
                                            applyTrim()
                                        }
                                    }
                                }
                            } else start()
                        }
                        val edge = atStart
                        event.changes.firstOrNull { it.id == down.id }?.let { fingerX = it.position.x }
                        if (moving && edge != null && clip != null) {
                            applyTrim()
                        } else if (moving) {
                            time = (time - pan / (perSecond.dp.toPx() / 1000f)).coerceIn(0.0, project.durationMs.toDouble())
                            scrub(time.toLong())
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    if (!moving && !pinched && !wasFlinging) {
                        val at = now + (down.position.x - size.width / 2f) / (perSecond.dp.toPx() / 1000f)
                        if (at >= 0 && at <= project.durationMs) {
                            project.locate(at.toLong())?.let {
                                val id = project.clips[it.first].id
                                select(id)
                            }
                        } else select(0)
                    }
                } finally {
                    auto?.cancel()
                    hold.cancel()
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
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            frames.version // redibuja al llegar miniaturas
            var clipStart = 0L
            timeline.clips.forEach { clip ->
                val left = width / 2 + (clipStart - position) * perMs
                clipStart += clip.outputMs
                val from = maxOf(0f, left)
                val to = minOf(size.width, left + clip.outputMs * perMs - 2.dp.toPx())
                if (to > from) clipRect(from, 0f, to, size.height) {
                    drawRect(Color.DarkGray)
                    // Rejilla anclada al video original: cortar no mueve ni recarga ningún cuadro.
                    val origin = left - clip.startMs / clip.speed * perMs
                    var x = origin + floor((from - origin) / slot) * slot
                    while (x < to) {
                        val at = if (clip.holdMs > 0) 0L else ((x - origin + slot / 2) / perMs * clip.speed).toLong()
                        frames.nearest(sources[clip.source].uri, at)?.let {
                            val side = minOf(it.width, it.height)
                            drawImage(
                                it, IntOffset((it.width - side) / 2, (it.height - side) / 2), IntSize(side, side),
                                IntOffset(x.roundToInt(), 0), IntSize(ceil(slot).toInt(), size.height.toInt()),
                            )
                        }
                        x += slot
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
            // Se dibuja en lienzo: una caja quedaría recortada al ancho de la pantalla.
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                drawRect(ink, Offset(left, 0f), androidx.compose.ui.geometry.Size(length, size.height), style = Stroke(3.dp.toPx()))
            }
            Box(at(left + length - with(density) { 46.dp.toPx() })) {
                Text(
                    "%.1f s".format(clip.outputMs / 1000.0), color = Color.White, fontSize = 11.sp,
                    modifier = Modifier.background(Color(0x99000000)).padding(3.dp),
                )
            }
            // Pestañas por fuera del bloque, encima de los vecinos.
            (if (clip.holdMs > 0) emptyList() else listOf(left - tab to "❮", left + length to "❯")).forEach { (x, mark) ->
                Box(at(x).width(22.dp).height(64.dp).background(ink, RoundedCornerShape(8.dp)), Alignment.Center) {
                    Text(mark, color = paper)
                }
            }
        }
        // Un círculo debajo de cada separación.
        Canvas(Modifier.fillMaxWidth().height(86.dp)) {
            var edge = 0L
            timeline.clips.dropLast(1).forEach {
                edge += it.outputMs
                drawCircle(ink, 5.dp.toPx(), Offset(width / 2 + (edge - position) * perMs, 71.dp.toPx()))
            }
        }
        val start = width / 2 - position * perMs
        TextButton(onClick = onMuteAll, modifier = at(start - with(density) { 110.dp.toPx() }).height(64.dp)) {
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SpeakerIcon(timeline.muted)
                Text(if (timeline.muted) "Activar" else "Silenciar", color = Color(0xFF8E8E8E), fontSize = 11.sp, maxLines = 1, softWrap = false)
            }
        }
        // Regla: una marca cada tantos segundos según la escala.
        val every = listOf(1, 2, 5, 10, 30, 60, 300).firstOrNull { it * perSecond >= 55 } ?: 600
        val firstMark = maxOf(0, ((position / 1000 - width / 2 / perMs / 1000) / every).toInt())
        for (n in firstMark..firstMark + (width / (every * 1000 * perMs)).toInt() + 1) {
            val ms = n * every * 1000L
            if (ms <= timeline.durationMs) Text(
                "%02d:%02d".format(ms / 60_000, ms / 1000 % 60), color = Color.Gray, fontSize = 11.sp,
                modifier = Modifier.offset { IntOffset((start + ms * perMs - 16.dp.toPx()).roundToInt(), 68.dp.roundToPx()) },
            )
        }
        Box(Modifier.align(Alignment.TopCenter).width(3.dp).height(68.dp).background(ink))
    }
}

/** Altavoz relleno: con ondas si hay sonido, con aspa si todo está silenciado. */
@Composable
private fun SpeakerIcon(muted: Boolean) {
    fun path(d: String) = androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath()
    val body = remember { path("M3 9H7L13 4V20L7 15H3Z") }
    val marks = remember(muted) { path(if (muted) "M16 9L22 15M22 9L16 15" else "M16 9Q18.5 12 16 15M19 6Q24 12 19 18") }
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(28.dp)) {
        val k = size.width / 24f
        drawContext.transform.scale(k, k, Offset.Zero)
        drawPath(body, tint)
        drawPath(body, tint, style = Stroke(1.5f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawPath(marks, tint, style = Stroke(2f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
