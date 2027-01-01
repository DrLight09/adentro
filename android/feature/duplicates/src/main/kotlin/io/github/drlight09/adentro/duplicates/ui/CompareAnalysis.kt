package io.github.drlight09.adentro.duplicates.ui

import io.github.drlight09.adentro.ui.cachedState
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un dato: el texto y, si sirve para decidir cuál es mejor, su número (más es mejor). */
private class Fact(val text: String, val score: Double? = null)

private fun metadata(context: Context, item: Item): Map<String, Fact> {
    val out = linkedMapOf<String, Fact>()
    out["Peso"] = Fact(Formatter.formatShortFileSize(context, item.size))
    out["Formato"] = Fact(item.mime)
    val meta = MediaMetadataRetriever()
    runCatching {
        meta.setDataSource(context, item.uri)
        fun text(key: Int) = meta.extractMetadata(key)
        if (item.isVideo) {
            val w = text(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = text(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val turned = text(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) in setOf("90", "270")
            out["Resolución"] = Fact(if (turned) "$h × $w" else "$w × $h", w.toDouble() * h)
            val ms = text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            out["Duración"] = Fact("%.2f s".format(ms / 1000.0))
            val frames = text(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toDoubleOrNull()
            if (frames != null && ms > 0) (frames * 1000 / ms).let { out["Cuadros/s"] = Fact("%.2f".format(it), it.roundToInt().toDouble()) }
            text(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toDoubleOrNull()?.let { out["Bitrate total"] = Fact("%.1f Mbps".format(it / 1e6), it) }
        } else {
            out["Resolución"] = Fact("%.1f MP".format(item.pixels / 1e6), item.pixels.toDouble())
        }
        text(MediaMetadataRetriever.METADATA_KEY_DATE)?.let { out["Fecha grabada"] = Fact(it) }
        text(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.let { out["Ubicación"] = Fact(it) }
    }
    meta.release()
    if (item.isVideo) runCatching {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, item.uri, null)
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    out["Códec de video"] = Fact(mime.removePrefix("video/"))
                    if (f.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                        val t = f.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                        out["Color"] = Fact(if (t == MediaFormat.COLOR_TRANSFER_HLG || t == MediaFormat.COLOR_TRANSFER_ST2084) "HDR" else "SDR")
                    }
                } else if (mime.startsWith("audio/")) {
                    val channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    out["Audio"] = Fact("${mime.removePrefix("audio/")}, ${f.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz, $channels canales", channels.toDouble())
                }
            }
        } finally {
            extractor.release()
        }
    }
    return out
}

/** Cuadro en [ms] (o la imagen), con el lado largo en [side] como mucho. */
internal fun still(context: Context, item: Item, meta: MediaMetadataRetriever, ms: Long, side: Int): Bitmap? =
    if (item.isVideo) meta.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, side, side)
    else ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val k = minOf(1f, side.toFloat() / maxOf(info.size.width, info.size.height))
        d.setTargetSize(maxOf(1, (info.size.width * k).toInt()), maxOf(1, (info.size.height * k).toInt()))
    }

/** Luminancia sin los bordes negros, llevada a [w]×[h] para comparar archivos de distinto tamaño. */
internal fun gray(source: Bitmap, w: Int, h: Int): FloatArray {
    fun dark(c: Int) = (c shr 16 and 255) + (c shr 8 and 255) + (c and 255) < 48
    var left = 0
    var right = source.width - 1
    var top = 0
    var bottom = source.height - 1
    fun column(x: Int) = (0 until source.height step 8).all { dark(source.getPixel(x, it)) }
    fun row(y: Int) = (0 until source.width step 8).all { dark(source.getPixel(it, y)) }
    while (left < right - 16 && column(left)) left++
    while (right > left + 16 && column(right)) right--
    while (top < bottom - 16 && row(top)) top++
    while (bottom > top + 16 && row(bottom)) bottom--
    val cut = Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
    val pixels = IntArray(w * h)
    Bitmap.createScaledBitmap(cut, w, h, true).getPixels(pixels, 0, w, 0, 0, w, h)
    return FloatArray(w * h) {
        val c = pixels[it]
        0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)
    }
}

