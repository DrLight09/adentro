package io.github.drlight09.adentro.edit

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
internal fun FormatPanel(format: Format, color: Int, onColor: (Int) -> Unit, onChange: (Format) -> Unit) {
    Choices(listOf("Original" to 0f, "9:16" to 9f / 16, "4:5" to 0.8f, "1:1" to 1f, "16:9" to 16f / 9), format.ratio) {
        onChange(format.copy(ratio = it))
    }
    Choices(listOf("Ajustar" to false, "Rellenar" to true), format.fill) { onChange(format.copy(fill = it)) }
    if (!format.fill) {
        Text("Ver los bordes en color (el video se exporta con borde negro)", Modifier.padding(horizontal = 12.dp))
        Choices(listOf(
            "Negro" to -0x1000000, "Blanco" to -0x1, "Gris" to -0x7f7f80, "Crema" to -0x0b0e16,
            "Rojo" to -0x1ab7b3, "Azul" to -0xda9c15, "Verde" to -0xed5eb0,
        ), color, onColor)
    }
}

/** Resolución, calidad y salida, con el peso aproximado. */
@Composable
internal fun ExportPanel(sources: List<SourceInfo>, timeline: Timeline, allowCopy: Boolean, onExport: (List<ExportJob>) -> Unit) {
    var side by remember { mutableIntStateOf(0) }
    var custom by remember { mutableStateOf<String?>(null) }
    var level by remember { mutableFloatStateOf(1.25f) }
    var apart by remember { mutableStateOf(false) }
    val separate = apart && timeline.clips.size > 1
    val parts = if (separate) timeline.apart() else listOf(timeline)
    fun bitrate(part: Timeline) = videoBitrate(
        part.clips.maxOf { sources[it.source].bitrate }.takeIf { it > 0 } ?: sources.maxOf { it.bitrate }, level,
        part.outputSize(side) { sources[it.source].size }, part.outputSize { sources[it.source].size },
    )
    val bytes = parts.sumOf { (bitrate(it) + 192_000L) * it.durationMs / 8000 }
    val size = timeline.outputSize(side) { sources[it.source].size }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Sin cambios y en calidad original no hay nada que recomprimir.
    val exact = allowCopy && side == 0 && custom == null && level == 1.25f && timeline.clips.firstOrNull()?.let { c ->
        val s = sources[c.source]
        !s.still && timeline.untouched(s.durationMs) && context.contentResolver.getType(s.uri) == "video/mp4"
    } == true
    if (timeline.clips.size > 1) Choices(listOf("Un solo video" to false, "Cada bloque aparte" to true), apart) { apart = it }
    Choices(listOf("Original" to 0, "4K" to 2160, "1440p" to 1440, "1080p" to 1080, "720p" to 720, "480p" to 480, "A medida" to -1), if (custom != null) -1 else side) {
        if (it < 0) custom = "" else { custom = null; side = it }
    }
    custom?.let { text ->
        androidx.compose.material3.OutlinedTextField(
            text, { typed ->
                custom = typed.filter(Char::isDigit).take(4)
                side = custom?.toIntOrNull()?.takeIf { it in 144..2160 } ?: 0
            },
            Modifier.padding(horizontal = 12.dp), singleLine = true,
            label = { Text("Lado corto en píxeles (144 a 2160)") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        )
    }
    Choices(listOf("Como el original" to 1.25f, "Equilibrada" to 0.6f, "Liviana" to 0.35f), level) { level = it }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val what = if (separate) "${parts.size} videos" else "${size.width} × ${size.height}"
        Text("$what · unos ${maxOf(1, bytes / 1_000_000)} MB", Modifier.weight(1f))
        Button(enabled = custom == null || side > 0, onClick = {
            if (exact) onExport(listOf(ExportJob(composition(sources, timeline), bitrate(timeline), copy = sources[timeline.clips[0].source].uri, bytes = bytes)))
            else onExport(parts.mapIndexed { i, part ->
                val out = part.outputSize(side) { sources[it.source].size }
                ExportJob(composition(sources, part, side), bitrate(part), if (separate) "-bloque-${i + 1}" else "", out.width, out.height, bytes = (bitrate(part) + 192_000L) * part.durationMs / 8000)
            })
        }) { Text("Exportar") }
    }
    if (exact) Text("Sin cambios: se guarda una copia exacta, con sus datos originales (fecha, ubicación si la tiene).", Modifier.padding(horizontal = 12.dp))
}
