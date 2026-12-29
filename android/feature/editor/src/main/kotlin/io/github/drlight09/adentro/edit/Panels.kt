package io.github.drlight09.adentro.edit

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as Extent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.editor.*
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun <T> Choices(options: List<Pair<String, T>>, selected: T?, onPick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) -> FilterChip(selected == value, { onPick(value) }, { Text(label) }) }
    }
}

@Composable
internal fun FormatPanel(format: Format, onChange: (Format) -> Unit) {
    Choices(listOf("Original" to 0f, "9:16" to 9f / 16, "4:5" to 0.8f, "1:1" to 1f, "16:9" to 16f / 9), format.ratio) {
        onChange(format.copy(ratio = it))
    }
    Choices(listOf("Ajustar" to false, "Rellenar" to true), format.fill) { onChange(format.copy(fill = it)) }
}

/** Resolución, calidad y salida, con el peso aproximado. */
@Composable
internal fun ExportPanel(sources: List<SourceInfo>, timeline: Timeline, onExport: (List<ExportJob>) -> Unit) {
    var side by remember { mutableIntStateOf(0) }
    var level by remember { mutableFloatStateOf(1f) }
    var apart by remember { mutableStateOf(false) }
    val separate = apart && timeline.clips.size > 1
    val parts = if (separate) timeline.apart() else listOf(timeline)
    fun bitrate(part: Timeline) = videoBitrate(
        part.clips.maxOf { sources[it.source].bitrate }, level,
        part.outputSize(side) { sources[it.source].size }, part.outputSize { sources[it.source].size },
    )
    val bytes = parts.sumOf { (bitrate(it) + AUDIO_BITRATE) * it.durationMs / 8000 }
    val size = timeline.outputSize(side) { sources[it.source].size }
    if (timeline.clips.size > 1) Choices(listOf("Un solo video" to false, "Cada bloque aparte" to true), apart) { apart = it }
    Choices(listOf("Original" to 0, "1080p" to 1080, "720p" to 720, "480p" to 480), side) { side = it }
    Choices(listOf("Como el original" to 1f, "Equilibrada" to 0.6f, "Liviana" to 0.35f), level) { level = it }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val what = if (separate) "${parts.size} videos" else "${size.width} × ${size.height}"
        Text("$what · unos ${maxOf(1, bytes / 1_000_000)} MB", Modifier.weight(1f))
        Button(onClick = {
            onExport(parts.mapIndexed { i, part ->
                ExportJob(composition(sources, part, side), bitrate(part), if (separate) "-bloque-${i + 1}" else "")
            })
        }) { Text("Exportar") }
    }
}

/** Recorte del encuadre: se arrastran las esquinas, o el interior para moverlo. */
@Composable
internal fun CropScreen(
    frame: Bitmap, pixels: Pair<Float, Float>, initial: Area?, detect: suspend () -> Borders?,
    onApply: (Area?) -> Unit, onCancel: () -> Unit,
) {
    var area by remember { mutableStateOf(initial ?: Area()) }
    var ratio by remember { mutableFloatStateOf(0f) }
    val shape = frame.width.toFloat() / frame.height
    val k by rememberUpdatedState(if (ratio == 0f) 0f else ratio / shape)
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var withText by remember { mutableStateOf<Area?>(null) }
    fun use(found: Area) { area = found; ratio = 0f }
    fun whole(a: Area?) = a == null || (a.w > 0.995f && a.h > 0.995f)
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), Alignment.Center) {
            Box(Modifier.aspectRatio(shape)) {
                Image(frame.asImageBitmap(), null, Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                    var handle: Pair<Boolean?, Boolean?>? = null
                    detectDragGestures(onDragStart = { at ->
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
                        area = handle?.let { area.drag(it.first, it.second, dx, dy, k) } ?: area.move(dx, dy)
                    }
                }) {
                    val at = Offset(area.x * size.width, area.y * size.height)
                    val extent = Extent(area.w * size.width, area.h * size.height)
                    drawRect(Color.White, at, extent, style = Stroke(2.dp.toPx()))
                    listOf(at, at + Offset(extent.width, 0f), at + Offset(0f, extent.height), at + Offset(extent.width, extent.height))
                        .forEach { drawCircle(Color.White, 8.dp.toPx(), it) }
                    listOf(
                        at + Offset(extent.width / 2, 0f), at + Offset(extent.width / 2, extent.height),
                        at + Offset(0f, extent.height / 2), at + Offset(extent.width, extent.height / 2),
                    ).forEach { drawCircle(Color.White, 5.dp.toPx(), it) }
                }
            }
        }
        Text("${(area.w * pixels.first).roundToInt()} × ${(area.h * pixels.second).roundToInt()}")
        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        Row {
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
        ), ratio) {
            ratio = it
            if (it > 0) area = Area.centered(it / shape)
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.SpaceBetween) {
            TextButton(onClick = onCancel) { Text("Cancelar") }
            TextButton(onClick = { area = Area(); ratio = 0f }) { Text("Restablecer") }
            Button(onClick = { onApply(area.takeIf { it.w < 0.999f || it.h < 0.999f }) }) { Text("Aplicar") }
        }
    }
}
