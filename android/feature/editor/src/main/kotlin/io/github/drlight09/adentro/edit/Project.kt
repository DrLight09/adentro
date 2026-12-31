package io.github.drlight09.adentro.edit

import android.app.Application
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.common.Effect
import androidx.media3.effect.Crop
import io.github.drlight09.adentro.editor.BLACK
import io.github.drlight09.adentro.editor.OriginalView
import io.github.drlight09.adentro.editor.Size
import io.github.drlight09.adentro.editor.outputSize
import io.github.drlight09.adentro.editor.visible
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import io.github.drlight09.adentro.editor.Timeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SourceInfo(val uri: Uri, val name: String, val durationMs: Long, val width: Int, val height: Int, val fps: Double, val bitrate: Long,
    /** Formatos de las pistas, para saber si se pueden copiar sin recodificar. */
    val videoMime: String? = null, val audioMime: String? = null,
    /** Todo lo que debe coincidir para unir pistas sin recodificar. */
    val videoKey: String? = null, val audioKey: String? = null, val hdr: Int = 0) {
    val size get() = Size(width, height)
}

data class ProjectState(
    val sources: List<SourceInfo> = emptyList(),
    val timeline: Timeline = Timeline(),
    val undo: List<Timeline> = emptyList(),
    val redo: List<Timeline> = emptyList(),
    val selected: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
)

const val AUDIO_BITRATE = 128_000L

private fun isStill(uri: Uri) = uri.scheme == "file" && uri.path.orEmpty().endsWith(".png")

internal val SourceInfo.still get() = isStill(uri)

private class Tracks(val videoMime: String? = null, val audioMime: String? = null, val videoKey: String? = null,
    val audioKey: String? = null, val hdr: Int = 0)

/** La primera pista de video y la primera de audio. */
private fun tracks(context: Context, uri: Uri): Tracks = runCatching {
    val extractor = android.media.MediaExtractor()
    try {
        extractor.setDataSource(context, uri, null)
        val formats = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
        fun first(kind: String) = formats.firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith(kind) == true }
        fun android.media.MediaFormat.key(vararg numbers: String) = buildString {
            append(getString(android.media.MediaFormat.KEY_MIME))
            numbers.forEach { append('|').append(if (containsKey(it)) getInteger(it) else 0) }
            // Cabeceras del códec (SPS, PPS…): sin ellas no se da por compatible.
            listOf("csd-0", "csd-1").forEach { name ->
                getByteBuffer(name)?.duplicate()?.let { b -> append('|'); while (b.hasRemaining()) append(b.get().toInt()).append(',') }
            }
        }.takeIf { containsKey("csd-0") }
        val video = first("video/")
        val audio = first("audio/")
        val transfer = video?.takeIf { it.containsKey(android.media.MediaFormat.KEY_COLOR_TRANSFER) }
            ?.getInteger(android.media.MediaFormat.KEY_COLOR_TRANSFER)
        Tracks(
            video?.getString(android.media.MediaFormat.KEY_MIME), audio?.getString(android.media.MediaFormat.KEY_MIME),
            video?.key("width", "height", "rotation-degrees"), audio?.key("sample-rate", "channel-count"),
            transfer?.takeIf { it == android.media.MediaFormat.COLOR_TRANSFER_ST2084 || it == android.media.MediaFormat.COLOR_TRANSFER_HLG } ?: 0,
        )
    } finally {
        extractor.release()
    }
}.getOrDefault(Tracks())

