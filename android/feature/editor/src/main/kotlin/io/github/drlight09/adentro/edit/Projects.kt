package io.github.drlight09.adentro.edit

import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Videos en edición. [refresh] cambia al abrir o cerrar el editor para volver a leer la lista. */
@Composable
fun ProjectsScreen(refresh: Any?, onOpen: (Uri) -> Unit) {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    val drafts by produceState<List<DraftEntry>?>(null, refresh, changes) {
        value = withContext(Dispatchers.IO) { Drafts.list(context) }
        delay(800) // el último autoguardado llega un poco después de cerrar
        value = withContext(Dispatchers.IO) { Drafts.list(context) }
    }
    var renaming by remember { mutableStateOf<DraftEntry?>(null) }
    var deleting by remember { mutableStateOf<DraftEntry?>(null) }

    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
        item { Text("Proyectos", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineMedium) }
        if (drafts?.isEmpty() == true) item { Text("Aquí aparecen los videos que edites.", Modifier.padding(16.dp)) }
        items(drafts.orEmpty(), key = { it.file.name }) { draft ->
            val info by produceState<Pair<String, android.graphics.Bitmap?>?>(null, draft.uri) {
                value = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val name = runCatching {
                        resolver.query(draft.uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull()
                    (name ?: "Video no disponible") to runCatching { resolver.loadThumbnail(draft.uri, Size(192, 192), null) }.getOrNull()
                }
            }
            val title = draft.name ?: info?.first.orEmpty()
            ListItem(
                leadingContent = {
                    Box(Modifier.size(64.dp)) {
                        info?.second?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                },
                headlineContent = { Text(title) },
                supportingContent = {
                    Column {
                        Text(DateUtils.getRelativeTimeSpanString(draft.modified).toString())
                        Row {
                            TextButton(onClick = { renaming = draft }) { Text("Renombrar") }
                            TextButton(onClick = { deleting = draft }) { Text("Borrar") }
                        }
                    }
                },
                modifier = Modifier.clickable { onOpen(draft.uri) },
            )
        }
    }

    renaming?.let { draft ->
        var name by remember(draft) { mutableStateOf(draft.name.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Nombre del proyecto") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    Drafts.rename(draft, name.trim())
                    renaming = null
                    changes++
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancelar") } },
        )
    }
    deleting?.let { draft ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar este proyecto?") },
            text = { Text("Se borra el montaje. El video original no se toca.") },
            confirmButton = {
                TextButton(onClick = {
                    Drafts.delete(draft)
                    deleting = null
                    changes++
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}
