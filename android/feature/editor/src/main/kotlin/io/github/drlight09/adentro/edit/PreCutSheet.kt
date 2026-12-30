package io.github.drlight09.adentro.edit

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
internal data class PreCutDraft(val id: Int, val mode: PreCutMode, val a: Long, val b: Long, val onB: Boolean = false) {
    /** Instante que hay que ver: el borde que se conserva. [frame] es la duración de un cuadro. */
    fun shown(frame: Double): Long {
        val back = frame.roundToLong()
        val at = when {
            mode == PreCutMode.SPLIT -> a
            !onB -> if (mode == PreCutMode.CUT) a - back else a
            else -> if (mode == PreCutMode.CUT) b else b - back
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

private val names = listOf("Recortar" to PreCutMode.TRIM, "Cortar" to PreCutMode.CUT, "Dividir" to PreCutMode.SPLIT)

private fun seconds(ms: Double) = String.format(Locale.ROOT, "%d:%05.2f", ms.toLong() / 60_000, (ms % 60_000) / 1000)

@Composable
internal fun PreCutSheet(
    draft: PreCutDraft, timeline: Timeline, source: SourceInfo, frames: Frames,
    onChange: (PreCutDraft) -> Unit, onApply: () -> Unit, onCancel: () -> Unit,
) {
    val clip = timeline.clips.firstOrNull { it.id == draft.id } ?: return
    BackHandler(onBack = onCancel)
    val frame = 1000.0 / source.fps
    val length = clip.endMs - clip.startMs
    val result = timeline.precut(draft.id, draft.mode, draft.a, draft.b)
    val current by rememberUpdatedState(draft)
    val change by rememberUpdatedState(onChange)

    /** Mueve un borde al cuadro más cercano a [ms], sin cruzar el otro. */
    fun moved(d: PreCutDraft, onB: Boolean, ms: Long): PreCutDraft {
        val at = ((ms / frame).roundToLong() * frame).roundToLong()
        val gap = frame.roundToLong().coerceAtLeast(1)
        return when {
            d.mode == PreCutMode.SPLIT -> d.copy(a = at.coerceIn(clip.startMs, clip.endMs), onB = false)
            onB -> d.copy(b = if (ms >= clip.endMs) clip.endMs else at.coerceIn(minOf(d.a + gap, clip.endMs), clip.endMs), onB = true)
            else -> d.copy(a = if (ms <= clip.startMs) clip.startMs else at.coerceIn(clip.startMs, maxOf(d.b - gap, clip.startMs)), onB = false)
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Choices(names, draft.mode) { onChange(PreCutDraft.start(clip, it)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween) {
            Text(seconds((draft.a - clip.startMs) / clip.speed.toDouble()), color = Color.White)
            if (draft.mode != PreCutMode.SPLIT) Text(seconds((draft.b - clip.startMs) / clip.speed.toDouble()), color = Color.White)
        }
        frames.version // redibuja cuando llegan más miniaturas
        Canvas(
            Modifier.fillMaxWidth().height(56.dp).pointerInput(clip.id, length) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun time(x: Float) = clip.startMs + (x / size.width * length).roundToLong()
                    val start = current
                    val onB = start.mode != PreCutMode.SPLIT && abs(time(down.position.x) - start.b) < abs(time(down.position.x) - start.a)
                    fun move(x: Float) = change(moved(current, onB, time(x)))
                    move(down.position.x)
                    drag(down.id) {
                        it.consume()
                        move(it.position.x)
                    }
                }
            },
        ) {
            val cell = size.width / 8
            for (i in 0 until 8) {
                val image = frames.nearest(source.uri, clip.startMs + (length * (i + 0.5) / 8).toLong()) ?: continue
                // Recorte centrado de la miniatura para llenar la casilla sin deformarla.
                val scale = maxOf(cell / image.width, size.height / image.height)
                val w = (cell / scale).roundToInt().coerceAtMost(image.width)
                val h = (size.height / scale).roundToInt().coerceAtMost(image.height)
                clipRect(i * cell, 0f, (i + 1) * cell, size.height) {
                    drawImage(
                        image, IntOffset((image.width - w) / 2, (image.height - h) / 2), IntSize(w, h),
                        IntOffset((i * cell).roundToInt(), 0), IntSize(cell.roundToInt() + 1, size.height.roundToInt()),
                    )
                }
            }
            fun x(ms: Long) = (ms - clip.startMs).toFloat() / length * size.width
            fun shade(from: Float, to: Float) = drawRect(Color.Black.copy(alpha = 0.65f), Offset(from, 0f), Size(to - from, size.height))
            fun handle(at: Float) = drawRect(Color.White, Offset(at - 3.dp.toPx(), 0f), Size(6.dp.toPx(), size.height))
            when (draft.mode) {
                PreCutMode.TRIM -> { shade(0f, x(draft.a)); shade(x(draft.b), size.width) }
                PreCutMode.CUT -> shade(x(draft.a), x(draft.b))
                PreCutMode.SPLIT -> Unit
            }
            handle(x(draft.a))
            if (draft.mode != PreCutMode.SPLIT) handle(x(draft.b))
        }
        val total = result.timeline.durationMs - timeline.durationMs + clip.outputMs
        Text("Total ${seconds(total.toDouble())}", Modifier.align(Alignment.CenterHorizontally), color = Color.Gray)
        Row(Modifier.fillMaxWidth(), Arrangement.Center) {
            val edge = if (draft.onB) draft.b else draft.a
            TextButton(onClick = { onChange(moved(draft, draft.onB, edge - frame.roundToLong())) }) { Text("‹ Cuadro") }
            TextButton(onClick = { onChange(moved(draft, draft.onB, edge + frame.roundToLong())) }) { Text("Cuadro ›") }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween) {
            TextButton(onClick = onCancel) { Text("Cancelar") }
            TextButton(onClick = { onChange(PreCutDraft.start(clip, draft.mode)) }) { Text("Restablecer") }
            Button(onClick = onApply, enabled = result.timeline != timeline) { Text("Aplicar") }
        }
    }
}
