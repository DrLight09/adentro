package io.github.drlight09.adentro.duplicates.ui

import io.github.drlight09.adentro.ui.cachedState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.Formatter
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.drlight09.adentro.duplicates.Category
import io.github.drlight09.adentro.media.Media
import io.github.drlight09.adentro.media.MediaAccess
import io.github.drlight09.adentro.media.mediaAccess
import io.github.drlight09.adentro.media.visibleMedia
import io.github.drlight09.adentro.media.privacyKey
import io.github.drlight09.adentro.ui.MultiMediaPicker
import io.github.drlight09.adentro.media.trashRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_TRASH = 500

internal fun label(category: Category) = when (category) {
    Category.IDENTICAL -> "Idénticos"
    Category.SAME_CAPTURE -> "Misma toma"
    Category.FRAGMENT -> "Comparten un fragmento"
    Category.SIMILAR -> "Parecidos (no son duplicados seguros)"
    Category.DISTINCT -> "Distintos"
}

private fun report(state: ScanState, version: String) = buildString {
    appendLine("Adentro $version · detector de duplicados")
    appendLine("${state.step}: ${state.files} archivos, ${state.done}/${state.total} comparaciones, ${state.seconds} s")
    state.relations.filter { it.primary }.forEach {
        appendLine()
        appendLine("[${it.verdict.category}] ${it.a.name} (${it.a.size}) | ${it.b.name} (${it.b.size})")
        it.verdict.reasons.forEach { reason -> appendLine("  $reason") }
    }
    state.errors.forEach { appendLine("ERROR $it") }
    appendLine()
    state.notes.forEach { appendLine(it) }
}

/** Descarta lo que cambió después del análisis. */
private fun unchanged(context: Context, item: Item): Boolean = runCatching {
    context.contentResolver.query(
        item.uri, arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED), null, null, null,
    )!!.use { it.moveToFirst() && item.key.endsWith(":${it.getLong(0)}:${it.getLong(1)}") }
}.getOrDefault(false)

@Composable
fun DuplicatesScreen(onBack: () -> Unit) {
    val state by Scanner.state.collectAsStateWithLifecycle()
    var setup by rememberSaveable { mutableStateOf(!Scanner.state.value.running && Scanner.state.value.step.isEmpty()) }
    var left by rememberSaveable { mutableStateOf<String?>(null) }
    var right by rememberSaveable { mutableStateOf<String?>(null) }

    val pair = state.relations.firstOrNull { it.a.uri.toString() == left && it.b.uri.toString() == right }
    when {
        pair != null -> {
            BackHandler { left = null }
            CompareScreen(pair, state.marked, onBack = { left = null })
        }
        setup -> SetupScreen(onBack = onBack, onStarted = { setup = false }, hasResults = state.step.isNotEmpty())
        else -> Results(state, onBack, onNew = { setup = true }, onCompare = { a, b -> left = a.uri.toString(); right = b.uri.toString() })
    }
}

