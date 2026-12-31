package io.github.drlight09.adentro.edit

import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.drlight09.adentro.editor.Timeline
import kotlin.math.roundToInt

/** Bloques en cuadrados: tocar elige, mantener y arrastrar cambia el orden. Se aplica todo junto. */
@Composable
internal fun OrderSheet(
    timeline: Timeline, sources: List<SourceInfo>, frames: Frames, selected: Int, maxHeight: Dp,
    onApply: (ids: List<Int>, selected: Int) -> Unit, onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)
    var order by remember { mutableStateOf(timeline.clips.map { it.id }) }
    var chosen by remember { mutableStateOf(selected.takeIf { it in order } ?: order.first()) }
    var held by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    val scroll: ScrollState = rememberScrollState()

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Text("Mantén pulsado y arrastra para cambiar el orden", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            val side = 80.dp
            val columns = (maxWidth / side).toInt().coerceAtLeast(1)
            val px = with(LocalDensity.current) { side.toPx() }
            val viewport = with(LocalDensity.current) { maxOf(maxHeight, side).toPx() }
            fun place(index: Int) = Offset(index % columns * px, index / columns * px)
            Box(Modifier.heightIn(max = maxOf(maxHeight, side)).verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().height(side * ((order.size + columns - 1) / columns))) {
                    timeline.clips.forEach { clip ->
                        key(clip.id) {
                            val index = order.indexOf(clip.id)
                            if (index >= 0) Box(
                                Modifier
                                    .zIndex(if (held == clip.id) 1f else 0f)
                                    .offset {
                                        val at = if (held == clip.id) finger else place(order.indexOf(clip.id).coerceAtLeast(0))
                                        IntOffset(at.x.roundToInt(), at.y.roundToInt())
                                    }
                                    .size(side)
                                    .padding(3.dp)
                                    .background(Color.DarkGray)
                                    .border(2.dp, if (chosen == clip.id) Color.White else Color.Transparent)
                                    .pointerInput(clip.id) { detectTapGestures { chosen = clip.id } }
                                    .pointerInput(clip.id, columns) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                chosen = clip.id
                                                finger = place(order.indexOf(clip.id))
                                                held = clip.id
                                            },
                                            onDragEnd = { held = null },
                                            onDragCancel = { held = null },
                                        ) { change, delta ->
                                            change.consume()
                                            finger += delta
                                            val column = ((finger.x + px / 2) / px).toInt().coerceIn(0, columns - 1)
                                            val row = ((finger.y + px / 2) / px).toInt().coerceAtLeast(0)
                                            val target = (row * columns + column).coerceAtMost(order.lastIndex)
                                            if (target != order.indexOf(clip.id)) {
                                                order = order.toMutableList().also {
                                                    it.remove(clip.id)
                                                    it.add(target, clip.id)
                                                }
                                            }
                                            // Cerca del borde de la zona visible, la rejilla se desplaza.
                                            val seen = finger.y - scroll.value
                                            if (seen + px > viewport && delta.y > 0 || seen < 0 && delta.y < 0) {
                                                scroll.dispatchRawDelta(delta.y)
                                            }
                                        }
                                    },
                            ) {
                                frames.version // redibuja cuando llegan más miniaturas
                                frames.nearest(sources[clip.source].uri, clip.startMs)?.let {
                                    Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                                Text("${index + 1}", Modifier.align(Alignment.TopStart).background(Color(0x99000000)).padding(horizontal = 4.dp), color = Color.White, fontSize = 11.sp)
                                Text("%.1f s".format(clip.outputMs / 1000.0), Modifier.align(Alignment.BottomEnd).background(Color(0x99000000)).padding(horizontal = 4.dp), color = Color.White, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween) {
            TextButton(onClick = onCancel) { Text("Cancelar") }
            TextButton(
                enabled = order.size > 1,
                onClick = {
                    val at = order.indexOf(chosen)
                    order = order - chosen
                    chosen = order[at.coerceIn(0, order.lastIndex)]
                },
            ) { Text("Borrar") }
            Button(onClick = { onApply(order, chosen) }) { Text("Listo") }
        }
    }
}
