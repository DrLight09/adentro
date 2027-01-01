package io.github.drlight09.adentro.duplicates.ui

import androidx.lifecycle.compose.LifecycleStartEffect
import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dónde empieza [short] dentro de [long] (ms) y cuánto se parecen, probando varios cuadros a la vez. */
private suspend fun locate(context: Context, short: Item, long: Item, progress: (Float) -> Unit): Pair<Long, Double> =
    withContext(Dispatchers.IO) {
        val from = MediaMetadataRetriever()
        val into = MediaMetadataRetriever()
        try {
            from.setDataSource(context, short.uri)
            into.setDataSource(context, long.uri)
            fun frame(item: Item, meta: MediaMetadataRetriever, ms: Long) =
                still(context, item, meta, ms, 160)?.let { gray(it, 32, 32) }
            // Los cuadros con más contraste: uno negro o liso se parece a cualquiera.
            val samples = (1..12).mapNotNull { i ->
                val t = short.durationMs * i / 13
                frame(short, from, t)?.let { t to it }
            }.sortedByDescending { (_, g) -> val m = g.average(); g.sumOf { (it - m) * (it - m) } }.take(5)
            check(samples.isNotEmpty())
            val (keyAt, key) = samples.first()
            val last = maxOf(0L, long.durationMs - short.durationMs)
            val step = maxOf(500L, last / 900)
            val found = ArrayList<Pair<Long, Double>>()
            var start = 0L
            while (start <= last) {
                ensureActive()
                frame(long, into, start + keyAt)?.let { found.add(start to likeness(key, it)) }
                progress(if (last > 0) start.toFloat() / last else 1f)
                start += step
            }
            // Los mejores candidatos, separados entre sí.
            val candidates = ArrayList<Long>()
            for ((t, _) in found.sortedByDescending { it.second }) {
                if (candidates.none { abs(it - t) < step * 3 }) candidates.add(t)
                if (candidates.size == 8) break
            }
            suspend fun score(at: Long): Double {
                ensureActive()
                return samples.map { (t, g) -> frame(long, into, at + t)?.let { likeness(g, it) } ?: 0.0 }.average()
            }
            var best = 0L to -1.0
            suspend fun sweep(center: Long, radius: Long, by: Long) {
                var t = center - radius
                while (t <= center + radius) {
                    val at = t.coerceIn(0L, last)
                    val s = score(at)
                    if (s > best.second) best = at to s
                    t += by
                }
            }
            for (c in candidates) sweep(c, step / 2, maxOf(100L, step / 5))
            sweep(best.first, 100L, 33L)
            best
        } finally {
            from.release()
            into.release()
        }
    }

/** Busca el video corto dentro del largo y deja el desfase puesto. */
@Composable
internal fun AutoDetect(sync: Sync, a: Item, b: Item) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var done by rememberSaveable(a.uri.toString(), b.uri.toString()) { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf<String?>(null) }

    fun detect() {
        sync.pause()
        progress = 0f
        status = "Buscando el video corto dentro del largo…"
        job = scope.launch {
            val aShort = a.durationMs <= b.durationMs
            runCatching { locate(context, if (aShort) a else b, if (aShort) b else a) { progress = it } }
                .onSuccess { (at, score) ->
                    done = true
                    if (score > 0.75) {
                        if (aShort) sync.seekFree(0L, at) else sync.seekFree(at, 0L)
                        status = "Encontrado en %d:%02d. Desfase ajustado.".format(at / 60_000, at / 1000 % 60)
                    } else status = "No encontré una coincidencia clara; no cambié el desfase."
                }
                .onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    status = "No pude leer los videos."
                }
            job = null
        }
    }

    LaunchedEffect(a.uri, b.uri) {
        if (!done && sync.offset == 0L && abs(a.durationMs - b.durationMs) > 2000) detect()
    }

    // Es un trabajo pesado: se detiene al salir de la app.
    LifecycleStartEffect(a.uri, b.uri) {
        onStopOrDispose {
            if (job?.isActive == true) {
                job?.cancel()
                job = null
                done = true
                status = "Búsqueda detenida al salir."
            }
        }
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (job?.isActive == true) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { job?.cancel(); job = null; done = true; status = null }) { Text("Cancelar búsqueda") }
        } else TextButton(onClick = { detect() }) { Text("Detectar automáticamente") }
    }
}