@Composable
private fun SetupScreen(onBack: () -> Unit, onStarted: () -> Unit, hasResults: Boolean) {
    val context = LocalContext.current
    val access = mediaAccess(context)
    val media by cachedState<List<Media>>("duplicados:lista:" + privacyKey(context), refresh = true) {
        withContext(Dispatchers.IO) { runCatching { visibleMedia(context) }.getOrDefault(emptyList()) }
    }
    var selected by remember { mutableStateOf(emptySet<Long>()) }

    fun begin(source: () -> List<Item>) {
        Scanner.start(context, source)
        onStarted()
    }
    fun beginAlbums() {
        val chosen = media.orEmpty().filter { it.albumId in selected }.map { it.toItem() }
        begin { chosen }
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { beginAlbums() }
    // Selector de Adentro: el de Android mostraría también los álbumes ocultos.
    var picking by remember { mutableStateOf(false) }
    if (picking) MultiMediaPicker(images = true, onDismiss = { picking = false }) { uris ->
        begin { Scanner.picked(context.applicationContext, uris) }
    }
    val notifyOnly = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val albums = remember(media) { media.orEmpty().groupBy { it.albumId }.values.sortedByDescending { it.size } }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            item {
                TextButton(onClick = onBack) { Text("Volver") }
                Text("Duplicados", style = MaterialTheme.typography.headlineMedium)
                if (hasResults) TextButton(onClick = onStarted) { Text("Ver los últimos resultados") }
                if (access == MediaAccess.NONE) Text("Da permiso a tus archivos desde la pestaña Galería.")
                if (access == MediaAccess.PARTIAL) Text("Acceso parcial: solo se analiza lo que autorizaste.")
                if (!context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                    Text("Las notificaciones están desactivadas: no podré avisarte al terminar. Actívalas en los ajustes de Android.")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = selected.isNotEmpty(), onClick = {
                        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else beginAlbums()
                    }) { Text("Analizar ${albums.filter { it.first().albumId in selected }.sumOf { it.size }}") }
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) notifyOnly.launch(Manifest.permission.POST_NOTIFICATIONS)
                        picking = true
                    }) { Text("Archivos sueltos") }
                }
                if (media == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(onClick = {
                    selected = if (selected.size == albums.size) emptySet() else albums.map { it.first().albumId }.toSet()
                }) { Text("Marcar o desmarcar todos los álbumes") }
            }
            items(albums, key = { it.first().albumId }) { list ->
                val id = list.first().albumId
                val cover by cachedState<android.graphics.Bitmap>("portada:${list.first().uri}") {
                    withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.loadThumbnail(list.first().uri, android.util.Size(160, 160), null) }.getOrNull()
                    }
                }
                Surface(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp))
                        .clickable { selected = if (id in selected) selected - id else selected + id },
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))) {
                            cover?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(list.first().albumName, style = MaterialTheme.typography.titleMedium)
                            Text("${list.size} archivos", style = MaterialTheme.typography.bodySmall)
                        }
                        Checkbox(checked = id in selected, onCheckedChange = { selected = if (it) selected + id else selected - id })
                    }
                }
            }
        }
    }
}

@Composable
internal fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text)
    }
}

