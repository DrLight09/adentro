package io.github.drlight09.adentro.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.editor.outputSize
import io.github.drlight09.adentro.editor.visible
import io.github.drlight09.adentro.editor.Borders
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.Composition
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.Dp
import io.github.drlight09.adentro.editor.PreviewGate
import io.github.drlight09.adentro.editor.PreCutMode
import io.github.drlight09.adentro.editor.arrange
import io.github.drlight09.adentro.editor.precut
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.delay

private fun time(ms: Long) = String.format(Locale.ROOT, "%d:%05.2f", ms / 60_000, (ms % 60_000) / 1000.0)

/** Arrastre de un borde en curso: se calcula siempre desde el proyecto de partida. */
private data class Trim(val base: Timeline, val id: Int, val atStart: Boolean, val position: Long)

private val speeds = listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 4f)

/** Prueba técnica del editor: la vista previa usa CompositionPlayer y la exportación, Transformer. */
@Composable
fun EditorScreen(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    val model: EditorViewModel = viewModel(key = uri.toString())
    val state by model.state.collectAsStateWithLifecycle()
    val export by Exporter.state.collectAsStateWithLifecycle()
    LaunchedEffect(uri) { model.open(uri) }
    BackHandler(onBack = onClose)

    var position by rememberSaveable(uri.toString()) { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var dragging by remember { mutableStateOf(false) }

    val player = remember {
        CompositionPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true,
            )
            .build()
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                failure = "La vista previa falló: ${error.errorCodeName}"
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleStartEffect(player) {
        onStopOrDispose { player.pause() }
    }

    val preview = remember(player) {
        PreviewGate<Composition>(
            onLoad = { content, ms -> player.setComposition(content, ms); player.prepare() },
            onSeek = player::seekTo,
            onPlay = player::play,
        )
    }

    var trim by remember { mutableStateOf<Trim?>(null) }
    var preCut by remember { mutableStateOf<PreCutDraft?>(null) }
    var ordering by remember { mutableStateOf(false) }
    val frames = remember { Frames() }
    DisposableEffect(frames) { onDispose { frames.close() } }

    val timeline = state.timeline
    val duration = timeline.durationMs
    // Mientras se arrastra un borde no se rehace la vista previa en cada paso.
    LaunchedEffect(timeline, trim == null) {
        if (trim != null || timeline.clips.isEmpty()) return@LaunchedEffect
        position = position.coerceIn(0, maxOf(0, duration - 1))
        try {
            failure = null
            preview.load(composition(state.sources, timeline), position)
        } catch (e: Exception) {
            failure = "La vista previa no admite este proyecto: ${e.message}"
        }
    }
    LaunchedEffect(playing) {
        while (playing) {
            if (!dragging) position = player.currentPosition
            delay(40)
        }
    }

    // Una sola búsqueda en curso y siempre hacia la última posición pedida: no se acumulan.
    val seeks = remember { Channel<Long>(Channel.CONFLATED) }
    LaunchedEffect(player) {
        for (ms in seeks) {
            preview.seek(ms)
            withTimeoutOrNull(500) { do delay(8) while (player.playbackState == Player.STATE_BUFFERING) }
        }
    }
    LaunchedEffect(state.sources) { state.sources.forEach { frames.prepare(context, it.uri, it.durationMs) } }

    fun seek(ms: Long) {
        position = ms.coerceIn(0, model.state.value.timeline.durationMs)
        seeks.trySend(position)
    }

    fun frame(direction: Int) {
        val index = timeline.locate(position)?.first ?: return
        player.pause()
        seek(timeline.step(position, direction, state.sources[timeline.clips[index].source].fps))
    }

    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.add(it) }
    var panel by remember { mutableStateOf<String?>(null) }
    var full by rememberSaveable { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<Int?>(null) }
    var exporting by remember { mutableStateOf(false) }
    fun toggle(name: String) { panel = if (panel == name) null else name }
    // Sin selección, las herramientas actúan sobre el bloque que está bajo el cursor.
    val clip = timeline.clips.firstOrNull { it.id == state.selected }
        ?: timeline.locate(position)?.let { timeline.clips[it.first] }
    fun togglePlay() {
        if (playing) player.pause() else {
            if (position >= duration - 100) seek(0)
            preview.play()
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(surface = Color(0xFF262626))) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
            val video: @Composable (Modifier) -> Unit = { area ->
                Box(area, contentAlignment = Alignment.Center) {
                val output = if (timeline.clips.isEmpty()) null else timeline.outputSize { state.sources[it.source].size }
                val ratio = if (output == null || output.height == 0) 0f else output.width.toFloat() / output.height
                PreviewSurface(player, ratio, { if (!playing) seeks.trySend(position) }, Modifier.fillMaxSize())
                val active = trim
                val edited = active?.let { t -> timeline.clips.firstOrNull { it.id == t.id } }
                if (active != null && edited != null) {
                    val at = if (active.atStart) edited.startMs else maxOf(edited.startMs, edited.endMs - 1)
                    ExactFrame(frames, state.sources[edited.source].uri, at, edited.rotation, edited.mirror)
                    Text("${if (active.atStart) "Empieza" else "Termina"} en ${time(if (active.atStart) edited.startMs else edited.endMs)}")
                }
                preCut?.let { draft ->
                    timeline.clips.firstOrNull { it.id == draft.id }?.let { target ->
                        val source = state.sources[target.source]
                        ExactFrame(frames, source.uri, draft.shown(1000.0 / source.fps), target.rotation, target.mirror)
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    (failure ?: state.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (export.running) LinearProgressIndicator(progress = { export.percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
            }
            val dock: @Composable (Dp) -> Unit = dock@{ panelMax ->
                // El corte previo ocupa todo el bloque inferior; la vista previa toma lo que sobre.
                if (ordering && timeline.clips.isNotEmpty()) {
                    OrderSheet(
                        timeline, state.sources, frames, state.selected, panelMax,
                        onApply = { ids, chosen ->
                            val next = timeline.arrange(ids)
                            model.edit { next }
                            model.select(chosen)
                            position = next.startOf(next.clips.indexOfFirst { it.id == chosen }.coerceAtLeast(0))
                            ordering = false
                        },
                        onCancel = { ordering = false },
                    )
                    return@dock
                }
                val draft = preCut
                val cutting = timeline.clips.firstOrNull { it.id == draft?.id }
                if (draft != null && cutting != null) {
                    PreCutSheet(
                        draft, timeline, state.sources[cutting.source], frames,
                        onChange = { preCut = it },
                        onApply = {
                            val cut = timeline.precut(draft.id, draft.mode, draft.a, draft.b)
                            model.edit { cut.timeline }
                            model.select(cut.selected)
                            position = cut.timeline.startOf(cut.timeline.clips.indexOfFirst { it.id == cut.selected })
                            preCut = null
                        },
                        onCancel = { preCut = null },
                    )
                    return@dock
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Row(Modifier.align(Alignment.CenterStart)) {
                        Glyph("M9 7L4 12L9 17M4 12H14C18 12 20 15 20 18", "Deshacer", state.undo.isNotEmpty(), model::undo)
                        Glyph("M15 7L20 12L15 17M20 12H10C6 12 4 15 4 18", "Rehacer", state.redo.isNotEmpty(), model::redo)
                    }
                    Box(Modifier.align(Alignment.Center)) {
                        Glyph(if (playing) "M8 5V19M16 5V19" else "M7 4L20 12L7 20Z", "Reproducir o pausar") { togglePlay() }
                    }
                    Row(Modifier.align(Alignment.CenterEnd)) {
                        Glyph("M4 9V4H9M15 4H20V9M20 15V20H15M9 20H4V15", "Pantalla completa") { full = !full; panel = null }
                    }
                }
                if (!full) {
                    // El panel ocupa el sitio de las herramientas y la vista previa cede el espacio que pida.
                    if (panel != null && clip != null) {
                        Column(Modifier.fillMaxWidth().heightIn(max = panelMax).verticalScroll(rememberScrollState())) {
                            TextButton(onClick = { panel = null }, Modifier.align(Alignment.End)) { Text("Listo") }
                            if (panel == "speed") Choices(speeds.map { "${it}×" to it }, clip.speed) { speed -> model.edit { it.speed(clip.id, speed) } }
                            if (panel == "format") FormatPanel(timeline.format) { value -> model.edit { it.format(value) } }
                        }
                    } else {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        val id = clip?.id ?: 0
                        Tool("M12 3V21M5 8H8V16H5ZM16 8H19V16H16Z", "Cortar") { model.edit { it.split(position) } }
                        Tool("M4 6V18M20 6V18M8 12H16M12 8V16", "Corte previo", clip != null) {
                            player.pause()
                            panel = null
                            clip?.let { preCut = PreCutDraft.start(it, PreCutMode.TRIM) }
                        }
                        Tool("M5 7H19M9 7V4H15V7M7 7L8 20H16L17 7", "Borrar", timeline.clips.size > 1) { model.edit { it.remove(id) } }
                        Tool("M4 18A9 9 0 1 1 20 18M12 14L16 9", "Velocidad") { toggle("speed") }
                        Tool("M6 2V18H22M2 6H18V22", "Encuadre", clip != null) { player.pause(); cropping = id }
                        Tool("M3 6H21V18H3Z", "Lona") { toggle("format") }
                        Tool("M19 12A7 7 0 1 1 12 5H17M14 2L17 5L14 8", "Girar") { model.edit { it.rotate(id) } }
                        Tool("M12 3V21M9 7L3 17H9ZM15 7L21 17H15Z", "Voltear") { model.edit { it.flip(id) } }
                        Tool("M4 9H8L13 5V19L8 15H4ZM16 9Q19 12 16 15", if (clip?.muted == true) "Con sonido" else "Sin sonido") { model.edit { it.toggleMute(id) } }
                        Tool("M4 4H10V10H4ZM14 4H20V10H14ZM4 14H10V20H4ZM14 14H20V20H14Z", "Ordenar", timeline.clips.size > 1) {
                            player.pause()
                            panel = null
                            ordering = true
                        }
                        Tool("M15 5L8 12L15 19", "Cuadro −") { frame(-1) }
                        Tool("M9 5L16 12L9 19", "Cuadro +") { frame(1) }
                    }
                    }
                    Box(contentAlignment = Alignment.TopStart) {
            Filmstrip(
                frames = frames,
                playing = playing,
                onMuteAll = { model.edit { it.muteAll() } },
                onTrimStart = { atStart ->
                    player.pause()
                    trim = Trim(timeline, state.selected, atStart, position)
                },
                onTrim = { ms ->
                    trim?.let { t ->
                        val old = t.base.clips.first { it.id == t.id }
                        val next = t.base.setEdge(t.id, t.atStart, ms, state.sources[old.source].durationMs)
                        model.preview(next)
                        // Al mover el inicio, lo de la derecha se queda quieto en pantalla.
                        if (t.atStart) position = t.position + next.clips.first { it.id == t.id }.outputMs - old.outputMs
                    }
                },
                onTrimEnd = {
                    trim?.let { t ->
                        val now = model.state.value.timeline
                        val index = now.clips.indexOfFirst { it.id == t.id }
                        val start = now.startOf(index)
                        position = if (t.atStart) start else start + now.clips[index].outputMs - 1
                        model.commit(t.base)
                    }
                    trim = null
                },
                sources = state.sources,
                timeline = timeline,
                position = position,
                selected = state.selected,
                onScrubStart = {
                    dragging = true
                    player.pause()
                    player.setScrubbingModeEnabled(true)
                },
                onScrub = ::seek,
                onScrubEnd = {
                    dragging = false
                    player.setScrubbingModeEnabled(false)
                    seeks.trySend(position) // cuadro exacto al soltar
                },
                onSelect = model::select,
            )
                        Box(
                            Modifier.padding(start = 12.dp, top = 6.dp).size(52.dp)
                                .background(Color(0xFFE5484D), RoundedCornerShape(16.dp))
                                .clickable { add.launch(arrayOf("video/*")) },
                            contentAlignment = Alignment.Center,
                        ) { Text("+", color = Color.White, fontSize = 30.sp) }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(time(position), Modifier.align(Alignment.Center), color = Color.White)
                    Text(time(duration), Modifier.align(Alignment.CenterEnd), color = Color.Gray)
                }
                        }
            val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    TextButton(onClick = onClose) { Text("✕  Cerrar", color = Color.White) }
                    Glyph("M12 4V16M7 11L12 16L17 11M5 20H19", "Exportar", clip != null) {
                        player.pause()
                        panel = null
                        exporting = true
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val height = maxHeight
                // Apaisado o ventana ancha: controles al lado, para no dejar la vista previa sin altura.
                if (maxWidth > maxHeight) Column {
                    header()
                    val side = this@BoxWithConstraints.maxWidth * 0.5f
                    Row(Modifier.weight(1f)) {
                        video(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.width(side).verticalScroll(rememberScrollState())) { dock(height * 0.5f) }
                    }
                } else Column {
                    header()
                    video(Modifier.weight(1f).fillMaxWidth())
                    dock(height * 0.3f)
                }
            }
            val target = timeline.clips.firstOrNull { it.id == cropping }
            if (target != null) Surface(Modifier.fillMaxSize()) {
                BackHandler { cropping = null }
                val at = timeline.locate(position)?.takeIf { timeline.clips[it.first].id == target.id }?.second ?: target.startMs
                // Se abre al instante con la miniatura y se afina con el cuadro exacto.
                val from = state.sources[target.source].uri
                val picture by produceState(frames.nearest(from, at)?.asAndroidBitmap()?.oriented(target.rotation, target.mirror), target.id) {
                    frames.exact(context, from, at)?.let { value = it.oriented(target.rotation, target.mirror) }
                }
                Box(Modifier.safeDrawingPadding()) {
                    picture?.let { frame ->
                        val source = state.sources[target.source]
                        val detect: suspend () -> Borders? = {
                            frames.borders(context, source.uri, target.startMs, target.endMs, target.rotation, target.mirror)
                        }
                        val pixels = target.copy(crop = null).visible(source.size)
                        CropScreen(frame, pixels, target.crop, detect, { area -> model.edit { it.crop(target.id, area) }; cropping = null }, { cropping = null })
                    } ?: TextButton(onClick = { cropping = null }) { Text("Cancelar") }
                }
            }
            if (exporting) Surface(Modifier.fillMaxSize()) {
                BackHandler { exporting = false }
                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { exporting = false }) { Text("←  Exportar video", color = Color.White) }
                    timeline.clips.firstOrNull()?.let { first ->
                        frames.nearest(state.sources[first.source].uri, first.startMs)?.let {
                            Image(it, null, Modifier.fillMaxWidth().height(220.dp).padding(12.dp), contentScale = ContentScale.Fit)
                        }
                    }
                    ExportControls(state.sources, timeline)
                }
            }
            }
        }
    }
}

/** Icono de trazo dibujado a partir de su ruta, en una rejilla de 24. */
@Composable
private fun Shape(path: String, label: String, tint: Color) {
    val vector = remember(path) {
        ImageVector.Builder(defaultWidth = 26.dp, defaultHeight = 26.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                PathParser().parsePathString(path).toNodes(),
                stroke = SolidColor(Color.White), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()
    }
    Icon(vector, label, tint = tint)
}

@Composable
private fun Glyph(path: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { Shape(path, label, if (enabled) Color.White else Color.DarkGray) }
}

@Composable
private fun Tool(path: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.clickable(enabled = enabled, onClick = onClick).width(78.dp).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Shape(path, label, if (enabled) Color.White else Color.DarkGray)
        Text(label, color = Color.Gray, fontSize = 11.sp, maxLines = 1)
    }
}

internal fun Bitmap.oriented(rotation: Int, mirror: Boolean): Bitmap {
    val matrix = android.graphics.Matrix().apply {
        postRotate(rotation.toFloat())
        if (mirror) postScale(-1f, 1f)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}
