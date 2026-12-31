package io.github.drlight09.adentro.duplicates.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import io.github.drlight09.adentro.ui.AdentroTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Mode(val label: String) { SIDE("Lado a lado"), CURTAIN("Cortina"), FLIP("Alternar") }

/** Identidad de cada lado: el mismo color en la etiqueta, la cortina y los datos. */
private val ColorA = Color(0xFFFFB547)
private val ColorB = Color(0xFF5CD0FF)

/** Comparación de una pareja que viene del análisis de duplicados. */
@Composable
internal fun CompareScreen(relation: Relation, marked: Set<Uri>, onBack: () -> Unit) {
    val context = LocalContext.current
    Comparator(relation.a, relation.b, relation.verdict.offsetMs ?: 0L, onBack) {
        Text(label(relation.verdict.category) + ": " + relation.verdict.reasons.first())
        listOf("A" to relation.a, "B" to relation.b).forEach { (letter, item) ->
            if (item.trashable) CheckRow("Marcar $letter para la papelera", item.uri in marked) { Scanner.toggle(item.uri) }
        }
        TextButton(onClick = { Scanner.ignore(context, relation.a, relation.b); onBack() }) { Text("No son duplicados") }
    }
}

/** Visor de dos archivos. No sabe nada del análisis: [extra] añade lo propio de quien lo abre. */
@Composable
internal fun Comparator(a: Item, b: Item, baseOffset: Long, onBack: () -> Unit, extra: @Composable ColumnScope.() -> Unit = {}) {
    val video = a.isVideo && b.isVideo
    val sync = if (video) rememberSync(a, b, baseOffset) else null
    var mode by rememberSaveable { mutableStateOf(Mode.CURTAIN) }
    var second by rememberSaveable { mutableStateOf(false) }
    var cut by rememberSaveable { mutableFloatStateOf(0.5f) }
    var details by rememberSaveable { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    sync?.hearSecond(mode == Mode.FLIP && second)

    // El escenario es negro: los iconos de la barra de estado van claros mientras esté abierto.
    val view = LocalView.current
    DisposableEffect(view) {
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) bars?.isAppearanceLightStatusBars = before }
    }

    AdentroTheme(true) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("Volver") }
                    Spacer(Modifier.weight(1f))
                    if (scale > 1f) TextButton(onClick = { scale = 1f; pan = Offset.Zero }) { Text("Quitar zoom") }
                    TextButton(onClick = { details = !details }) { Text(if (details) "Ocultar datos" else "Datos") }
                }

                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(mode) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            // Sin zoom, arrastrar en cualquier punto mueve la cortina; con zoom, solo cerca de la línea.
                            val grabs = mode == Mode.CURTAIN &&
                                (scale == 1f || kotlin.math.abs(down.position.x - cut * size.width) < 40.dp.toPx())
                            var moved = false
                            var pinched = false
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } > 1) {
                                    pinched = true
                                    scale = (scale * event.calculateZoom()).coerceIn(1f, 8f)
                                    pan = if (scale == 1f) Offset.Zero else pan + event.calculatePan()
                                    event.changes.forEach { it.consume() }
                                } else if (!pinched) {
                                    val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                    if (moved) {
                                        if (grabs) cut = (finger.position.x / size.width).coerceIn(0f, 1f)
                                        else if (scale > 1f) pan += finger.positionChange()
                                        finger.consume()
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                            // Sin detector de doble toque: el toque se aplica al levantar el dedo, sin esperar.
                            if (!moved && !pinched) when (mode) {
                                Mode.FLIP -> second = !second
                                Mode.CURTAIN -> cut = (down.position.x / size.width).coerceIn(0f, 1f)
                                Mode.SIDE -> sync?.toggle()
                            }
                        }
                    },
                ) {
                    val wide = maxWidth
                    val tall = maxHeight
                    val columns = (sync?.ratioA ?: 1f) < 1f || wide > tall

                    // Los dos paneles existen siempre y en el mismo sitio del árbol: cambiar de modo
                    // o de versión no recrea superficies ni vuelve a decodificar.
                    @Composable
                    fun Pane(item: Item, isB: Boolean) {
                        val place = if (mode != Mode.SIDE) Modifier.fillMaxSize()
                        else if (columns) Modifier.offset(x = if (isB) wide / 2 else 0.dp).size(wide / 2, tall)
                        else Modifier.offset(y = if (isB) tall / 2 else 0.dp).size(wide, tall / 2)
                        val top = if (mode == Mode.FLIP) isB == second else isB
                        Box(
                            place.zIndex(if (top) 1f else 0f).drawWithContent {
                                if (isB && mode == Mode.CURTAIN) {
                                    clipRect(left = size.width * cut) { this@drawWithContent.drawContent() }
                                } else drawContent()
                            }.background(Color.Black).clipToBounds(),
                        ) {
                            Box(
                                Modifier.fillMaxSize().graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = pan.x
                                    translationY = pan.y
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (sync == null) Picture(item) else {
                                    val player = if (isB) sync.b else sync.a
                                    AndroidView(
                                        factory = { TextureView(it).apply { keepScreenOn = true } },
                                        update = { player.setVideoTextureView(it) },
                                        onRelease = { player.clearVideoTextureView(it) },
                                        modifier = Modifier.aspectRatio(if (isB) sync.ratioB else sync.ratioA),
                                    )
                                }
                            }
                        }
                    }
                    Pane(a, false)
                    Pane(b, true)

                    if (mode == Mode.CURTAIN) Canvas(Modifier.fillMaxSize().zIndex(2f)) {
                        val x = size.width * cut
                        val middle = Offset(x, size.height / 2)
                        val r = 22.dp.toPx()
                        drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                        drawCircle(Color.White, r, middle)
                        for ((side, color) in listOf(-1f to ColorA, 1f to ColorB)) {
                            val tip = middle + Offset(side * r * 0.6f, 0f)
                            drawLine(color, tip, tip + Offset(-side * r * 0.3f, -r * 0.3f), 3.dp.toPx())
                            drawLine(color, tip, tip + Offset(-side * r * 0.3f, r * 0.3f), 3.dp.toPx())
                        }
                    }
                    if (mode != Mode.FLIP || !second) Tag("A", ColorA, Modifier.align(Alignment.TopStart).zIndex(3f))
                    if (mode != Mode.FLIP || second) Tag(
                        "B", ColorB,
                        Modifier.align(if (mode == Mode.SIDE && !columns) Alignment.CenterStart else Alignment.TopEnd).zIndex(3f),
                    )
                }

                sync?.error?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
                if (sync != null) Transport(sync)
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                        .clip(CircleShape).background(Color(0xFF1C1922)).padding(4.dp),
                ) {
                    Mode.entries.forEach {
                        Text(
                            it.label,
                            Modifier.weight(1f).clip(CircleShape).background(if (mode == it) Color.White else Color.Transparent)
                                .clickable { mode = it }.padding(vertical = 10.dp),
                            color = if (mode == it) Color.Black else Color.White,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }

                if (details) Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                    Facts("A", a, ColorA)
                    Facts("B", b, ColorB)
                    if (sync != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Desfase de B: ${(sync.offset - baseOffset) / 1000.0} s", Modifier.weight(1f))
                        TextButton(onClick = { sync.nudge(-100) }) { Text("−0,1 s") }
                        TextButton(onClick = { sync.nudge(100) }) { Text("+0,1 s") }
                    }
                    extra()
                }
            }
        }
    }
}

