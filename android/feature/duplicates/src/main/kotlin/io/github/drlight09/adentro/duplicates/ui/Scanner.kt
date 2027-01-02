package io.github.drlight09.adentro.duplicates.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.LruCache
import android.util.Size
import io.github.drlight09.adentro.duplicates.Category
import io.github.drlight09.adentro.duplicates.Group
import io.github.drlight09.adentro.duplicates.Picture
import io.github.drlight09.adentro.duplicates.Rank
import io.github.drlight09.adentro.duplicates.Signature
import io.github.drlight09.adentro.duplicates.Verdict
import io.github.drlight09.adentro.duplicates.groups
import io.github.drlight09.adentro.duplicates.heard
import io.github.drlight09.adentro.duplicates.judgeVideos
import io.github.drlight09.adentro.duplicates.judgeImages
import io.github.drlight09.adentro.media.Media
import io.github.drlight09.adentro.media.AlbumPrivacy
import io.github.drlight09.adentro.media.concealment
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** [key] identifica el contenido (id, tamaño y fecha). Solo lo de la galería puede ir a la papelera. */
data class Item(
    val uri: Uri,
    val key: String,
    val name: String,
    val size: Long,
    val mime: String,
    val pixels: Long,
    val durationMs: Long,
    val date: Long,
    val album: String,
    val trashable: Boolean,
) {
    val isVideo get() = mime.startsWith("video/")
}

fun Media.toItem() = Item(uri, "$id:$size:$modifiedSeconds", name, size, mimeType, pixels, durationMs, dateMillis, albumName, true)

/** [primary] es falso en las repeticiones que solo existen para agrupar copias idénticas. */
data class Relation(val a: Item, val b: Item, val verdict: Verdict, val primary: Boolean = true)

data class ScanState(
    val running: Boolean = false,
    val step: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val files: Int = 0,
    val relations: List<Relation> = emptyList(),
    val groups: List<Pair<Item, List<Pair<Item, Category>>>> = emptyList(),
    val marked: Set<Uri> = emptySet(),
    /** Lo último enviado a la papelera, para poder deshacer. */
    val trashed: List<Uri> = emptyList(),
    val errors: List<String> = emptyList(),
    /** Datos para el informe: lectura de cada video y lo más cercano a los que quedaron solos. */
    val notes: List<String> = emptyList(),
    val seconds: Long = 0,
)

private fun grouped(relations: List<Relation>): List<Pair<Item, List<Pair<Item, Category>>>> {
    val items = relations.flatMap { listOf(it.a, it.b) }.distinct()
    val index = items.withIndex().associate { it.value.uri to it.index }
    val edges = HashMap<Pair<Int, Int>, Category>()
    relations.forEach {
        val a = index.getValue(it.a.uri)
        val b = index.getValue(it.b.uri)
        edges[a to b] = it.verdict.category
        edges[b to a] = it.verdict.category
    }
    return groups(items.map { Rank(it.pixels, it.size, it.date) }) { a, b -> edges[a to b] }
        .map { group: Group -> items[group.keeper] to group.members.map { items[it.first] to it.second } }
}

