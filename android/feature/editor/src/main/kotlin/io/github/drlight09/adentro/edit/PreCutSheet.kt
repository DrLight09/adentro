package io.github.drlight09.adentro.edit

import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.editor.Clip
import io.github.drlight09.adentro.editor.PreCutMode
import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.editor.precut
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** El corte que se está preparando. [a] y [b] son instantes del original; [onB] dice qué borde se movió. */
internal data class PreCutDraft(val id: Int, val mode: PreCutMode, val a: Long, val b: Long, val onB: Boolean = false, val picked: Boolean = false) {
    /** Instante que hay que ver: el borde que se conserva. [frame] es la duración de un cuadro. */
    fun shown(frame: Double): Long {
        val back = frame.roundToLong()
        val at = when {
            mode == PreCutMode.SPLIT -> a
            !onB -> a
            else -> b - back
        }
        return at.coerceAtLeast(0)
    }

    companion object {
        fun start(clip: Clip, mode: PreCutMode): PreCutDraft {
            val length = clip.endMs - clip.startMs
            return when (mode) {
                PreCutMode.TRIM -> PreCutDraft(clip.id, mode, clip.startMs, clip.endMs)
                PreCutMode.CUT -> PreCutDraft(clip.id, mode, clip.startMs + length / 4, clip.endMs - length / 4)
                PreCutMode.SPLIT -> PreCutDraft(clip.id, mode, clip.startMs + length / 2, clip.endMs)
            }
        }
    }
}

private val names = listOf("Recortar" to PreCutMode.TRIM, "Cortar" to PreCutMode.CUT, "Dividirse" to PreCutMode.SPLIT)

private fun seconds(ms: Double) = String.format(Locale.ROOT, "%d:%05.2f", ms.toLong() / 60_000, (ms % 60_000) / 1000)

