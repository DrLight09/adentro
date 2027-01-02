package io.github.drlight09.adentro.app

import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.ui.ThemeMode

private val tools = listOf(
    "Liberar espacio" to "Buscar y revisar duplicados",
    "Comparar" to "Ver dos videos o imágenes lado a lado, con cortina o alternando",
    "Editar video" to "Cortar, unir y cambiar velocidad ",
    "Comprimir o convertir video" to "Reducir el peso o pasar a MP4",
    "Editar imagen" to "Recortar, mejorar y convertir (próximamente)",
    "Privacidad" to "Ver y quitar metadatos (próximamente)",
    "Documentos" to "PDF, SVG y Markdown: en la versión web",
)

/** Símbolo y tono de cada tarjeta. */
private fun mark(title: String): Pair<Int, Float> = when (title) {
    "Liberar espacio" -> R.drawable.ic_tool_clean to 145f
    "Comparar" -> R.drawable.ic_tool_compare to 275f
    "Editar video" -> R.drawable.ic_tool_edit to 215f
    "Comprimir o convertir video" -> R.drawable.ic_tool_compress to 30f
    else -> R.drawable.ic_tools to 220f
}

@Composable
fun ToolsScreen(onDuplicates: () -> Unit, onCompare: () -> Unit, onEditVideo: () -> Unit, onCompress: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
        item { Text("Herramientas", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineMedium) }
        items(tools) { (title, detail) ->
            val action = when (title) {
                "Liberar espacio" -> onDuplicates
                "Comparar" -> onCompare
                "Editar video" -> onEditVideo
                "Comprimir o convertir video" -> onCompress
                else -> null
            }
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(22.dp)).clickable(enabled = action != null) { action?.invoke() },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (icon, hue) = mark(title)
                    androidx.compose.foundation.layout.Box(
                        Modifier.padding(end = 14.dp).size(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(androidx.compose.ui.graphics.Color.hsl(hue, 0.45f, if (action != null) 0.35f else 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(
                            androidx.compose.ui.res.painterResource(icon), null,
                            Modifier.size(28.dp), tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (action != null) Icon(AppIcons.Next, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(mode: ThemeMode, onModeChange: (ThemeMode) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(16.dp)) {
            TextButton(onClick = onBack) { Text("Volver") }
            Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
            Text("Tema", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                listOf(ThemeMode.SYSTEM to "Teléfono", ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Oscuro").forEach { (value, label) ->
                    androidx.compose.material3.FilterChip(mode == value, { onModeChange(value) }, { Text(label) })
                }
            }
            Text("Versión $version", Modifier.padding(top = 24.dp))
        }
    }
}