/** Detalle fino: varianza del laplaciano. */
private fun detail(g: FloatArray, w: Int, h: Int): Double {
    var sum = 0.0
    var squares = 0.0
    for (y in 1 until h - 1) for (x in 1 until w - 1) {
        val i = y * w + x
        val l = 4.0 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w]
        sum += l
        squares += l * l
    }
    val n = (w - 2) * (h - 2)
    return squares / n - (sum / n) * (sum / n)
}

/** Detalle medio de A y de B en ocho instantes alineados. */
private fun quality(context: Context, a: Item, b: Item, from: Long, to: Long, offset: Long): Pair<Double, Double> {
    val first = MediaMetadataRetriever()
    val second = MediaMetadataRetriever()
    try {
        if (a.isVideo) {
            first.setDataSource(context, a.uri)
            second.setDataSource(context, b.uri)
        }
        var sumA = 0.0
        var sumB = 0.0
        val samples = if (a.isVideo) 8 else 1
        repeat(samples) {
            val t = from + (to - from) * (2 * it + 1) / (2 * samples)
            val x = still(context, a, first, t, 1280) ?: error("sin cuadro")
            val y = still(context, b, second, t + offset, 1280) ?: error("sin cuadro")
            // Los dos se miden al tamaño del mayor: el que tiene menos píxeles se ve ampliado, como en pantalla.
            val big = if (x.width.toLong() * x.height >= y.width.toLong() * y.height) x else y
            sumA += detail(gray(x, big.width, big.height), big.width, big.height)
            sumB += detail(gray(y, big.width, big.height), big.width, big.height)
        }
        return sumA / samples to sumB / samples
    } finally {
        first.release()
        second.release()
    }
}

/** Parecido de formas (correlación), que no depende del brillo. */
internal fun likeness(x: FloatArray, y: FloatArray): Double {
    val mx = x.average()
    val my = y.average()
    var top = 0.0
    var sx = 0.0
    var sy = 0.0
    for (i in x.indices) {
        val dx = x[i] - mx
        val dy = y[i] - my
        top += dx * dy
        sx += dx * dx
        sy += dy * dy
    }
    return top / (sqrt(sx * sy) + 1e-9)
}

/** Instante de [other] que más se parece al cuadro [ms] de [one], y cuánto se parece. */
private suspend fun find(context: Context, one: Item, ms: Long, other: Item): Pair<Long, Double> = withContext(Dispatchers.IO) {
    val source = MediaMetadataRetriever()
    val target = MediaMetadataRetriever()
    try {
        source.setDataSource(context, one.uri)
        target.setDataSource(context, other.uri)
        val wanted = gray(still(context, one, source, ms, 160)!!, 32, 32)
        var best = 0L to -1.0
        fun look(from: Long, to: Long, step: Long) {
            var t = maxOf(0L, from)
            while (t <= minOf(to, other.durationMs)) {
                ensureActive()
                still(context, other, target, t, 160)?.let {
                    val score = likeness(wanted, gray(it, 32, 32))
                    if (score > best.second) best = t to score
                }
                t += step
            }
        }
        val step = maxOf(400L, other.durationMs / 250)
        look(0, other.durationMs, step)
        look(best.first - step, best.first + step, 33)
        best
    } finally {
        source.release()
        target.release()
    }
}

