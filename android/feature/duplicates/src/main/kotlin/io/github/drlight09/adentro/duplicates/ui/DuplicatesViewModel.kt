package io.github.drlight09.adentro.duplicates.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.drlight09.adentro.duplicates.Category
import io.github.drlight09.adentro.duplicates.Verdict
import io.github.drlight09.adentro.duplicates.judgeClips
import io.github.drlight09.adentro.duplicates.judgeImages
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

data class Entry(val uri: Uri, val name: String, val size: Long, val mime: String) {
    val kind get() = mime.substringBefore('/')
}

data class PairResult(val a: Entry, val b: Entry, val verdict: Verdict)

data class RunState(
    val running: Boolean = false,
    val step: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val files: Int = 0,
    val results: List<PairResult> = emptyList(),
    val distinct: Int = 0,
    val errors: List<String> = emptyList(),
    val seconds: Long = 0,
)

const val MAX_FILES = 60

class DuplicatesViewModel(application: Application) : AndroidViewModel(application) {
    private val mutable = MutableStateFlow(RunState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    fun cancel() {
        job?.cancel()
        mutable.value = mutable.value.copy(running = false, step = "Cancelado: resultados incompletos")
    }

    fun start(uris: List<Uri>) {
        if (uris.isEmpty()) return
        job?.cancel()
        mutable.value = RunState(running = true, step = "Leyendo archivos")
        job = viewModelScope.launch(Dispatchers.Default) { analyze(uris.take(MAX_FILES), uris.size) }
    }

    private suspend fun analyze(uris: List<Uri>, chosen: Int) {
        val context = getApplication<Application>()
        val running = coroutineContext.job
        val pause = { running.ensureActive() }
        val started = System.currentTimeMillis()
        val errors = ArrayList<String>()
        if (chosen > MAX_FILES) errors += "Elegiste $chosen; en esta prueba solo se analizan $MAX_FILES."

        fun update(change: (RunState) -> RunState) {
            pause()
            mutable.value = change(mutable.value)
        }
        /** Un archivo ilegible se anota y no detiene el resto. */
        fun <T> attempt(what: String, block: () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            errors += "$what: ${e.message ?: e.javaClass.simpleName}"
            null
        }

        val entries = uris.mapNotNull { uri -> attempt(uri.lastPathSegment ?: "archivo") { describe(uri) } }
        val results = ArrayList<PairResult>()

        // 1. Copias idénticas: solo se calcula el hash si hay otro del mismo tamaño.
        val hashes = HashMap<Uri, String>()
        entries.groupBy { it.size }.values.filter { it.size > 1 }.flatten().forEach { entry ->
            update { it.copy(step = "Buscando copias idénticas") }
            attempt(entry.name) { hashes[entry.uri] = sha256(context, entry.uri, pause) }
        }
        val unique = ArrayList<Entry>()
        entries.forEach { entry ->
            val twin = unique.firstOrNull { it.size == entry.size && hashes[it.uri] != null && hashes[it.uri] == hashes[entry.uri] }
            if (twin == null) unique += entry
            else results += PairResult(twin, entry, Verdict(Category.IDENTICAL, listOf("Mismo contenido byte a byte")))
        }

        // 2. El resto, por parejas del mismo tipo.
        val pairs = unique.indices.flatMap { i -> (i + 1 until unique.size).map { unique[i] to unique[it] } }
            .filter { it.first.kind == it.second.kind && it.first.kind in setOf("image", "video") }
        val images = HashMap<Uri, LoadedImage?>()
        val audio = HashMap<Uri, Result<FloatArray?>>()
        val frames = FrameCache()
        var distinct = 0

        fun image(e: Entry) = images.getOrPut(e.uri) { attempt(e.name) { readImage(context, e.uri) } }
        fun sound(e: Entry) = audio.getOrPut(e.uri) { attempt(e.name) { Result.success(readAudio(context, e.uri, pause)) } ?: Result.success(FloatArray(0)) }.getOrNull()

        pairs.forEachIndexed { index, (a, b) ->
            update { it.copy(step = "Comparando ${a.name} y ${b.name}", done = index, total = pairs.size) }
            val verdict = attempt("${a.name} / ${b.name}") {
                if (a.kind == "image") {
                    val x = image(a) ?: return@attempt null
                    val y = image(b) ?: return@attempt null
                    val v = judgeImages(x.still, y.still)
                    if ((x.animated || y.animated) && v.category == Category.SAME_CAPTURE)
                        Verdict(Category.SIMILAR, listOf("Imagen animada: solo se comparó el primer cuadro") + v.reasons)
                    else v
                } else {
                    VideoClip(context, a.uri, sound(a), frames).use { x ->
                        VideoClip(context, b.uri, sound(b), frames).use { y -> judgeClips(x, y, pause) }
                    }
                }
            } ?: return@forEachIndexed
            if (verdict.category == Category.DISTINCT) distinct++ else results += PairResult(a, b, verdict)
            update { it.copy(results = results.sortedBy { r -> r.verdict.category }, distinct = distinct) }
        }
        update {
            it.copy(
                running = false, step = "Terminado", done = pairs.size, total = pairs.size, files = entries.size,
                results = results.sortedBy { r -> r.verdict.category }, distinct = distinct, errors = errors.toList(),
                seconds = (System.currentTimeMillis() - started) / 1000,
            )
        }
    }

    private fun describe(uri: Uri): Entry {
        val resolver = getApplication<Application>().contentResolver
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)!!.use {
            check(it.moveToFirst()) { "Sin datos del archivo" }
            return Entry(uri, it.getString(0) ?: "sin nombre", it.getLong(1), resolver.getType(uri).orEmpty())
        }
    }
}
