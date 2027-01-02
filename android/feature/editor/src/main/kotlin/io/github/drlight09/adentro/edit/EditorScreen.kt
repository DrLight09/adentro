package io.github.drlight09.adentro.edit

import io.github.drlight09.adentro.ui.AppIcons
import io.github.drlight09.adentro.ui.MediaPicker
import io.github.drlight09.adentro.editor.describe
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.Slider
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.runtime.rememberUpdatedState
import io.github.drlight09.adentro.editor.Area
import io.github.drlight09.adentro.editor.Clip
import io.github.drlight09.adentro.editor.jump
import io.github.drlight09.adentro.editor.whole
import io.github.drlight09.adentro.editor.uncropped
import kotlin.math.roundToLong
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.editor.outputSize
import io.github.drlight09.adentro.editor.originalView
import androidx.compose.ui.graphics.toArgb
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
fun EditorScreen(uri: Uri, project: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val model: EditorViewModel = viewModel(key = project)
    val state by model.state.collectAsStateWithLifecycle()
    val export by Exporter.state.collectAsStateWithLifecycle()
    LaunchedEffect(uri) { model.open(uri, project) }
    var leaving by remember { mutableStateOf(false) }
    var discarded by remember { mutableStateOf(false) }
    fun close() { if (state.loading || state.timeline.clips.isEmpty()) onClose() else leaving = true }
    BackHandler { close() }

    val saved = remember { context.getSharedPreferences("posiciones", 0) }
    var position by rememberSaveable(project) { mutableLongStateOf(saved.getLong(project, 0L)) }
    DisposableEffect(project) { onDispose { if (!discarded) saved.edit().putLong(project, position).apply() } }
    var playing by remember { mutableStateOf(false) }
    // Vale para todos los proyectos.
    var borders by remember { mutableIntStateOf(saved.getInt("color-bordes", io.github.drlight09.adentro.editor.BLACK)) }
    // Solo cambia cómo se ve al editar: no forma parte del proyecto ni llega a la exportación.
    var nativeSizes by remember { mutableStateOf(saved.getBoolean("vista-original", false)) }
    var failure by remember { mutableStateOf<String?>(null) }
    var dragging by remember { mutableStateOf(false) }

    var generation by remember { mutableIntStateOf(0) }
    var retries by remember { mutableIntStateOf(0) }
    val player = remember(generation) {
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
                // Un tirón del teléfono agota el tiempo: se rehace el reproductor, hasta dos veces seguidas.
                if (error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT && retries < 2) {
                    retries++
                    playing = false
                    generation++
                } else failure = "La vista previa falló: ${error.errorCodeName}"
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) retries = 0
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleStartEffect(player) {
        onStopOrDispose { player.pause(); if (!discarded) saved.edit().putLong(project, position).apply() }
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
    var held by remember { mutableStateOf<Long?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var notices by remember { mutableIntStateOf(0) }
    fun announce(text: String) { notice = text; notices++ }
    LaunchedEffect(notices) { delay(1600); notice = null }
    fun history(back: Boolean) {
        val s = model.state.value
        val other = (if (back) s.undo else s.redo).lastOrNull() ?: return
        announce(if (back) "Se deshizo: ${describe(other, s.timeline)}" else "Se rehízo: ${describe(s.timeline, other)}")
        if (back) model.undo() else model.redo()
    }
    var beforeCrop by remember { mutableStateOf<Clip?>(null) }
    var ordering by remember { mutableStateOf(false) }
    var crop by remember { mutableStateOf<CropDraft?>(null) }
    var cropMs by remember { mutableLongStateOf(0L) }
    val frames = remember { Frames() }
    DisposableEffect(frames) { onDispose { frames.close() } }

    // El cuadro que se veía tapa la recarga del reproductor, para que no quede en negro.
    val surfaceView = remember { arrayOfNulls<android.view.TextureView>(1) }
    var cover by remember { mutableStateOf<Bitmap?>(null) }
    var coverAt by remember { mutableStateOf(io.github.drlight09.adentro.editor.Area()) }
    fun hide(change: (Bitmap) -> Bitmap = { it }) {
        coverAt = io.github.drlight09.adentro.editor.Area()
        // En dimensiones originales el lienzo cambia al entrar y salir de Encuadre: la foto quedaría deformada.
        cover = if (nativeSizes) null else runCatching { surfaceView[0]?.bitmap?.let(change) }.getOrNull()
    }
    LaunchedEffect(cover) {
        if (cover != null) {
            delay(120)
            withTimeoutOrNull(2000) { while (player.playbackState != Player.STATE_READY) delay(16) }
            delay(80)
            cover = null
        }
    }
    // Al pausar en Corte previo el cursor se queda en el cuadro que se ve: no se vuelve a buscar.
    val rest = remember { longArrayOf(-1L) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying && preCut != null) {
                    val at = player.currentPosition
                    rest[0] = at
                    held = at
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    val timeline = state.timeline
    val duration = timeline.durationMs
    // Qué muestra el reproductor. Para mover bordes, corte previo y encuadre enseña solo ese bloque:
    // es el mismo video fluido, sin fotos superpuestas.
    fun sizeOf(value: Timeline) = value.outputSize { state.sources[it.source].size }
    fun frameMs(value: Clip) = (1000.0 / state.sources[value.source].fps).roundToLong()
    val trimmed = trim?.let { t -> timeline.clips.firstOrNull { it.id == t.id } }
    val preCutClip = preCut?.let { d -> timeline.clips.firstOrNull { it.id == d.id } }
    val cropClip = crop?.let { d -> timeline.clips.firstOrNull { it.id == d.id } }
    val edgeClip = trimmed ?: preCutClip
    val shown = when {
        trimmed != null -> trim!!.base.whole(trimmed.id, state.sources[trimmed.source].durationMs)
        preCutClip != null -> timeline.whole(preCutClip.id, state.sources[preCutClip.source].durationMs)
        cropClip != null -> timeline.uncropped(cropClip.id)
        else -> timeline
    }
    // Todos los bloques comparten escala, también mientras se recorta uno. Encuadre muestra el suyo completo.
    val reference = if (cropClip != null) shown else trim?.base ?: timeline
    val original = if (nativeSizes && reference.clips.isNotEmpty()) reference.originalView { state.sources[it.source].size } else null
    val canvas = original?.canvas ?: if (shown.clips.isEmpty()) null else when {
        trimmed != null -> sizeOf(trim!!.base)
        preCutClip != null -> sizeOf(timeline)
        else -> sizeOf(shown)
    }
    val target = when {
        trimmed != null -> if (trim!!.atStart) trimmed.startMs else maxOf(trimmed.startMs, trimmed.endMs - frameMs(trimmed))
        preCutClip != null -> held ?: preCut!!.shown(1000.0 / state.sources[preCutClip.source].fps)
            .coerceIn(0, maxOf(0, state.sources[preCutClip.source].durationMs - frameMs(preCutClip)))
        cropClip != null -> cropMs
        else -> position
    }
    val failed = remember { mutableStateListOf<Uri>() }
    val ready = remember { mutableStateMapOf<Uri, Uri>() }
    var proxies by remember { mutableStateOf(emptyMap<Uri, Uri>()) }
    // Al exportar se detienen las copias: compiten por los mismos codificadores del teléfono.
    LaunchedEffect(state.sources, export.running) { if (!export.running) state.sources.forEach { s -> if (s.uri !in ready) { val copy = if (s.still) s.uri else proxy(context, s)
        if (copy != null) ready[s.uri] = copy else failed.add(s.uri) } } }
    LaunchedEffect(ready.size, dragging, playing) { if (!dragging && !playing) proxies = ready.toMap() }
    // Modo de pruebas oculto: cinco toques sobre el tiempo actual.
    var testing by rememberSaveable { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    var method by rememberSaveable { mutableIntStateOf(0) }
    val methods = listOf("Copia", "Original", "Sin capa", "Superficie directa")
    var rate by remember { mutableIntStateOf(0) }
    var settling by remember { mutableStateOf(false) }
    val under = timeline.locate(position)
    // Parte del lienzo que ocupa el bloque bajo el cursor.
    val placed = under?.let { (i, _) ->
        val c = timeline.clips[i]
        original?.area(c.visible(state.sources[c.source].size))
    } ?: Area()
    val fast = under?.let { (i, ms) ->
        val c = timeline.clips[i]
        val s = state.sources[c.source]
        if (c.holdMs > 0) return@let null
        val same = original != null || canvas != null && kotlin.math.abs(canvas.width.toFloat() / canvas.height - s.width.toFloat() / s.height) < 0.01f
        if (method != 2 && same && c.crop == null && c.rotation == 0 && !c.mirror) (if (method == 1) s.uri else ready[s.uri] ?: s.uri) to ms else null
    }
    val latestTarget by rememberUpdatedState(target)
    // La copia ligera (544p) solo se usa al mover bordes o si el proyecto no admite la capa de arrastre.
    // En los demás casos la vista previa muestra el original.
    val light = edgeClip != null || shown.clips.any { c ->
        val s = state.sources[c.source]
        c.rotation != 0 || c.mirror || c.crop != null ||
            (original == null && canvas != null && kotlin.math.abs(canvas.width.toFloat() / canvas.height - s.width.toFloat() / s.height) >= 0.01f)
    }
    val paper = MaterialTheme.colorScheme.surface.toArgb()
    LaunchedEffect(player, shown, canvas, original, proxies, light, borders, paper) {
        if (state.loading || shown.clips.isEmpty() || canvas == null) return@LaunchedEffect
        if (shown === timeline) position = position.coerceIn(0, maxOf(0, duration - 1))
        try {
            failure = null
            preview.load(previewComposition(state.sources, shown, canvas, original, borders, paper, if (light) proxies else emptyMap()), latestTarget)
        } catch (e: Exception) {
            failure = "La vista previa no admite este proyecto: ${e.message}"
        }
    }
    DisposableEffect(player, edgeClip != null, playing) {
        onDispose { if (edgeClip != null) player.setScrubbingModeEnabled(false) }
    }
    LaunchedEffect(playing) {
        while (playing) {
            if (!dragging) {
                val cutting = preCut
                if (cutting != null) {
                    if (player.isPlaying) {
                        // En Recortar se reproduce hasta la pestaña final.
                        val end = if (cutting.mode == PreCutMode.TRIM) cutting.b else Long.MAX_VALUE
                        if (player.currentPosition >= end) { player.pause(); held = end - 33 } else held = player.currentPosition
                    }
                } else if (crop != null) cropMs = player.currentPosition else position = player.currentPosition
            }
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
    LaunchedEffect(target, edgeClip != null, playing) {
        if (edgeClip != null && !playing) {
            if (target != rest[0]) {
                player.setScrubbingModeEnabled(true)
                seeks.trySend(target)
            }
            rest[0] = -1L
        }
    }
    LaunchedEffect(state.sources) { state.sources.forEach { frames.prepare(context, it.uri, it.durationMs) } }

    LaunchedEffect(settling) {
        if (settling) {
            delay(120)
            withTimeoutOrNull(1500) { while (player.playbackState == Player.STATE_BUFFERING) delay(16) }
            settling = false
        }
    }

    fun seek(ms: Long) {
        position = ms.coerceIn(0, model.state.value.timeline.durationMs)
        if (!dragging || fast == null) seeks.trySend(position)
    }

    var adding by remember { mutableStateOf(false) }
    if (adding) MediaPicker(onDismiss = { adding = false }) { model.add(it) }
    var panel by remember { mutableStateOf<String?>(null) }
    var full by rememberSaveable { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    fun toggle(name: String) { panel = if (panel == name) null else name }
    // Sin selección, las herramientas actúan sobre el bloque que está bajo el cursor.
    val clip = timeline.clips.firstOrNull { it.id == state.selected }
        ?: timeline.locate(position)?.let { timeline.clips[it.first] }
    // Al salir el cursor del bloque elegido, se suelta.
    LaunchedEffect(position) {
        if (trim == null && preCut == null && crop == null && state.selected != 0) {
            val at = timeline.locate(position)
            if (at != null && timeline.clips[at.first].id != state.selected) model.select(0)
        }
    }

    fun togglePlay() {
        if (playing) player.pause() else {
            if (position >= duration - 100) seek(0)
            preview.play()
        }
    }

    fun cropPlay() {
        val block = cropClip ?: return
        if (playing) player.pause() else {
            if (cropMs >= block.outputMs - 100) seeks.trySend(0L)
            preview.play()
        }
    }

    /** Tocar otro bloque lleva a su borde más cercano y lo elige; tocar el del cursor lo elige o suelta. */
    fun tap(id: Int) {
        val tapped = timeline.clips.firstOrNull { it.id == id }
        val jump = tapped?.let { timeline.jump(id, position, state.sources[it.source].fps) }
        if (jump != null) {
            player.pause()
            model.select(id)
            seek(jump)
        } else model.select(if (id == state.selected) 0 else id)
    }

    fun cut() {
        val next = timeline.split(position)
        if (next == timeline) return
        player.pause()
        model.edit { next }
        model.select(timeline.nextId) // siempre el de la derecha
    }

    MaterialTheme {
        val back = MaterialTheme.colorScheme.background
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
            val video: @Composable (Modifier) -> Unit = { area ->
                Box(area, contentAlignment = Alignment.Center) {
                val draft = crop
                val shape = cropClip?.let { c -> c.copy(crop = null).visible(state.sources[c.source].size).let { it.first / it.second } }
                PreviewSurface(
                    player, canvas?.width ?: 0, canvas?.height ?: 0, { if (!playing) seeks.trySend(latestTarget) }, surfaceView,
                    Modifier.fillMaxSize().padding(if (draft != null) 12.dp else 0.dp),
                ) {
                    cover?.let { shot ->
                        val image = shot.asImageBitmap()
                        val at = coverAt
                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().background(back)) {
                            drawImage(
                                image,
                                dstOffset = androidx.compose.ui.unit.IntOffset((at.x * size.width).roundToInt(), (at.y * size.height).roundToInt()),
                                dstSize = androidx.compose.ui.unit.IntSize((at.w * size.width).roundToInt(), (at.h * size.height).roundToInt()),
                            )
                        }
                    }
                    if (draft != null && shape != null) {
                        // El marco solo aparece con el cuadro completo ya puesto: nunca queda tapado.
                        if (cover == null) CropOverlay(draft, shape, playing, ::cropPlay) { crop = it }
                    }
                    else if (fast != null) Box(Modifier.align(Alignment.Center).fillMaxWidth(placed.w).fillMaxHeight(placed.h)) {
                        ScrubLayer(fast.first, fast.second, dragging || settling, playing, method == 3) { rate = it }
                    }
                    val cut = preCut
                    if (cut != null) Box(
                        Modifier.fillMaxSize().clickable {
                            if (playing) player.pause() else {
                                if (cut.mode == PreCutMode.TRIM && target >= cut.b - 100) seeks.trySend(cut.a)
                                player.setScrubbingModeEnabled(false)
                                player.play()
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!playing) Icon(AppIcons.Play, "Ver", Modifier.background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape).padding(14.dp).size(30.dp), tint = Color.White)
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    if (testing) TextButton(onClick = { method = (method + 1) % methods.size }) {
                        val copy = if (failed.isNotEmpty()) "copia falló" else if (state.sources.all { it.uri in ready }) "copia lista" else "creando copia"
                        Text("Prueba: ${methods[method]} · $rate c/s · $copy" + if (fast == null) " · sin capa" else "", fontSize = 11.sp)
                    }
                    if (failure != null) TextButton(onClick = { failure = null; retries = 0; generation++ }) { Text("Reintentar") }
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
                val framing = crop
                if (framing != null && cropClip != null) {
                    val source = state.sources[cropClip.source]
                    val full = cropClip.copy(crop = null).visible(source.size)
                    CropControls(
                        framing, full.first / full.second, full, playing, cropMs, cropClip.outputMs,
                        detect = {
                            frames.borders(context, source.uri, cropClip.startMs, cropClip.endMs, cropClip.rotation, cropClip.mirror)
                        },
                        onChange = { crop = it },
                        onPlay = ::cropPlay,
                        onSeek = { player.pause(); cropMs = it; seeks.trySend(it) },
                        onApply = { area ->
                            player.pause()
                            hide { it.part(area) }
                            position = timeline.startOf(timeline.clips.indexOfFirst { it.id == framing.id }) + cropMs
                            model.edit { it.crop(framing.id, area) }
                            crop = null
                        },
                        onCancel = {
                            player.pause()
                            hide { shot -> shot.part(beforeCrop?.takeIf { it.rotation == cropClip.rotation && it.mirror == cropClip.mirror }?.crop) }
                            position = timeline.startOf(timeline.clips.indexOfFirst { it.id == framing.id }) + cropMs
                            crop = null
                            beforeCrop?.let { old -> model.edit { t -> t.copy(clips = t.clips.map { if (it.id == old.id) old else it }) } }
                        },
                        onRotate = {
                            hide { it.oriented(90, false) }
                            crop = CropDraft(framing.id, framing.area.turned(!cropClip.mirror), if (framing.ratio > 0) 1 / framing.ratio else 0f)
                            model.edit { it.rotate(framing.id) }
                        },
                        onFlip = {
                            hide { it.oriented(0, true) }
                            crop = framing.copy(area = framing.area.mirrored())
                            model.edit { it.flip(framing.id) }
                        },
                    )
                    return@dock
                }
                val draft = preCut
                val cutting = timeline.clips.firstOrNull { it.id == draft?.id }
                if (draft != null && cutting != null) {
                    PreCutSheet(
                        draft, timeline, state.sources[cutting.source], frames,
                        onChange = { player.pause(); held = null; preCut = it },
                        playhead = target, onSeek = { player.pause(); held = it },
                        onApply = {
                            val cut = timeline.precut(draft.id, draft.mode, draft.a, draft.b)
                            player.pause()
                            if (cut.timeline != timeline) model.edit { cut.timeline }
                            model.select(cut.selected)
                            // Con la pestaña final elegida el cursor queda al final del bloque; con la inicial, al principio.
                            val index = cut.timeline.clips.indexOfFirst { it.id == cut.selected }
                            if (draft.picked || cut.timeline != timeline) {
                                val last = if (draft.picked && draft.onB) maxOf(0, cut.timeline.clips[index].outputMs - frameMs(cut.timeline.clips[index])) else 0L
                                position = cut.timeline.startOf(index) + last
                            }
                            preCut = null
                        },
                        onCancel = { player.pause(); preCut = null },
                    )
                    return@dock
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Row(Modifier.align(Alignment.CenterStart)) {
                        Glyph("M9 7L4 12L9 17M4 12H14C18 12 20 15 20 18", "Deshacer", state.undo.isNotEmpty()) { history(true) }
                        Glyph("M15 7L20 12L15 17M20 12H10C6 12 4 15 4 18", "Rehacer", state.redo.isNotEmpty()) { history(false) }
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
                            if (panel == "speed" && clip.holdMs > 0) {
                                var text by remember(clip.id, clip.holdMs) { mutableStateOf((clip.holdMs / 1000.0).toString()) }
                                fun set(ms: Long) { model.edit { it.hold(clip.id, ms) } }
                                fun typed() { text.replace(',', '.').toDoubleOrNull()?.let { set((it * 1000).roundToLong()) } }
                                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { set(clip.holdMs - 500) }) { Text("−0,5") }
                                    androidx.compose.material3.OutlinedTextField(
                                        text, { text = it }, Modifier.width(120.dp), singleLine = true, suffix = { Text("s") },
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                                            imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { typed() }),
                                    )
                                    TextButton(onClick = { set(clip.holdMs + 500) }) { Text("+0,5") }
                                }
                                TextButton(onClick = { typed() }, Modifier.align(Alignment.CenterHorizontally)) { Text("Aplicar") }
                                Choices(listOf(1, 2, 3, 5, 10).map { "$it s" to it * 1000L }, clip.holdMs) { set(it) }
                            } else if (panel == "speed") Choices(speeds.map { "${it}×" to it }, clip.speed) { speed ->
                                val at = timeline.locate(position)
                                val next = timeline.speed(clip.id, speed)
                                model.edit { next }
                                if (at != null) next.clips[at.first].let { c -> position = next.startOf(at.first) + ((at.second - c.startMs) / c.speed).toLong() }
                            }
                            if (panel == "volume") {
                                var level by remember(clip.id, clip.volume, clip.muted) { mutableFloatStateOf(if (clip.muted) 0f else clip.volume.toFloat()) }
                                fun apply(v: Float) { level = v.coerceIn(0f, 200f); model.edit { it.volume(clip.id, level.roundToInt()) } }
                                Text("${level.roundToInt()}", Modifier.align(Alignment.CenterHorizontally))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { apply(level - 1) }) { Text("−") }
                                    Slider(level, { level = if (abs(it - 100) < 4) 100f else it }, Modifier.weight(1f), valueRange = 0f..200f, onValueChangeFinished = { apply(level) })
                                    TextButton(onClick = { apply(level + 1) }) { Text("+") }
                                }
                                Text("▲ 100 · original", Modifier.align(Alignment.CenterHorizontally), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            }
                            if (panel == "format") FormatPanel(timeline.format, borders, {
                                hide()
                                borders = it
                                saved.edit().putInt("color-bordes", it).apply()
                            }, nativeSizes, {
                                cover = null
                                nativeSizes = it
                                saved.edit().putBoolean("vista-original", it).apply()
                            }) { value -> model.edit { it.format(value) } }
                        }
                    } else {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        val id = clip?.id ?: 0
                        Tool("M12 3V21M5 8H8V16H5ZM16 8H19V16H16Z", "Cortar") { cut() }
                        Tool("M12 3V21M4 7L20 17M20 7L4 17", "Congelar", clip != null && clip.holdMs == 0L && !state.loading) {
                            player.pause()
                            panel = null
                            model.freeze(position)
                        }
                        Tool("M4 18A9 9 0 1 1 20 18M12 14L16 9", if ((clip?.holdMs ?: 0) > 0) "Duración" else "Velocidad") { toggle("speed") }
                        Tool("M6 2V18H22M2 6H18V22", "Encuadre", clip != null) {
                            player.pause()
                            panel = null
                            hide()
                            coverAt = clip?.crop ?: io.github.drlight09.adentro.editor.Area()
                            beforeCrop = clip
                            clip?.let { c ->
                                val here = timeline.locate(position)?.first?.takeIf { timeline.clips[it].id == c.id }
                                cropMs = if (here == null) 0L else position - timeline.startOf(here)
                                crop = CropDraft(c.id, c.crop ?: Area())
                            }
                        }
                        Tool("M4 9H8L13 5V19L8 15H4ZM16 9Q19 12 16 15", "Volumen", clip != null && clip.holdMs == 0L) { toggle("volume") }
                        Tool("M5 7H19M9 7V4H15V7M7 7L8 20H16L17 7", "Borrar", timeline.clips.size > 1) { model.edit { it.remove(id) } }
                        Tool("M3 6H21V18H3Z", "Lona") { toggle("format") }
                        Tool("M4 6V18M20 6V18M8 12H16M12 8V16", "Corte previo", clip != null && clip.holdMs == 0L) {
                            player.pause()
                            panel = null
                            held = timeline.locate(position)?.takeIf { timeline.clips[it.first].id == clip?.id }?.second
                            clip?.let { preCut = PreCutDraft.start(it, PreCutMode.TRIM) }
                        }
                    }
                    }
                    Box(contentAlignment = Alignment.TopStart) {
            Filmstrip(
                frames = frames,
                playing = playing,
                onMuteAll = {
                    val next = timeline.muteAll()
                    model.edit { next }
                    announce(if (next.muted) "Todos los clips fueron silenciados" else "Todos los clips tienen sonido")
                },
                onTrimStart = { atStart ->
                    player.pause()
                    trim = Trim(timeline, state.selected, atStart, position)
                },
                onTrim = { ms ->
                    trim?.let { t ->
                        val old = t.base.clips.first { it.id == t.id }
                        val next = t.base.setEdge(t.id, t.atStart, ms, state.sources[old.source].durationMs)
                        model.preview(next)
                        next
                    }
                },
                onShift = { position = it },
                onTrimEnd = {
                    trim?.let { t ->
                        val now = model.state.value.timeline
                        val index = now.clips.indexOfFirst { it.id == t.id }
                        val start = now.startOf(index)
                        val edge = now.clips[index]
                        val last = (1000.0 / (state.sources[edge.source].fps * edge.speed)).roundToLong()
                        position = if (t.atStart) start else maxOf(start, start + edge.outputMs - last)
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
                    settling = true // la capa se queda hasta que el reproductor principal llegue
                    seeks.trySend(position) // cuadro exacto al soltar
                },
                onSelect = ::tap,
                onOrder = { player.pause(); panel = null; model.select(it); ordering = true },
            )
                        Box(
                            Modifier.padding(start = 12.dp, top = 6.dp).size(52.dp)
                                .background(Color(0xFFE5484D), RoundedCornerShape(16.dp))
                                .clickable { adding = true },
                            contentAlignment = Alignment.Center,
                        ) { Text("+", color = Color.White, fontSize = 30.sp) }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(time(position.coerceAtLeast(0)), Modifier.align(Alignment.Center).clickable { if (++taps % 5 == 0) { testing = !testing; if (!testing) method = 0 } }, color = MaterialTheme.colorScheme.onSurface)
                    Text(time(duration), Modifier.align(Alignment.CenterEnd), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                        }
            val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    TextButton(onClick = { player.pause(); close() }) { Icon(AppIcons.Close, "Cerrar", tint = MaterialTheme.colorScheme.onSurface) }
                    androidx.compose.material3.Button(enabled = clip != null, onClick = {
                        player.pause()
                        panel = null
                        exporting = true
                    }) { Text("Exportar") }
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
            if (leaving) androidx.compose.material3.AlertDialog(
                onDismissRequest = { leaving = false },
                title = { Text("¿Guardar el proyecto?") },
                text = { Text("Borrar elimina el montaje, no tu video original. Toca fuera para seguir editando.") },
                confirmButton = { TextButton(onClick = { if (model.keep()) { leaving = false; onClose() } else leaving = false }) { Text("Guardar en proyectos") } },
                dismissButton = {
                    TextButton(onClick = {
                        discarded = true
                        saved.edit().remove(project).apply()
                        model.discard()
                        leaving = false
                        onClose()
                    }) { Text("Borrar") }
                },
            )
            notice?.let { text ->
                androidx.compose.ui.window.Popup(alignment = Alignment.Center) {
                    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), color = Color(0xE61C1922)) {
                        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = Color.White, fontSize = 13.sp)
                    }
                }
            }
            if (exporting) Surface(Modifier.fillMaxSize()) {
                BackHandler { exporting = false }
                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { exporting = false }) {
                        Icon(AppIcons.Back, "Volver", tint = MaterialTheme.colorScheme.onSurface)
                        Text("Exportar video", color = MaterialTheme.colorScheme.onSurface)
                    }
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
    IconButton(onClick = onClick, enabled = enabled) { Shape(path, label, if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)) }
}

@Composable
private fun Tool(path: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.clickable(enabled = enabled, onClick = onClick).width(78.dp).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Shape(path, label, if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
    }
}

/** La parte [area] de la imagen (null: toda). */
private fun Bitmap.part(area: io.github.drlight09.adentro.editor.Area?): Bitmap {
    if (area == null) return this
    val x = (area.x * width).toInt().coerceIn(0, width - 1)
    val y = (area.y * height).toInt().coerceIn(0, height - 1)
    return Bitmap.createBitmap(this, x, y, (area.w * width).toInt().coerceIn(1, width - x), (area.h * height).toInt().coerceIn(1, height - y))
}

internal fun Bitmap.oriented(rotation: Int, mirror: Boolean): Bitmap {
    val matrix = android.graphics.Matrix().apply {
        postRotate(rotation.toFloat())
        if (mirror) postScale(-1f, 1f)
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
}
