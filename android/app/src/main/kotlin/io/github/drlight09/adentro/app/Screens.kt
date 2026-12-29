package io.github.drlight09.adentro.app

import androidx.compose.foundation.clickable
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
    "Editar video" to "Cortar, unir y cambiar velocidad (en prueba). Combinar, comprimir y convertir: después",
    "Editar imagen" to "Recortar, mejorar y convertir (etapa 6)",
    "Privacidad" to "Ver y quitar metadatos (etapa 6)",
    "Documentos" to "PDF, SVG y Markdown: en la versión web",
)

@Composable
fun ToolsScreen(onDuplicates: () -> Unit, onEditVideo: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
        item { Text("Herramientas", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineMedium) }
        items(tools) { (title, detail) ->
            ListItem(
                headlineContent = { Text(title) },
                supportingContent = { Text(detail) },
                modifier = when (title) {
                    "Liberar espacio" -> Modifier.clickable(onClick = onDuplicates)
                    "Editar video" -> Modifier.clickable(onClick = onEditVideo)
                    else -> Modifier
                },
            )
            HorizontalDivider()
        }
    }
}

@Composable
fun Placeholder(title: String, message: String) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(message)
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
            listOf(ThemeMode.SYSTEM to "Igual que el teléfono", ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Oscuro")
                .forEach { (value, label) ->
                    Row(Modifier.fillMaxWidth().clickable { onModeChange(value) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == value, onClick = { onModeChange(value) })
                        Text(label)
                    }
                }
            Text("Versión $version", Modifier.padding(top = 24.dp))
        }
    }
}