@Composable
private fun Results(state: ScanState, onBack: () -> Unit, onNew: () -> Unit, onCompare: (Item, Item) -> Unit) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(state.running) { if (!state.running) clearDone(context) }
    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            Scanner.removed(Scanner.pending.toSet())
        }
        Scanner.pending = emptyList()
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            Scanner.restored()
            Toast.makeText(context, "Recuperados. Analiza de nuevo para verlos.", Toast.LENGTH_LONG).show()
        }
    }

    val byUri = remember(state.relations) { state.relations.flatMap { listOf(it.a, it.b) }.associateBy { it.uri } }
    val marked = state.marked.mapNotNull { byUri[it] }
    val emptied = state.groups.count { (keeper, members) -> (members.map { it.first } + keeper).all { it.uri in state.marked } }
    val bothSimilar = state.relations.count {
        it.primary && it.a.uri in state.marked && it.b.uri in state.marked &&
            (it.verdict.category == Category.SIMILAR || it.verdict.category == Category.FRAGMENT)
    }
    val identical = state.groups.flatMap { g -> g.second.filter { it.second == Category.IDENTICAL }.map { it.first } }
        .filter { it.trashable }
    val loose = state.relations.filter {
        it.primary && (it.verdict.category == Category.SIMILAR || it.verdict.category == Category.FRAGMENT)
    }.sortedBy { it.verdict.category }

    fun send() {
        val safe = marked.filter { it.trashable && unchanged(context, it) }.take(MAX_TRASH)
        if (safe.size < minOf(marked.size, MAX_TRASH)) {
            Toast.makeText(context, "Algunos archivos cambiaron y no se enviarán.", Toast.LENGTH_LONG).show()
        }
        if (safe.isEmpty()) return
        Scanner.pending = safe.map { it.uri }
        trash.launch(IntentSenderRequest.Builder(trashRequest(context.contentResolver, Scanner.pending, true)).build())
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Parejas que no son duplicados seguros") },
        text = { Text("Marcaste los dos archivos en $bothSimilar parejas parecidas o con un fragmento común. Perderías ambos.") },
        confirmButton = { TextButton(onClick = { confirm = false; send() }) { Text("Enviar igualmente") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Revisar") } },
    )

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Row {
                        TextButton(onClick = onBack) { Text("Volver") }
                        if (state.running) TextButton(onClick = Scanner::cancel) { Text("Cancelar") }
                        else TextButton(onClick = onNew) { Text("Nuevo análisis") }
                        TextButton(onClick = {
                            val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("Informe", report(state, version)))
                            Toast.makeText(context, "Informe copiado (incluye nombres de archivo)", Toast.LENGTH_SHORT).show()
                        }) { Text("Copiar informe") }
                    }
                    Text(state.step)
                    if (state.running) {
                        if (state.total > 0) LinearProgressIndicator(
                            progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth(),
                        ) else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Puedes salir: el análisis sigue en segundo plano.", style = MaterialTheme.typography.bodySmall)
                    } else Text("${state.files} archivos · ${state.groups.size} grupos · ${loose.size} parejas para mirar · ${state.seconds} s")
                    if (identical.isNotEmpty() && !state.running) OutlinedButton(onClick = { Scanner.mark(identical.map { it.uri }) }) {
                        Text("Marcar ${identical.size} copias idénticas")
                    }
                }
                items(state.groups, key = { "g" + it.first.uri }) { (keeper, members) ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)) {
                        val allIdentical = members.all { it.second == Category.IDENTICAL }
                        Text(if (allIdentical) "Idénticos" else "Misma toma", style = MaterialTheme.typography.titleMedium)
                        FileRow(keeper, "Conservar (propuesta)", state.marked) { onCompareIn(state, keeper, members.first().first, onCompare) }
                        members.forEach { (item, category) ->
                            FileRow(item, label(category), state.marked) { onCompareIn(state, keeper, item, onCompare) }
                        }
                        if (!state.running && members.any { it.first.trashable }) TextButton(onClick = {
                            Scanner.mark(members.map { it.first }.filter { it.trashable }.map { it.uri })
                        }) { Text("Marcar las demás") }
                    }
                }
                items(loose, key = { "p" + it.a.uri + it.b.uri }) { relation ->
                    val open = { onCompare(relation.a, relation.b) }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)) {
                        Text(label(relation.verdict.category), style = MaterialTheme.typography.titleMedium)
                        Text(relation.verdict.reasons.first(), style = MaterialTheme.typography.bodySmall)
                        FileRow(relation.a, "A", state.marked, open)
                        FileRow(relation.b, "B", state.marked, open)
                        TextButton(onClick = open) { Text("Comparar") }
                    }
                }
                items(state.errors) { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            if (!state.running && (marked.isNotEmpty() || state.trashed.isNotEmpty())) Column(Modifier.padding(16.dp)) {
                if (emptied > 0) Text("En $emptied grupos marcaste todas las copias. Deja al menos una.", color = MaterialTheme.colorScheme.error)
                if (marked.isNotEmpty()) Button(enabled = emptied == 0, onClick = { if (bothSimilar > 0) confirm = true else send() }) {
                    val bytes = Formatter.formatShortFileSize(context, marked.sumOf { it.size })
                    Text("Mover ${marked.size} a la papelera ($bytes)")
                }
                if (state.trashed.isNotEmpty()) TextButton(onClick = {
                    restore.launch(IntentSenderRequest.Builder(trashRequest(context.contentResolver, state.trashed, false)).build())
                }) { Text("Deshacer: recuperar ${state.trashed.size}") }
            }
        }
    }
}

private fun onCompareIn(state: ScanState, keeper: Item, other: Item, open: (Item, Item) -> Unit) {
    state.relations.firstOrNull { setOf(it.a.uri, it.b.uri) == setOf(keeper.uri, other.uri) }?.let { open(it.a, it.b) }
}

@Composable
private fun FileRow(item: Item, note: String, marked: Set<Uri>, onOpen: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.trashable) Checkbox(checked = item.uri in marked, onCheckedChange = { Scanner.toggle(item.uri) })
        Preview(item)
        Column {
            Text(item.name, style = MaterialTheme.typography.bodyMedium)
            Text("${Formatter.formatShortFileSize(context, item.size)} · ${item.album}", style = MaterialTheme.typography.bodySmall)
            Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Preview(item: Item) {
    val resolver = LocalContext.current.contentResolver
    val bitmap by cachedState<Bitmap>("dup:${item.uri}") {
        withContext(Dispatchers.IO) {
            runCatching { resolver.loadThumbnail(item.uri, Size(256, 256), null) }.getOrNull()
        }
    }
    Box(Modifier.size(88.dp)) {
        bitmap?.let { Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}