internal fun probe(context: Context, uri: Uri): SourceInfo {
    if (isStill(uri)) {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(uri.path, bounds)
        check(bounds.outWidth > 0) { "Falta una imagen congelada" }
        return SourceInfo(uri, "congelado", 0, bounds.outWidth, bounds.outHeight, 30.0, 0)
    }
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "video"
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        fun number(key: Int) = retriever.extractMetadata(key)?.toLongOrNull() ?: 0L
        val duration = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
        check(duration > 0) { "No pude leer la duración" }
        var width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
        var height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
        val rotation = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
        if (rotation == 90L || rotation == 270L) width = height.also { height = width }
        val frames = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
        val fps = if (frames > 0) frames * 1000.0 / duration else 30.0
        val tracks = tracks(context, uri)
        // La salida recodificada es H.264, que necesita más datos que HEVC, VP9 o AV1 para verse igual.
        val factor = if (tracks.videoMime in setOf("video/hevc", "video/av01", "video/x-vnd.on2.vp9")) 1.5 else 1.0
        return SourceInfo(uri, name, duration, width, height, fps, run {
            // Sin dato de bitrate se calcula con el peso del archivo, para no exportar muy comprimido.
            val total = number(MediaMetadataRetriever.METADATA_KEY_BITRATE).takeIf { it > 0 }
                ?: runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize * 8000 / duration } }.getOrNull()?.takeIf { it > 0 }
                ?: (width.toLong() * height * 4)
            (maxOf(500_000L, total - AUDIO_BITRATE) * factor).toLong()
        }, tracks.videoMime, tracks.audioMime, tracks.videoKey, tracks.audioKey, tracks.hdr)
    } finally {
        retriever.release()
    }
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val mutable = MutableStateFlow(ProjectState())
    val state = mutable.asStateFlow()

    private var drafts: Drafts? = null

    private var saving: Job? = null

    /** Retoma el borrador de este video, si lo hay, y desde ahí guarda cada cambio. */
    fun open(uri: Uri, project: String) {
        if (drafts != null) {
            if (!Drafts.removed.remove(project)) return
            // Se borró desde Proyectos: se empieza de cero.
            saving?.cancel()
            mutable.value = ProjectState()
        }
        val store = Drafts(getApplication(), project).also { drafts = it }
        mutable.update { it.copy(loading = true) }
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) {
                runCatching {
                    store.read()?.let { saved ->
                        val sources = saved.uris.map { probe(getApplication(), it) }
                        check(sources.map { it.durationMs } == saved.durations) { "Los videos cambiaron" }
                        saved.state.copy(sources = sources)
                    }
                }
            }
            val state = restored.getOrNull()
            if (state != null) mutable.value = state
            else {
                if (restored.isFailure) store.backup() // que una edición nueva no pise el borrador que no abrió
                add(uri)
                if (restored.isFailure) mutable.update { it.copy(error = "No pude recuperar el borrador.") }
            }
            saving = autosave(store)
        }
    }

    private fun autosave(store: Drafts) = viewModelScope.launch {
        mutable.collectLatest { state ->
            // Sin cambios no hay borrador.
            if (state.loading || (state.undo.isEmpty() && state.redo.isEmpty())) return@collectLatest
            delay(400)
            withContext(Dispatchers.IO) { runCatching { store.write(state) } }
                .onFailure { mutable.update { it.copy(error = "No se pudo guardar el borrador.") } }
        }
    }

    /** Añade un video al final (unir). */
    fun add(uri: Uri) {
        mutable.update { it.copy(loading = true, error = null) }
        // Para poder reabrir el borrador; no todos los orígenes lo permiten.
        runCatching {
            getApplication<Application>().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { probe(getApplication(), uri) } }
            mutable.update { state ->
                result.fold(
                    onSuccess = { info ->
                        val timeline = state.timeline.append(state.sources.size, info.durationMs)
                        state.copy(
                            sources = state.sources + info,
                            timeline = timeline,
                            undo = if (state.timeline.clips.isEmpty()) emptyList() else state.undo + state.timeline,
                            redo = emptyList(),
                            selected = 0,
                            loading = false,
                        )
                    },
                    onFailure = { state.copy(loading = false, error = "No pude abrir el video: ${it.message}") },
                )
            }
        }
    }

    /** Guarda el cuadro que está en [ms], a resolución completa, y lo inserta como bloque. */
    fun freeze(ms: Long) {
        val now = mutable.value
        if (now.loading) return
        val (index, at) = now.timeline.locate(ms) ?: return
        val clip = now.timeline.clips[index]
        if (clip.holdMs > 0) return
        val source = now.sources[clip.source]
        mutable.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(getApplication(), source.uri)
                        val last = (source.durationMs - 1000 / source.fps).toLong().coerceAtLeast(0)
                        val bitmap = checkNotNull(retriever.getFrameAtTime(at.coerceAtMost(last) * 1000, MediaMetadataRetriever.OPTION_CLOSEST))
                        val folder = java.io.File(getApplication<Application>().filesDir, "congelados").apply { mkdirs() }
                        val file = java.io.File(folder, "${java.util.UUID.randomUUID()}.png")
                        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                        probe(getApplication(), Uri.fromFile(file)).copy(bitrate = source.bitrate)
                    } finally {
                        retriever.release()
                    }
                }
            }
            mutable.update { state ->
                val still = result.getOrNull()
                if (still == null) state.copy(loading = false, error = "No pude congelar el fotograma.")
                else {
                    val next = state.timeline.freeze(ms, state.sources.size)
                    state.copy(sources = state.sources + still, timeline = next, undo = state.undo + state.timeline,
                        redo = emptyList(), selected = next.nextId - 1, loading = false)
                }
            }
        }
    }

    /** Guarda ya, aunque no haya cambios, para que aparezca en Proyectos. */
    fun keep(): Boolean {
        val store = drafts ?: return false
        saving?.cancel()
        val ok = runCatching { store.write(mutable.value) }.isSuccess
        if (!ok) mutable.update { it.copy(error = "No se pudo guardar el proyecto.") }
        saving = autosave(store)
        return ok
    }

    fun discard() {
        saving?.cancel()
        // Las imágenes congeladas son solo de este proyecto. Si se está exportando, pueden estar en uso.
        if (!Exporter.state.value.running) mutable.value.sources.filter { it.still }.forEach { it.uri.path?.let { p -> java.io.File(p).delete() } }
        drafts?.discard()
    }

    fun select(id: Int) = mutable.update { it.copy(selected = id) }

    fun edit(change: (Timeline) -> Timeline) = mutable.update { state ->
        val next = change(state.timeline)
        if (next == state.timeline) state
        else state.copy(
            timeline = next, undo = state.undo + state.timeline, redo = emptyList(),
            selected = if (next.clips.any { it.id == state.selected }) state.selected else 0,
        )
    }

    /** Cambio en vivo mientras se arrastra: no entra en el historial hasta [commit]. */
    fun preview(timeline: Timeline) = mutable.update { it.copy(timeline = timeline) }

    fun commit(before: Timeline) = mutable.update {
        if (it.timeline == before) it else it.copy(undo = it.undo + before, redo = emptyList())
    }

    fun undo() = mutable.update { s ->
        if (s.undo.isEmpty()) s else s.copy(timeline = s.undo.last(), undo = s.undo.dropLast(1), redo = s.redo + s.timeline)
    }

    fun redo() = mutable.update { s ->
        if (s.redo.isEmpty()) s else s.copy(timeline = s.redo.last(), redo = s.redo.dropLast(1), undo = s.undo + s.timeline)
    }
}