/** Fijar el desfase: A queda quieto y se recorre B entero, o se busca solo. */
@Composable
internal fun Align(sync: Sync, a: Item, b: Item) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val at = sync.time + sync.offset
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(status ?: "Para A en el momento que quieras y mueve B hasta que coincida.", style = MaterialTheme.typography.bodySmall)
        Slider(
            value = at.toFloat(),
            valueRange = 0f..maxOf(1f, b.durationMs.toFloat()),
            onValueChange = { sync.showB(it.toLong()) },
            enabled = !busy,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf("−1 s" to -1000L, "−1 c" to -33L, "+1 c" to 33L, "+1 s" to 1000L).forEach { (label, by) ->
                TextButton(onClick = { sync.showB(sync.time + sync.offset + by) }, enabled = !busy) { Text(label) }
            }
        }
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            busy = true
            sync.pause()
            status = "Buscando el cuadro…"
            scope.launch {
                // Siempre se busca el cuadro del corto dentro del largo.
                val inB = b.durationMs >= a.durationMs
                val t = sync.time
                val bt = t + sync.offset
                runCatching { if (inB) find(context, a, t, b) else find(context, b, bt, a) }.onSuccess { (found, score) ->
                    if (inB) sync.showB(found) else sync.seekFree(found, bt)
                    status = if (score > 0.8) "Encontrado. Ajusta de a un cuadro si hace falta." else "Coincidencia dudosa: revísala a ojo."
                }.onFailure { status = "No pude leer los cuadros." }
                busy = false
            }
        }) { Text("Buscar este cuadro automáticamente") }
    }
}

/** Metadatos de los dos, con lo mejor marcado, y la prueba de detalle. */
@Composable
internal fun Report(a: Item, b: Item, sync: Sync?, colorA: Color, colorB: Color) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val facts by cachedState<Pair<Map<String, Fact>, Map<String, Fact>>>("datos:${a.uri}|${b.uri}", refresh = true) {
        withContext(Dispatchers.IO) { metadata(context, a) to metadata(context, b) }
    }
    var verdict by remember(a.uri, b.uri) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
        busy = true
        verdict = "Midiendo cuadros…"
        val from = sync?.start ?: 0L
        val to = sync?.end ?: 0L
        val offset = sync?.offset ?: 0L
        scope.launch {
            verdict = withContext(Dispatchers.IO) { runCatching { quality(context, a, b, from, to, offset) } }.fold({ (x, y) ->
                val less = ((1 - minOf(x, y) / maxOf(x, y, 1e-9)) * 100).roundToInt()
                if (less < 8) "Detalle prácticamente igual ($less % de diferencia)."
                else "${if (x > y) "A" else "B"} muestra más detalle: el otro tiene un $less % menos."
            }, { "No pude medir estos archivos." })
            busy = false
        }
    }) { Text("¿Cuál tiene más calidad?") }
    verdict?.let {
        Text(it, style = MaterialTheme.typography.titleMedium)
        Text("Es una estimación de lo que se ve; el ruido o un filtro de enfoque también suman detalle. Alinea antes de medir.", style = MaterialTheme.typography.bodySmall)
    }

    val (first, second) = facts ?: return
    Row(Modifier.padding(top = 12.dp)) {
        Text("", Modifier.weight(1f))
        Text("A", Modifier.weight(1.3f), color = colorA)
        Text("B", Modifier.weight(1.3f), color = colorB)
    }
    (first.keys + second.keys).forEach { key ->
        val x = first[key]?.score
        val y = second[key]?.score
        Row(Modifier.padding(vertical = 3.dp)) {
            val small = MaterialTheme.typography.bodySmall
            Text(key, Modifier.weight(1f), style = small)
            Text(first[key]?.text ?: "—", Modifier.weight(1.3f), style = small, color = if (x != null && y != null && x > y) colorA else Color.White)
            Text(second[key]?.text ?: "—", Modifier.weight(1.3f), style = small, color = if (x != null && y != null && y > x) colorB else Color.White)
        }
    }
    Text("A: ${a.name}\nB: ${b.name}", style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = {
        val table = (first.keys + second.keys).joinToString("\n") { "$it: A = ${first[it]?.text ?: "—"} | B = ${second[it]?.text ?: "—"}" }
        val all = listOfNotNull("A: ${a.name}\nB: ${b.name}", table.replace("\n\n", "\n"), verdict).joinToString("\n")
        context.getSystemService(android.content.ClipboardManager::class.java)
            .setPrimaryClip(android.content.ClipData.newPlainText("Comparación", all))
    }) { Text("Copiar datos") }
}
