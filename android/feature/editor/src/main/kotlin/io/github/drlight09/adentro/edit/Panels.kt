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