/** Vive mientras viva la app, no la pantalla: el análisis sigue al salir de ella. */
object Scanner {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutable = MutableStateFlow(ScanState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var store: Store? = null
    private var watcher: Job? = null
    /** Los archivos del análisis en curso o del último. */
    @Volatile
    private var analyzed: List<Item> = emptyList()

    /** Si se oculta un álbum que entró en el análisis, se descarta: ni resultados, ni informe, ni papelera. */
    private fun watchPrivacy(app: Context) {
        if (watcher != null) return
        watcher = scope.launch {
            AlbumPrivacy.changes(app).collect {
                val concealed = concealment(app)
                if (analyzed.none { concealed(it.uri) }) return@collect
                val old = job
                old?.cancel()
                old?.join()
                if (job !== old) return@collect
                analyzed = emptyList()
                pending = emptyList()
                mutable.value = ScanState()
            }
        }
    }

    /** Archivos pendientes de que Android confirme la papelera. */
    var pending: List<Uri> = emptyList()

    @Synchronized
    private fun store(context: Context) = store ?: Store(File(context.filesDir, "analisis.tsv")).also { store = it }

    fun start(context: Context, source: () -> List<Item>) {
        val app = context.applicationContext
        watchPrivacy(app)
        job?.cancel()
        analyzed = emptyList()
        mutable.value = ScanState(running = true, step = "Leyendo archivos", trashed = mutable.value.trashed)
        job = scope.launch {
            val started = System.currentTimeMillis()
            try {
                analyze(app, source)
                mutable.update { it.copy(running = false, step = "Terminado", seconds = (System.currentTimeMillis() - started) / 1000) }
                val found = mutable.value
                notifyDone(app, "Análisis terminado", "${found.groups.size} grupos y ${found.relations.count { it.primary }} relaciones en ${found.files} archivos")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                mutable.update { it.copy(running = false, step = "El análisis falló", errors = it.errors + (e.message ?: e.javaClass.simpleName)) }
                notifyDone(app, "El análisis falló", "Toca para ver el motivo")
            } finally {
                runCatching { store(app).save() }
            }
        }
        app.startForegroundService(Intent(app, ScanService::class.java))
    }

    fun cancel() {
        job?.cancel()
        mutable.update { if (it.running) it.copy(running = false, step = "Cancelado: resultados incompletos") else it }
    }

    fun toggle(uri: Uri) = mutable.update { it.copy(marked = if (uri in it.marked) it.marked - uri else it.marked + uri) }

    fun mark(uris: List<Uri>) = mutable.update { it.copy(marked = it.marked + uris) }

    fun removed(uris: Set<Uri>) = mutable.update { state ->
        val relations = state.relations.filter { it.a.uri !in uris && it.b.uri !in uris }
        state.copy(relations = relations, groups = grouped(relations), marked = state.marked - uris, trashed = uris.toList())
    }

    fun restored() = mutable.update { it.copy(trashed = emptyList()) }

    /** «No son duplicados»: se recuerda y esa pareja no vuelve a aparecer. */
    fun ignore(context: Context, a: Item, b: Item) {
        val saved = store(context)
        saved.ignored += saved.pair(a.key, b.key)
        mutable.update { state ->
            val relations = state.relations.filterNot { setOf(it.a.uri, it.b.uri) == setOf(a.uri, b.uri) }
            state.copy(relations = relations, groups = grouped(relations), marked = state.marked - a.uri - b.uri)
        }
        scope.launch { runCatching { saved.save() } }
    }

    private suspend fun analyze(context: Context, source: () -> List<Item>) {
        val running = kotlin.coroutines.coroutineContext.job
        val pause = { running.ensureActive() }
        val saved = store(context)
        val errors = ArrayList<String>()
        val relations = ArrayList<Relation>()
        var published = 0L

        fun <T> attempt(what: String, block: () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            synchronized(errors) { if (errors.size < 50) errors += "$what: ${e.message ?: e.javaClass.simpleName}" }
            null
        }

        val lock = Any()
        fun publish(step: String, done: Int, total: Int, force: Boolean = false): Unit = synchronized(lock) {
            pause()
            val now = System.currentTimeMillis()
            if (!force && now - published < 500) return
            published = now
            val copy = relations.toList()
            val found = grouped(copy)
            mutable.update { it.copy(step = step, done = done, total = total, relations = copy, groups = found, errors = errors.toList()) }
        }

        // El más antiguo primero: será el representante de sus copias y el que se proponga conservar.
        val concealed = concealment(context)
        val items = source().filterNot { concealed(it.uri) }.sortedBy { it.date }
        analyzed = items
        mutable.update { it.copy(files = items.size) }

        // 1. Copias idénticas: solo se calcula el hash de los que comparten tamaño.
        val bySize = items.groupBy { it.size }.values.filter { it.size > 1 }.flatten()
        bySize.forEachIndexed { i, item ->
            publish("Buscando copias idénticas", i, bySize.size)
            if (saved.hashes[item.key] == null) attempt(item.name) { saved.hashes[item.key] = sha256(context, item.uri, pause) }
        }
        val classes = items.groupBy { item -> saved.hashes[item.key]?.let { "${item.size}:$it" } ?: item.key }.values.toList()
        val unique = classes.map { it.first() }
        val copies = classes.associateBy { it.first().uri }
        classes.filter { it.size > 1 }.forEach { same ->
            val verdict = Verdict(Category.IDENTICAL, listOf("Mismo contenido byte a byte"))
            for (i in same.indices) for (j in i + 1 until same.size) relations += Relation(same[i], same[j], verdict, primary = i == 0)
        }

        // 2. Filtro barato: decide qué parejas merecen una comparación a fondo.
        val images = unique.filter { it.mime.startsWith("image/") }
        val videos = unique.filter { it.isVideo }
        images.forEachIndexed { i, item ->
            publish("Preparando fotos", i, images.size)
            if (saved.signatures[item.key] == null) attempt(item.name) {
                saved.signatures[item.key] = Signature.of(thumbnail(context, item.uri))
            }
            if (i % 500 == 499) saved.save()
        }
        val candidates = ArrayList<Pair<Item, Item>>()
        images.forEachIndexed { i, a ->
            publish("Buscando candidatas", i, images.size)
            val x = saved.signatures[a.key] ?: return@forEachIndexed
            for (j in i + 1 until images.size) {
                val y = saved.signatures[images[j].key] ?: continue
                if (x.near(y)) candidates += a to images[j]
            }
        }
        // Videos: una huella de todo el archivo; después se comparan todas las parejas.
        // Primero el sonido y la duración de cada video (dos a la vez); los cuadros, después y a demanda.
        val notes = ArrayList<String>()
        val opened = java.util.concurrent.ConcurrentHashMap<String, PhoneVideo>()
        val finished = java.util.concurrent.atomic.AtomicInteger()
        val reading = System.currentTimeMillis()
        publish("Escuchando ${videos.size} videos", 0, videos.size, force = true)
        coroutineScope {
            val gate = Semaphore(2)
            videos.map { item ->
                async {
                    gate.withPermit {
                        val began = System.currentTimeMillis()
                        attempt(item.name) {
                            val video = PhoneVideo(context, item.uri, item.key, pause)
                            video.save()
                            opened[item.key] = video
                            val time = if (video.fromCache) "ya leído" else "sonido leído en ${(System.currentTimeMillis() - began) / 1000} s"
                            synchronized(notes) {
                                notes += "${item.name}: ${video.durationMs / 1000} s, ${heard(video.audio)}, ${video.info}, $time"
                            }
                        }
                        publish("Escuchando videos", finished.incrementAndGet(), videos.size)
                    }
                }
            }.awaitAll()
        }
        if (videos.isNotEmpty()) notes += "Sonido: ${(System.currentTimeMillis() - reading) / 1000} s"
        val closest = HashMap<Uri, Pair<Float, String>>()
        val comparing = System.currentTimeMillis()
        for (i in videos.indices) for (j in i + 1 until videos.size) candidates += videos[i] to videos[j]

        // 3. Comparación a fondo, reutilizando lo ya decidido.
        val decoded = object : LruCache<Uri, LoadedImage>(96 * 1024) {
            override fun sizeOf(key: Uri, value: LoadedImage) = value.still.picture.w * value.still.picture.h * 12 / 1024
        }
        fun image(item: Item) = decoded.get(item.uri) ?: readImage(context, item.uri).also { decoded.put(item.uri, it) }
        fun video(item: Item) = opened[item.key] ?: error("No se pudo leer")

        candidates.forEachIndexed { index, (first, second) ->
            // Orden fijo: el desfase guardado es «segundo menos primero».
            val a = if (first.key <= second.key) first else second
            val b = if (first.key <= second.key) second else first
            publish("Comparando ${a.name}", index, candidates.size)
            val key = saved.pair(a.key, b.key)
            if (key in saved.ignored) return@forEachIndexed
            val verdict = saved.verdicts[key] ?: attempt("${a.name} / ${b.name}") {
                if (!a.isVideo) {
                    val x = image(a)
                    val y = image(b)
                    val v = judgeImages(x.still, y.still)
                    if ((x.animated || y.animated) && v.category == Category.SAME_CAPTURE)
                        Verdict(Category.SIMILAR, listOf("Imagen animada: solo se comparó el primer cuadro") + v.reasons)
                    else v
                } else {
                    val x = video(a)
                    val y = video(b)
                    try {
                        judgeVideos(x, y, pause)
                    } finally {
                        listOf(x, y).forEach { it.close(); it.save() }
                    }
                }
            }?.also { saved.verdicts[key] = it }
            if (index % 100 == 99) saved.save()
            if (verdict != null && a.isVideo) for ((mine, other) in listOf(a to b, b to a)) {
                if (verdict.score >= (closest[mine.uri]?.first ?: -1f)) {
                    closest[mine.uri] = verdict.score to "${other.name}: ${verdict.reasons.joinToString(" · ")}"
                }
            }
            if (verdict == null || verdict.category == Category.DISTINCT) return@forEachIndexed
            copies.getValue(a.uri).forEach { x ->
                copies.getValue(b.uri).forEach { y -> relations += Relation(x, y, verdict, primary = x == a && y == b) }
            }
        }
        videos.forEach { item -> opened[item.key]?.let { notes += "${item.name}: ${it.summary()}" } }
        notes += "Cuadros y comparación: ${(System.currentTimeMillis() - comparing) / 1000} s"
        val related = relations.flatMap { listOf(it.a.uri, it.b.uri) }.toSet()
        videos.filter { it.uri !in related }.forEach { item ->
            notes += "SIN PAREJA ${item.name}. Lo más cercano → ${closest[item.uri]?.second ?: "nada comparable"}"
        }
        mutable.update { it.copy(notes = notes.toList()) }
        publish("Terminando", candidates.size, candidates.size, force = true)
    }

    private fun thumbnail(context: Context, uri: Uri): Picture = runCatching {
        picture(context.contentResolver.loadThumbnail(uri, Size(128, 128), null).let { bitmap ->
            if (bitmap.config == android.graphics.Bitmap.Config.HARDWARE) bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else bitmap
        })
    }.getOrElse { readImage(context, uri).still.picture.fit(128) }

    /** Archivos elegidos a mano: se analizan, pero no se pueden borrar desde aquí. */
    fun picked(context: Context, uris: List<Uri>): List<Item> = uris.mapNotNull { uri ->
        val resolver = context.contentResolver
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)!!.use {
                it.moveToFirst()
                val name = it.getString(0) ?: "sin nombre"
                val size = it.getLong(1)
                val mime = resolver.getType(uri).orEmpty()
                var duration = 0L
                if (mime.startsWith("video/")) android.media.MediaMetadataRetriever().let { r ->
                    try {
                        r.setDataSource(context, uri)
                        duration = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    } finally {
                        r.release()
                    }
                }
                Item(uri, "$uri:$size", name, size, mime, 0, duration, 0, "Elegidos", false)
            }
        }.getOrNull()
    }
}
