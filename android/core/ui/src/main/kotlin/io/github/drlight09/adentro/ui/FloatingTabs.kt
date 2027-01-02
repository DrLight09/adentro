package io.github.drlight09.adentro.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    selected: Int,
    onSelect: (Int) -> Unit,
    itemWidth: Dp,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 48.dp,
    content: @Composable (index: Int) -> Unit,
) {
    val move = updateTransition(selected, label = "pestaña")
    val start by move.animateDp(
        transitionSpec = {
            spring(0.8f, if (targetState > initialState) Spring.StiffnessLow else Spring.StiffnessMedium)
        },
        label = "inicio",
    ) { itemWidth * it }
    val end by move.animateDp(
        transitionSpec = {
            spring(0.8f, if (targetState > initialState) Spring.StiffnessMedium else Spring.StiffnessLow)
        },
        label = "fin",
    ) { itemWidth * (it + 1) }

    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
        Box(Modifier.padding(6.dp)) {
            Box(
                Modifier.offset(x = start).size((end - start).coerceAtLeast(0.dp), itemHeight)
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            )
            Row {
                repeat(count) { index ->
                    Box(
                        Modifier.size(itemWidth, itemHeight).clip(CircleShape)
                            .selectable(selected = index == selected, role = Role.Tab) { onSelect(index) },
                        contentAlignment = Alignment.Center,
                    ) { content(index) }
                }
            }
        }
    }
}
