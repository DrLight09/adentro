package io.github.drlight09.adentro.edit

import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import android.net.Uri
import io.github.drlight09.adentro.media.privacyKey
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

/** Lo último que se mostró: al volver a la pantalla sale al instante y se actualiza por detrás. */
private object ProjectCache {
    var drafts: List<DraftEntry>? = null
    /** Con qué álbumes ocultos se leyó [drafts]. */
    var privacy = ""
    val info = java.util.concurrent.ConcurrentHashMap<String, Triple<String, android.graphics.Bitmap?, Boolean>>()
}

private suspend fun loadInfo(context: android.content.Context, draft: DraftEntry) = withContext(Dispatchers.IO) {
    val name = runCatching {
        context.contentResolver.query(draft.uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
    val broken = !draft.uris.all { canRead(context, it) }
    val cover = if (broken) null else videoThumbnail(context, draft.uri)
        ?: android.graphics.BitmapFactory.decodeFile(coverFile(draft.file).path)
    Triple(name ?: "Video", cover, broken).also { ProjectCache.info[draft.file.path] = it }
}

/** Al abrir la app: deja listos títulos y portadas antes de entrar a Proyectos. */
suspend fun preloadProjects(context: android.content.Context) {
    val privacy = privacyKey(context)
    val drafts = withContext(Dispatchers.IO) { Drafts.list(context) }
    ProjectCache.drafts = drafts
    ProjectCache.privacy = privacy
    drafts.take(30).forEach { runCatching { loadInfo(context, it) } }
}

/** Videos en edición. [refresh] cambia al abrir o cerrar el editor para volver a leer la lista. */
@Composable
fun ProjectsScreen(refresh: Any?, onOpen: (Uri, String) -> Unit) {
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    val privacy = privacyKey(context)
    val drafts by produceState(ProjectCache.drafts.takeIf { ProjectCache.privacy == privacy }, refresh, changes, privacy) {
        value = withContext(Dispatchers.IO) { Drafts.list(context) }
        delay(800) // el último autoguardado llega un poco después de cerrar
        value = withContext(Dispatchers.IO) { Drafts.list(context) }
        ProjectCache.drafts = value
        ProjectCache.privacy = privacy
    }
    var renaming by remember { mutableStateOf<DraftEntry?>(null) }
    var deleting by remember { mutableStateOf<DraftEntry?>(null) }

    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
        item { Text("Proyectos", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineMedium) }
        if (drafts?.isEmpty() == true) item { Text("Aquí aparecen los videos que edites.", Modifier.padding(16.dp)) }
        items(drafts.orEmpty(), key = { it.file.name }) { draft ->
            // Nombre, portada y si siguen todos sus videos.
            val info by produceState(ProjectCache.info[draft.file.path], draft.uris, refresh) {
                value = loadInfo(context, draft)
            }
            val broken = info?.third == true
            val title = draft.name ?: info?.first.orEmpty()
            var menu by remember { mutableStateOf(false) }
            androidx.compose.material3.Surface(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).clickable { if (broken) deleting = draft else onOpen(draft.uri, draft.file.nameWithoutExtension) },
                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer,
            ) {
                androidx.compose.foundation.layout.Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))) {
                        if (broken) Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF3A1D20)), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Icon(AppIcons.Warning, "Con problemas", tint = androidx.compose.ui.graphics.Color(0xFFFF6B6B))
                        }
                        info?.second?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(title, maxLines = 2)
                        if (broken) Text("Video no encontrado", color = androidx.compose.ui.graphics.Color(0xFFFF6B6B))
                        Text(DateUtils.getRelativeTimeSpanString(draft.modified).toString(), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    }
                    Box {
                        TextButton(onClick = { menu = true }) { Icon(AppIcons.More, "Más opciones") }
                        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                            androidx.compose.material3.DropdownMenuItem({ Text("Renombrar") }, { menu = false; renaming = draft })
                            androidx.compose.material3.DropdownMenuItem({ Text("Borrar") }, { menu = false; deleting = draft })
                        }
                    }
                }
            }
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
            text = {
                val lost = produceState(false, draft) { value = withContext(Dispatchers.IO) { !draft.uris.all { canRead(context, it) } } }.value
                Text((if (lost) "No encuentro el video de este proyecto: se movió, se borró o ya no hay permiso para leerlo. " else "") +
                    "Se borra el montaje. Ningún video original se toca.")
            },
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
