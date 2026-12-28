package io.github.drlight09.adentro.duplicates.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.duplicates.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Mode(val label: String) { SIDE("Lado a lado"), CURTAIN("Cortina"), FLIP("Alternar") }

private fun load(context: Context, item: Item, ms: Long): Bitmap? = runCatching {
    if (item.isVideo) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, item.uri)
            retriever.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280)
        } finally {
            retriever.release()
        }
    } else ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri)) { decoder, info, _ ->
        val long = maxOf(info.size.width, info.size.height)
        if (long > 2048) decoder.setTargetSize(maxOf(1, info.size.width * 2048 / long), maxOf(1, info.size.height * 2048 / long))
    }
}.getOrNull()

@Composable
private fun frame(item: Item, ms: Long): Bitmap? {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, item.uri, ms) {
        value = withContext(Dispatchers.IO) { load(context, item, ms) }
    }
    return bitmap
}

@Composable
internal fun CompareScreen(relation: Relation, marked: Set<Uri>, onBack: () -> Unit) {
    val context = LocalContext.current
    // En un fragmento, A es el corto y B se adelanta hasta donde empieza la coincidencia.
    val swap = relation.a.durationMs > relation.b.durationMs
    val a = if (swap) relation.b else relation.a
    val b = if (swap) relation.a else relation.b
    val offset = if (relation.verdict.category == Category.FRAGMENT) relation.verdict.offsetMs ?: 0L else 0L

    var mode by remember { mutableStateOf(Mode.SIDE) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var cut by remember { mutableFloatStateOf(0.5f) }
    var second by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var time by remember { mutableStateOf(0L) }

    val first = frame(a, time)
    val other = frame(b, time + offset)
    val zoom = Modifier.fillMaxSize().graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationX = pan.x
        translationY = pan.y
    }
    val gestures = Modifier
        .pointerInput(Unit) {
            detectTransformGestures { _, drag, factor, _ ->
                scale = (scale * factor).coerceIn(1f, 8f)
                pan = if (scale == 1f) Offset.Zero else pan + drag
            }
        }
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = 1f; pan = Offset.Zero }, onTap = { second = !second }) }

    @Composable
    fun Pane(bitmap: Bitmap?, name: String, modifier: Modifier) {
        Box(modifier.clipToBounds()) {
            bitmap?.let { Image(it.asImageBitmap(), name, zoom, contentScale = ContentScale.Fit) }
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onBack) { Text("Volver") }
                Mode.entries.forEach { FilterChip(selected = mode == it, onClick = { mode = it }, label = { Text(it.label) }) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().then(gestures)) {
                when (mode) {
                    Mode.SIDE -> if ((first?.width ?: 0) < (first?.height ?: 1)) Row(Modifier.fillMaxSize()) {
                        Pane(first, a.name, Modifier.weight(1f).fillMaxSize())
                        Pane(other, b.name, Modifier.weight(1f).fillMaxSize())
                    } else Column(Modifier.fillMaxSize()) {
                        Pane(first, a.name, Modifier.weight(1f).fillMaxWidth())
                        Pane(other, b.name, Modifier.weight(1f).fillMaxWidth())
                    }
                    Mode.CURTAIN -> {
                        Pane(first, a.name, Modifier.fillMaxSize())
                        Pane(other, b.name, Modifier.fillMaxSize().drawWithContent {
                            clipRect(left = size.width * cut) { this@drawWithContent.drawContent() }
                        })
                    }
                    Mode.FLIP -> Pane(if (second) other else first, if (second) b.name else a.name, Modifier.fillMaxSize())
                }
            }
            if (mode == Mode.CURTAIN) Slider(value = cut, onValueChange = { cut = it })
            if (mode == Mode.FLIP) Text("Toca para alternar. Ahora: ${if (second) "B" else "A"}")
            if (a.isVideo) {
                Slider(
                    value = position,
                    onValueChange = { position = it },
                    onValueChangeFinished = { time = (position * (a.durationMs - 100).coerceAtLeast(0)).toLong() },
                )
                Text("Cuadro en ${time / 1000.0} s" + if (offset > 0) " (B desde ${offset / 1000.0} s)" else "")
            }
            listOf("A" to a, "B" to b).forEach { (letter, item) ->
                val details = "${Formatter.formatShortFileSize(context, item.size)} · " +
                    (if (item.pixels > 0) "${item.pixels / 10_000 / 100.0} MP · " else "") +
                    (if (item.date > 0) DateFormat.getMediumDateFormat(context).format(item.date) + " · " else "") + item.album
                Text("$letter: ${item.name}", style = MaterialTheme.typography.bodyMedium)
                Text(details, style = MaterialTheme.typography.bodySmall)
                if (item.trashable) CheckRow("Marcar $letter para la papelera", item.uri in marked) { Scanner.toggle(item.uri) }
            }
            Text(label(relation.verdict.category) + ": " + relation.verdict.reasons.first(), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { Scanner.ignore(context, relation.a, relation.b); onBack() }) { Text("No son duplicados") }
        }
    }
}