/**
 * Exportación: todos los bloques van a un mismo lienzo, con bordes negros donde no coinciden. No recibe
 * ningún ajuste de la vista.
 */
fun composition(sources: List<SourceInfo>, timeline: Timeline, side: Int = 0, grow: Float = 0f, keepHdr: Boolean = false,
    /** Cuadro que acepta el codificador: lo que sobre son bordes y la imagen no se reescala. */ frameSize: Size? = null): Composition {
    val size = timeline.outputSize(side, grow) { sources[it.source].size }
    val padding = frameSize?.takeIf { it != size }?.let { ColorBorders(it.width, it.height, BLACK, size.width, size.height) }
    return build(sources, timeline, keepHdr = keepHdr) { _, w, h -> listOfNotNull(toCanvas(w, h, size, timeline.format.fill), padding) }
}

/** Sin efectos de video, para que Media3 copie la imagen. [joinSound]: unir también el sonido sin recodificar. */
internal fun untouchedPicture(sources: List<SourceInfo>, timeline: Timeline, joinSound: Boolean = false): Composition =
    build(sources, timeline, keepPicture = true, joinSound = joinSound) { _, _, _ -> emptyList() }

/**
 * Vista previa. Con [original] cada bloque se dibuja a su tamaño sobre el fondo del editor ([paper]) y la
 * lona no se aplica. Sin él, se ve como saldrá, salvo el color de los [borders].
 */
internal fun previewComposition(
    sources: List<SourceInfo>, timeline: Timeline, canvas: Size, original: OriginalView?,
    borders: Int, paper: Int, proxies: Map<Uri, Uri>,
): Composition = build(sources, timeline, proxies) { source, w, h ->
    val proxied = source.uri in proxies
    val fill = original == null && timeline.format.fill
    val inner = original?.size(w to h)
    listOfNotNull(when {
        inner != null && inner != canvas ->
            ColorBorders(canvas.width, canvas.height, paper, inner.width, inner.height)
        // Media3 solo pone bordes negros: para otro color se dibuja aquí.
        original == null && !fill && borders != BLACK && kotlin.math.abs(w / h - canvas.width.toFloat() / canvas.height) > 0.005f ->
            ColorBorders(canvas.width, canvas.height, borders)
        else -> toCanvas(w, h, canvas, fill, proxied)
    })
}