@Composable
private fun Tag(letter: String, color: Color, modifier: Modifier) {
    Text(letter, modifier.padding(10.dp).clip(CircleShape).background(color).padding(horizontal = 12.dp, vertical = 4.dp), color = Color.Black)
}

@Composable
private fun Picture(item: Item) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri)) { decoder, info, _ ->
                    val long = maxOf(info.size.width, info.size.height)
                    if (long > 2048) decoder.setTargetSize(maxOf(1, info.size.width * 2048 / long), maxOf(1, info.size.height * 2048 / long))
                }
            }.getOrNull()
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}

@Composable
private fun Transport(sync: Sync) {
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { sync.toggle() }) { Text(if (sync.playing) "Pausa" else "Ver") }
        Slider(
            value = (sync.time - sync.start).toFloat(),
            valueRange = 0f..maxOf(1f, (sync.end - sync.start).toFloat()),
            onValueChange = { sync.scrub(sync.start + it.toLong()) },
            onValueChangeFinished = { sync.endScrub() },
            modifier = Modifier.weight(1f),
        )
        Text("%d:%02d".format(sync.time / 60_000, sync.time / 1000 % 60), style = MaterialTheme.typography.labelMedium)
        TextButton(onClick = { sync.muted = !sync.muted }) { Text(if (sync.muted) "Sin sonido" else "Con sonido") }
    }
}

@Composable
private fun Facts(letter: String, item: Item, color: Color) {
    val context = LocalContext.current
    val details = listOfNotNull(
        Formatter.formatShortFileSize(context, item.size),
        if (item.pixels > 0) "${item.pixels / 10_000 / 100.0} MP" else null,
        if (item.date > 0) DateFormat.getMediumDateFormat(context).format(item.date) else null,
        item.album.ifEmpty { null },
    ).joinToString(" · ")
    Text("$letter  ${item.name}", color = color, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    Text(details, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall)
}
