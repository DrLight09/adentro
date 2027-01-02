package io.github.drlight09.adentro.ui

import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.max
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Barra flotante con un indicador que se desliza y se estira: el borde que va adelante corre más
 * que el de atrás y luego se juntan.
 */
@Composable
fun FloatingTabs(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
    itemWidth: Dp,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 48.dp,
    content: @Composable (index: Int) -> Unit,
) {
    // Mientras se mantiene presionada, la burbuja va donde esté el dedo.
    var finger by remember { mutableStateOf<Float?>(null) }
    val select by rememberUpdatedState(onSelect)
    val widthPx = with(LocalDensity.current) { itemWidth.toPx() }
    val target = finger?.let { with(LocalDensity.current) { (it - widthPx / 2).coerceIn(0f, widthPx * (count - 1)).toDp() } }
        ?: (itemWidth * current)
    // Un borde corre más que el otro: la burbuja se estira al moverse y luego se recoge.
    val lead by animateDpAsState(target, spring(0.8f, Spring.StiffnessMedium), label = "adelante")
    val trail by animateDpAsState(target, spring(0.9f, Spring.StiffnessMediumLow), label = "atrás")
    val grow by animateFloatAsState(if (finger != null) 1.12f else 1f, spring(0.6f), label = "tamaño")
    val ink = MaterialTheme.colorScheme.onSurface

    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
        Box(Modifier.padding(6.dp)) {
            Box(
                Modifier.offset(x = min(lead, trail))
                    .size(itemWidth + (max(lead, trail) - min(lead, trail)), itemHeight)
                    .graphicsLayer { scaleX = grow; scaleY = grow }
                    .background(ink.copy(alpha = if (finger != null) 0.24f else 0.13f), CircleShape),
            )
            Row(
                Modifier.pointerInput(count, widthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var x = down.position.x
                        finger = x
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            x = change.position.x
                            // Se elige donde se suelta.
                            if (change.changedToUp()) {
                                change.consume()
                                select((x / widthPx).toInt().coerceIn(0, count - 1))
                                break
                            }
                            if (!change.pressed) break
                            change.consume()
                            finger = x
                        }
                        finger = null
                    }
                },
            ) {
                repeat(count) { index ->
                    Box(
                        Modifier.size(itemWidth, itemHeight).semantics {
                            role = Role.Tab
                            selected = index == current
                            onClick { select(index); true }
                        },
                        contentAlignment = Alignment.Center,
                    ) { content(index) }
                }
            }
        }
    }
}