@Composable
internal fun PreCutSheet(
    draft: PreCutDraft, timeline: Timeline, source: SourceInfo, frames: Frames,
    onChange: (PreCutDraft) -> Unit, playhead: Long, onSeek: (Long) -> Unit,
    onApply: () -> Unit, onCancel: () -> Unit,
) {
    val clip = timeline.clips.firstOrNull { it.id == draft.id } ?: return
    BackHandler(onBack = onCancel)
    val frame = 1000.0 / source.fps
    val step = frame.roundToLong().coerceAtLeast(1)
    val lo = if (draft.mode == PreCutMode.TRIM) clip.fromMs else clip.startMs
    val hi = if (draft.mode == PreCutMode.TRIM) clip.toMs else clip.endMs
    val length = (hi - lo).coerceAtLeast(1)
    val split = draft.mode == PreCutMode.SPLIT
    val current by rememberUpdatedState(draft)
    val change by rememberUpdatedState(onChange)
    val seek by rememberUpdatedState(onSeek)
    var typing by remember { mutableStateOf<Boolean?>(null) } // false: inicio, true: final
    var asLength by remember { mutableStateOf(false) }
    val teal = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.surface

    fun moved(d: PreCutDraft, onB: Boolean, ms: Long): PreCutDraft {
        val at = ((ms / frame).roundToLong() * frame).roundToLong()
        return when {
            split -> d.copy(a = at.coerceIn(lo, hi), onB = false, picked = true)
            onB -> d.copy(b = if (ms >= hi) hi else at.coerceIn(minOf(d.a + step, hi), hi), onB = true, picked = true)
            else -> d.copy(a = if (ms <= lo) lo else at.coerceIn(lo, maxOf(d.b - step, lo)), onB = false, picked = true)
        }
    }
    fun shownAt(ms: Long) = seconds((ms - lo) / clip.speed.toDouble())
    fun stepBy(delta: Long) {
        if (draft.picked || split) onChange(moved(draft, draft.onB, (if (draft.onB) draft.b else draft.a) + delta))
        else onSeek((playhead + delta).coerceIn(lo, hi))
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            names.forEach { (name, mode) ->
                TextButton(onClick = { onChange(PreCutDraft.start(clip, mode)) }, Modifier.weight(1f)) {
                    Text(name, color = ink, textDecoration = if (draft.mode == mode) TextDecoration.Underline else null)
                }
            }
            TextButton(onClick = onApply) { Icon(AppIcons.Check, "Aplicar", tint = ink) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            @Composable
            fun time(ms: Long, second: Boolean) = Text(shownAt(ms), Modifier.clickable { typing = second }.padding(8.dp),
                color = teal, textDecoration = TextDecoration.Underline)
            time(draft.a, false)
            Text(shownAt(playhead.coerceIn(lo, hi)), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (split) Text(shownAt(hi), Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) else time(draft.b, true)
        }
        frames.version // redibuja cuando llegan más miniaturas
        Canvas(
            Modifier.fillMaxWidth().height(68.dp).pointerInput(clip.id, lo, length, split) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val side = 28.dp.toPx()
                    val wide = size.width - 2 * side
                    fun time(x: Float) = lo + ((x - side) / wide * length).toLong().coerceIn(0, length)
                    val start = current
                    val atA = side + (start.a - lo).toFloat() / length * wide - side / 2
                    val atB = side + (start.b - lo).toFloat() / length * wide + side / 2
                    val onB = abs(down.position.x - atB) < abs(down.position.x - atA)
                    val handle = !split && abs(down.position.x - if (onB) atB else atA) <= side * 0.8f
                    // Tocar una pestaña solo la elige; arrastrarla la mueve. Fuera de ellas se mueve el cursor.
                    fun free(x: Float) { if (split) change(moved(current, false, time(x))) else seek(time(x)) }
                    if (handle) change(start.copy(onB = onB, picked = true)) else free(down.position.x)
                    val from = if (onB) start.b else start.a
                    var moving = false
                    drag(down.id) {
                        it.consume()
                        val dx = it.position.x - down.position.x
                        if (!handle) free(it.position.x)
                        else if (moving || abs(dx) > viewConfiguration.touchSlop) {
                            moving = true
                            change(moved(current, onB, from + (dx / wide * length).toLong()))
                        }
                    }
                }
            },
        ) {
            val side = 28.dp.toPx()
            val wide = size.width - 2 * side
            fun x(ms: Long) = side + (ms - lo).toFloat() / length * wide
            val cell = wide / 8
            for (i in 0 until 8) {
                val image = frames.nearest(source.uri, lo + (length * (i + 0.5) / 8).toLong()) ?: continue
                val scale = maxOf(cell / image.width, size.height / image.height)
                val w = (cell / scale).roundToInt().coerceAtMost(image.width)
                val h = (size.height / scale).roundToInt().coerceAtMost(image.height)
                drawImage(
                    image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w, h),
                    IntOffset((side + i * cell).roundToInt(), 0), IntSize(cell.roundToInt() + 1, size.height.roundToInt()),
                )
            }
            fun shade(from: Float, to: Float) = drawRect(Color.Black.copy(alpha = 0.65f), Offset(from, 0f), Size((to - from).coerceAtLeast(0f), size.height))
            when (draft.mode) {
                PreCutMode.TRIM -> { shade(side, x(draft.a)); shade(x(draft.b), side + wide) }
                PreCutMode.CUT -> shade(x(draft.a), x(draft.b))
                PreCutMode.SPLIT -> Unit
            }
            fun handle(left: Float, second: Boolean) {
                drawRoundRect(ink, Offset(left, 0f), Size(side, size.height), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                val color = if (draft.picked && draft.onB == second) Color(0xFF12A150) else paper
                val tip = left + side * if (second) 0.62f else 0.38f
                val back = left + side * if (second) 0.38f else 0.62f
                drawLine(color, Offset(back, size.height * 0.38f), Offset(tip, size.height * 0.5f), 3.dp.toPx())
                drawLine(color, Offset(tip, size.height * 0.5f), Offset(back, size.height * 0.62f), 3.dp.toPx())
            }
            if (!split) { handle(x(draft.a) - side, false); handle(x(draft.b), true) }
            val line = if (split) draft.a else playhead.coerceIn(lo, hi)
            drawRect(ink, Offset(x(line) - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height))
        }
        val total = timeline.precut(draft.id, draft.mode, draft.a, draft.b).timeline.durationMs - timeline.durationMs + clip.outputMs
        Text("Total ${seconds(total.toDouble())}", Modifier.align(androidx.compose.ui.Alignment.End).padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
            TextButton(onClick = { stepBy(-step) }) { Text("⇤ Fotograma ant.", color = ink) }
            TextButton(onClick = { stepBy(step) }) { Text("Fotograma sig. ⇥", color = ink) }
        }
    }

    typing?.let { second ->
        val edge = if (second) draft.b else draft.a
        val value = if (asLength) draft.b - draft.a else edge - lo
        val shown = (value / clip.speed / 100).roundToLong() / 10.0
        var minutes by remember(second, asLength) { mutableStateOf((shown / 60).toInt().toString()) }
        var secs by remember(second, asLength) { mutableStateOf("%.1f".format(Locale.ROOT, shown % 60)) }
        val initial = remember(second, asLength) { minutes to secs }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { typing = null },
            title = { Text(if (second) "Final" else "Inicio") },
            text = {
                Column {
                    Choices(listOf("Marca de tiempo" to false, "Duración" to true), asLength) { asLength = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedTextField(minutes, { minutes = it }, Modifier.weight(1f), singleLine = true, label = { Text("min") })
                        androidx.compose.material3.OutlinedTextField(secs, { secs = it }, Modifier.weight(1f), singleLine = true, label = { Text("seg") })
                    }
                    Text("Máximo ${seconds(length / clip.speed.toDouble())}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    // Aceptar sin escribir nada no debe mover el borde al décimo de segundo.
                    if (minutes to secs == initial) { typing = null; return@TextButton }
                    val typed = (minutes.toLongOrNull() ?: 0) * 60_000 + ((secs.replace(',', '.').toDoubleOrNull() ?: 0.0) * 1000).toLong()
                    val ms = (typed * clip.speed).toLong()
                    val at = if (!asLength) lo + ms else if (second) draft.a + ms else draft.b - ms
                    onChange(moved(draft, second, at))
                    typing = null
                }) { Icon(AppIcons.Check, "Listo") }
            },
        )
    }
}
