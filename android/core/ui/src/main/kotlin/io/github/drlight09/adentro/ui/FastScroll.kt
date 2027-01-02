package io.github.drlight09.adentro.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Barra para saltar por una cuadrícula larga: se agarra el tirador y se arrastra. */
@Composable
fun FastScroll(state: LazyGridState, modifier: Modifier = Modifier) {
    val total = state.layoutInfo.totalItemsCount
    val visible = state.layoutInfo.visibleItemsInfo.size
    if (visible == 0 || total <= visible * 2) return
    val last = total - visible
    val scope = rememberCoroutineScope()
    var dragged by remember { mutableStateOf<Float?>(null) }
    BoxWithConstraints(modifier.fillMaxHeight().width(40.dp)) {
        val thumb = 56.dp
        val range = with(LocalDensity.current) { (maxHeight - thumb).toPx() }.coerceAtLeast(1f)
        val fraction = dragged ?: (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f)
        val current by rememberUpdatedState(fraction)
        Box(
            Modifier.offset { IntOffset(0, (current * range).roundToInt()) }
                .size(40.dp, thumb)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
                .draggable(
                    rememberDraggableState { delta ->
                        val next = ((dragged ?: current) + delta / range).coerceIn(0f, 1f)
                        dragged = next
                        scope.launch { state.scrollToItem((next * last).roundToInt()) }
                    },
                    Orientation.Vertical,
                    onDragStarted = { dragged = current },
                    onDragStopped = { dragged = null },
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Dos puntas redondeadas: arriba y abajo.
            val ink = MaterialTheme.colorScheme.onPrimary
            Canvas(Modifier.size(20.dp, 24.dp)) {
                val w = size.width
                val h = size.height
                val stroke = 2.2.dp.toPx()
                listOf(h * 0.34f to h * 0.12f, h * 0.66f to h * 0.88f).forEach { (base, tip) ->
                    drawLine(ink, Offset(w * 0.22f, base), Offset(w * 0.5f, tip), stroke, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.5f, tip), Offset(w * 0.78f, base), stroke, StrokeCap.Round)
                }
            }
        }
    }
}
