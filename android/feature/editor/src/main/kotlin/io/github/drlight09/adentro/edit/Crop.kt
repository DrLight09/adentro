package io.github.drlight09.adentro.edit

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Extent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.editor.Area
import io.github.drlight09.adentro.editor.Borders
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** El encuadre que se está preparando. [ratio] es la proporción fijada (0 = libre). */
internal data class CropDraft(val id: Int, val area: Area, val ratio: Float = 0f)

/** Marco y cuadrícula sobre el video. [shape] es ancho/alto del cuadro completo. */
@Composable
internal fun CropOverlay(draft: CropDraft, shape: Float, playing: Boolean, onTap: () -> Unit, onChange: (CropDraft) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val current by rememberUpdatedState(draft)
    val change by rememberUpdatedState(onChange)
    val k by rememberUpdatedState(if (draft.ratio == 0f) 0f else draft.ratio / shape)
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { tap() } }.pointerInput(draft.id) {
        var handle: Pair<Boolean?, Boolean?>? = null
        detectDragGestures(onDragStart = { at ->
            val area = current.area
                        val x = at.x / size.width
                        val y = at.y / size.height
                        val reach = 32.dp.toPx()
                        fun near(cx: Float, cy: Float) = Offset((x - cx) * size.width, (y - cy) * size.height).getDistance()
                        // Esquinas primero; después el centro de cada lado.
                        val corners = listOf(true, false).flatMap { west -> listOf(true, false).map { north ->
                            (west as Boolean? to north as Boolean?) to
                                near(if (west) area.x else area.x + area.w, if (north) area.y else area.y + area.h)
                        } }
                        val sides = listOf(
                            (true as Boolean? to null as Boolean?) to near(area.x, area.y + area.h / 2),
                            (false as Boolean? to null as Boolean?) to near(area.x + area.w, area.y + area.h / 2),
                            (null as Boolean? to true as Boolean?) to near(area.x + area.w / 2, area.y),
                            (null as Boolean? to false as Boolean?) to near(area.x + area.w / 2, area.y + area.h),
                        )
                        handle = (corners.filter { it.second < reach }.minByOrNull { it.second }
                            ?: sides.filter { it.second < reach }.minByOrNull { it.second })?.first
                    }) { change, drag ->
                        change.consume()
                        val dx = drag.x / size.width
                        val dy = drag.y / size.height
                        val area = current.area
            change(current.copy(area = handle?.let { area.drag(it.first, it.second, dx, dy, k) } ?: area.move(dx, dy)))
                    }
    }) {
        val area = draft.area
                    val at = Offset(area.x * size.width, area.y * size.height)
                    val extent = Extent(area.w * size.width, area.h * size.height)
                    drawRect(Color.White, at, extent, style = Stroke(2.dp.toPx()))
                    listOf(at, at + Offset(extent.width, 0f), at + Offset(0f, extent.height), at + Offset(extent.width, extent.height))
                        .forEach { drawCircle(Color.White, 8.dp.toPx(), it) }
                    listOf(
                        at + Offset(extent.width / 2, 0f), at + Offset(extent.width / 2, extent.height),
                        at + Offset(0f, extent.height / 2), at + Offset(extent.width, extent.height / 2),
                    ).forEach { drawCircle(Color.White, 5.dp.toPx(), it) }
        if (!playing) {
            val c = at + Offset(extent.width / 2, extent.height / 2)
            val r = 28.dp.toPx()
            drawCircle(Color(0x99000000), r, c)
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(c.x - r / 4, c.y - r / 2.5f); lineTo(c.x + r / 2, c.y); lineTo(c.x - r / 4, c.y + r / 2.5f); close()
            }, Color.White)
        }
        // Cuadrícula de tercios dentro del encuadre.
        for (i in 1..2) {
            val x = at.x + extent.width * i / 3
            val y = at.y + extent.height * i / 3
            drawLine(Color(0x80FFFFFF), Offset(x, at.y), Offset(x, at.y + extent.height), 1.dp.toPx())
            drawLine(Color(0x80FFFFFF), Offset(at.x, y), Offset(at.x + extent.width, y), 1.dp.toPx())
        }
    }
}

@Composable
internal fun CropControls(
    draft: CropDraft, shape: Float, pixels: Pair<Float, Float>, playing: Boolean, position: Long, length: Long,
    detect: suspend () -> Borders?, onChange: (CropDraft) -> Unit, onPlay: () -> Unit, onSeek: (Long) -> Unit,
    onApply: (Area?) -> Unit, onCancel: () -> Unit,
    onRotate: () -> Unit, onFlip: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(draft)
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var withText by remember { mutableStateOf<Area?>(null) }
    fun use(found: Area) = onChange(current.copy(area = found, ratio = 0f))
    fun whole(a: Area?) = a == null || (a.w > 0.995f && a.h > 0.995f)
    val area = draft.area
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onPlay) { Text(if (playing) "Pausa" else "Reproducir") }
            Slider(
                value = position.coerceIn(0, length).toFloat(), onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..maxOf(1f, length.toFloat()), modifier = Modifier.weight(1f),
            )
        }
        Text("${(area.w * pixels.first).roundToInt()} × ${(area.h * pixels.second).roundToInt()}", color = MaterialTheme.colorScheme.onSurface)
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            TextButton(onClick = onRotate) { Text("Girar 90°") }
            TextButton(onClick = onFlip) { Text("Voltear") }
            TextButton(enabled = !searching, onClick = {
                searching = true
                withText = null
                note = "Buscando los bordes…"
                scope.launch {
                    val result = detect()
                    val plain = result?.plain
                    val more = result?.withText
                    note = when {
                        result == null -> "No pude revisar el video."
                        plain == null || whole(plain) -> "No encontré franjas lisas."
                        else -> "Bordes quitados. Revisa y aplica."
                    }
                    if (plain != null && !whole(plain)) use(plain)
                    if (more != null && !whole(more) && more.w * more.h < (plain?.let { it.w * it.h } ?: 1f) - 0.01f) withText = more
                    searching = false
                }
            }) { Text("Quitar bordes") }
            withText?.let { found -> TextButton(onClick = { use(found); withText = null }) { Text("También franjas con texto") } }
        }
        Choices(listOf(
            "Libre" to 0f, "Original" to shape, "1:1" to 1f, "4:5" to 0.8f, "9:16" to 9f / 16, "16:9" to 16f / 9,
            "3:4" to 0.75f, "2:3" to 2f / 3, "3:2" to 1.5f, "2.35:1" to 2.35f, "2:1" to 2f, "1:2" to 0.5f,
        ), draft.ratio) {
            onChange(draft.copy(area = if (it > 0) Area.centered(it / shape) else draft.area, ratio = it))
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween) {
            TextButton(onClick = onCancel) { Text("Cancelar") }
            TextButton(onClick = { onChange(draft.copy(area = Area(), ratio = 0f)) }) { Text("Restablecer") }
            Button(onClick = { onApply(area.takeIf { it.w < 0.999f || it.h < 0.999f }) }) { Text("Aplicar") }
        }
    }
}
