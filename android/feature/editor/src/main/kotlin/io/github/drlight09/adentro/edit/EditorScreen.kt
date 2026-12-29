package io.github.drlight09.adentro.edit

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import io.github.drlight09.adentro.editor.Timeline
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.PlayerView
import android.net.Uri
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

    var trim by remember { mutableStateOf<Trim?>(null) }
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
            player.setComposition(composition(state.sources, timeline), position)
            player.prepare()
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

    fun seek(ms: Long) {
        position = ms.coerceIn(0, model.state.value.timeline.durationMs)
        player.seekTo(position)
    }

    fun frame(direction: Int) {
        val index = timeline.locate(position)?.first ?: return
        player.pause()
        seek(timeline.step(position, direction, state.sources[timeline.clips[index].source].fps))
    }

    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.add(it) }
    fun startExport() {
        player.pause()
        Exporter.start(context.applicationContext, composition(state.sources, timeline))
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startExport() }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("Volver") }
                Box(Modifier.weight(1f))
                TextButton(enabled = state.undo.isNotEmpty(), onClick = model::undo) { Text("Deshacer") }
                TextButton(enabled = state.redo.isNotEmpty(), onClick = model::redo) { Text("Rehacer") }
                Button(enabled = timeline.clips.isNotEmpty() && !export.running, onClick = {
                    if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else startExport()
                }) { Text("Exportar") }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // La vista mide lo mismo que el video: alrededor queda el fondo de la app, sin franjas negras.
                val output = timeline.clips.firstOrNull()?.let { state.sources[it.source] }
                val shape = if (output != null && output.width > 0 && output.height > 0) {
                    Modifier.aspectRatio(output.width.toFloat() / output.height)
                } else Modifier.fillMaxSize()
                AndroidView(
                    factory = {
                        PlayerView(it).apply {
                            useController = false
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        }
                    },
                    update = { it.player = player },
                    onRelease = { it.player = null },
                    modifier = shape,
                )
                val active = trim
                val clip = active?.let { t -> timeline.clips.firstOrNull { it.id == t.id } }
                if (active != null && clip != null) {
                    val at = if (active.atStart) clip.startMs else maxOf(clip.startMs, clip.endMs - 1)
                    val uri = state.sources[clip.source].uri
                    val frame by produceState<Bitmap?>(null, uri, at) { frames.exact(context, uri, at)?.let { value = it } }
                    Surface(Modifier.fillMaxSize()) {
                        frame?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                    Text("${if (active.atStart) "Empieza" else "Termina"} en ${time(if (active.atStart) clip.startMs else clip.endMs)}")
                }
            }
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            (failure ?: state.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (export.running) {
                LinearProgressIndicator(progress = { export.percent / 100f }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = Exporter::cancel) { Text("Cancelar exportación (${export.percent} %)") }
            } else if (export.message.isNotEmpty()) Text(export.message, style = MaterialTheme.typography.bodySmall)

            Text("${time(position)} / ${time(duration)}")
            Filmstrip(
                frames = frames,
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
                },
                onSelect = model::select,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { seek(position - 1000) }) { Text("−1 s") }
                TextButton(onClick = { frame(-1) }) { Text("◀ Cuadro") }
                Button(onClick = {
                    if (playing) player.pause() else {
                        if (position >= duration - 100) seek(0)
                        player.play()
                    }
                }) { Text(if (playing) "Pausa" else "Ver") }
                TextButton(onClick = { frame(1) }) { Text("Cuadro ▶") }
                TextButton(onClick = { seek(position + 1000) }) { Text("+1 s") }
            }
            val clip = timeline.clips.firstOrNull { it.id == state.selected }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { model.edit { it.split(position) } }) { Text("Cortar aquí") }
                OutlinedButton(onClick = { model.edit { it.trim(position, true) } }) { Text("Empezar aquí") }
                OutlinedButton(onClick = { model.edit { it.trim(position, false) } }) { Text("Terminar aquí") }
                if (clip != null) {
                    OutlinedButton(enabled = timeline.clips.size > 1, onClick = { model.edit { it.remove(clip.id) } }) { Text("Quitar tramo") }
                    OutlinedButton(onClick = { model.edit { it.move(clip.id, -1) } }) { Text("◀ Mover") }
                    OutlinedButton(onClick = { model.edit { it.move(clip.id, 1) } }) { Text("Mover ▶") }
                    OutlinedButton(onClick = { model.edit { it.toggleMute(clip.id) } }) { Text(if (clip.muted) "Con sonido" else "Silenciar") }
                }
                OutlinedButton(onClick = { add.launch(arrayOf("video/*")) }) { Text("Unir otro video") }
            }
            if (clip != null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                speeds.forEach { speed ->
                    FilterChip(
                        selected = clip.speed == speed,
                        onClick = { model.edit { it.speed(clip.id, speed) } },
                        label = { Text("${speed}×") },
                    )
                }
            }
        }
    }
}
