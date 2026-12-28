package io.github.drlight09.adentro.gallery

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.drlight09.adentro.media.LibraryViewModel
import io.github.drlight09.adentro.media.Media
import io.github.drlight09.adentro.media.MediaAccess
import io.github.drlight09.adentro.media.mediaPermissions
import io.github.drlight09.adentro.media.trashRequest

@Composable
fun GalleryScreen(onOpenSettings: () -> Unit, library: LibraryViewModel = viewModel()) {
    val state by library.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { library.refresh() }
    var albums by rememberSaveable { mutableStateOf(false) }
    var album by rememberSaveable { mutableStateOf<Long?>(null) }
    val photosGrid = rememberLazyGridState()
    var selection by remember { mutableStateOf(emptySet<Long>()) }
    val chosen = state.items.filter { it.id in selection }
    val toggle = { media: Media -> selection = if (media.id in selection) selection - media.id else selection + media.id }
    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) selection = emptySet()
        library.refresh()
    }

    // Al volver a la app: el permiso o los archivos pueden haber cambiado.
    LifecycleResumeEffect(Unit) {
        library.refresh()
        onPauseOrDispose { }
    }
    BackHandler(enabled = album != null) { album = null }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !albums, onClick = { albums = false; album = null }, label = { Text("Fotos") })
            FilterChip(selected = albums, onClick = { albums = true; album = null }, label = { Text("Álbumes") })
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            TextButton(onClick = onOpenSettings) { Text("Ajustes") }
        }
        if (chosen.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${chosen.size} elegidos", Modifier.weight(1f))
            TextButton(onClick = { share(context, chosen) }) { Text("Compartir") }
            TextButton(onClick = {
                val uris = chosen.take(500).map { it.uri }
                trash.launch(IntentSenderRequest.Builder(trashRequest(context.contentResolver, uris, true)).build())
            }) { Text("Papelera") }
            TextButton(onClick = { selection = emptySet() }) { Text("Cancelar") }
        }
        if (state.loading && state.items.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Message(it, "Reintentar") { library.refresh() } }

        if (state.access == MediaAccess.NONE) {
            Message("Adentro necesita permiso para mostrar tus fotos y videos. Todo se procesa en el teléfono.", "Dar permiso") {
                ask.launch(mediaPermissions())
            }
            TextButton(onClick = { openAppSettings(context) }) { Text("Abrir ajustes de Android") }
            return@Column
        }
        if (state.access == MediaAccess.PARTIAL) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Acceso parcial: solo ves lo que autorizaste.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { ask.launch(mediaPermissions()) }) { Text("Cambiar") }
            }
        }
        if (!state.loading && state.error == null && state.items.isEmpty()) {
            Text("No hay fotos ni videos.", Modifier.padding(16.dp))
        }

        val selected = album
        when {
            selected != null -> {
                val items = remember(state.items, selected) { state.items.filter { it.albumId == selected } }
                TextButton(onClick = { album = null }) { Text("← ${items.firstOrNull()?.albumName ?: "Álbumes"}") }
                MediaGrid(items, rememberLazyGridState(), selection, onOpen = { open(context, it) }, onSelect = toggle)
            }
            albums -> AlbumList(state.items) { album = it }
            else -> MediaGrid(state.items, photosGrid, selection, onOpen = { open(context, it) }, onSelect = toggle)
        }
    }
}

@Composable
private fun AlbumList(items: List<Media>, onSelect: (Long) -> Unit) {
    val albums = remember(items) { items.groupBy { it.albumId }.values.sortedByDescending { it.first().dateMillis } }
    LazyColumn(Modifier.fillMaxSize()) {
        items(albums, key = { it.first().albumId }) { list ->
            val cover = list.first()
            ListItem(
                leadingContent = { Thumbnail(cover, Modifier.thumbnailSize()) },
                headlineContent = { Text(cover.albumName) },
                supportingContent = { Text("${list.size} elementos") },
                modifier = Modifier.clickableRow { onSelect(cover.albumId) },
            )
        }
    }
}

@Composable
private fun Message(text: String, action: String, onClick: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text)
        Button(onClick = onClick) { Text(action) }
    }
}

private fun open(context: Context, media: Media) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(media.uri, media.mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No hay ninguna app que abra este archivo.", Toast.LENGTH_SHORT).show()
    }
}

private fun share(context: Context, items: List<Media>) {
    val uris = ArrayList(items.take(100).map { it.uri })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE)
        .setType(if (items.all { it.isVideo }) "video/*" else if (items.none { it.isVideo }) "image/*" else "*/*")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Compartir"))
}

private fun openAppSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}