private fun toCanvas(w: Float, h: Float, size: Size, fill: Boolean, always: Boolean = false): Effect? =
    if (!always && w.toInt() == size.width && h.toInt() == size.height) null
    else Presentation.createForWidthAndHeight(
        size.width, size.height,
        if (fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT,
    )

/**
 * Lo común a las dos: cortes, velocidad, sonido, giro y encuadre. [frame] decide cómo se presenta cada
 * bloque a partir de sus píxeles visibles.
 */
private fun build(
    sources: List<SourceInfo>, timeline: Timeline, proxies: Map<Uri, Uri> = emptyMap(), keepPicture: Boolean = false,
    keepHdr: Boolean = false, joinSound: Boolean = false,
    frame: (SourceInfo, Float, Float) -> List<Effect>,
): Composition {
    val items = timeline.clips.map { clip ->
        val source = sources[clip.source]
        val media = if (clip.holdMs > 0) MediaItem.Builder()
            .setUri(source.uri).setMimeType(androidx.media3.common.MimeTypes.IMAGE_PNG).setImageDurationMs(clip.holdMs).build()
        else if (keepPicture && clip.startMs == 0L && clip.endMs == source.durationMs) MediaItem.fromUri(source.uri) // entero, sin marcar recorte
        else MediaItem.Builder()
            .setUri(proxies[source.uri] ?: source.uri) // al exportar no hay copias ligeras
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startMs)
                    .setEndPositionMs(clip.endMs)
                    .build(),
            )
            .build()
        val edited = EditedMediaItem.Builder(media)
            .setDurationUs((if (clip.holdMs > 0) clip.holdMs else source.durationMs) * 1000)
            .setRemoveAudio(clip.muted)
        if (clip.holdMs > 0) edited.setFrameRate(30)
        if (clip.speed != 1f) {
            val provider = object : SpeedProvider {
                override fun getSpeed(timeUs: Long) = clip.speed
                override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
            }
            // Se conserva el tono de la voz, igual al ver y al exportar.
            edited.setSpeed(SpeedParameters(provider, true))
        }
        // Mismo orden que se ve en pantalla: girar, voltear, encuadrar y llevar a la lona.
        val video = mutableListOf<Effect>()
        if (clip.rotation != 0) video += ScaleAndRotateTransformation.Builder()
            .setRotationDegrees(-clip.rotation.toFloat()).build() // Media3 gira en sentido antihorario
        if (clip.mirror) video += ScaleAndRotateTransformation.Builder().setScale(-1f, 1f).build()
        clip.crop?.let { // Media3 usa -1..1 con Y hacia arriba
            video += Crop(2 * it.x - 1, minOf(1f, 2 * (it.x + it.w) - 1), maxOf(-1f, 1 - 2 * (it.y + it.h)), 1 - 2 * it.y)
        }
        if (!keepPicture) clip.visible(source.size).let { (w, h) -> video += frame(source, w, h) }
        val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
        if (clip.volume != 100) audio += androidx.media3.common.audio.ChannelMixingAudioProcessor().apply {
            // Hasta 8 canales: con solo mono y estéreo, un video 5.1 fallaba al cambiar el volumen.
            for (n in 1..8) putChannelMixingMatrix(androidx.media3.common.audio.ChannelMixingMatrix(
                n, n, FloatArray(n * n) { if (it % (n + 1) == 0) clip.volume / 100f else 0f }))
        }
        val restore = if ((proxies[source.uri] ?: source.uri) == source.uri) null else androidx.media3.effect.Presentation.createForWidthAndHeight(
            source.width, source.height, androidx.media3.effect.Presentation.LAYOUT_STRETCH_TO_FIT)
        edited.setEffects(Effects(audio, listOfNotNull(restore) + video))
        edited.build()
    }
    val sequence = if (keepPicture && timeline.clips.all { it.muted }) EditedMediaItemSequence.withVideoFrom(items)
    else EditedMediaItemSequence.withAudioAndVideoFrom(items)
    val result = Composition.Builder(sequence)
    // Convertir HDR obliga a recodificar: si la imagen se copia, se deja como está.
    if (!keepPicture && !keepHdr) result.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
    if (keepPicture && items.size > 1) result.setTransmuxVideo(true).setTransmuxAudio(joinSound)
    return result.build()
}
