package io.github.drlight09.adentro.ui

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Item(val uri: Uri, val album: String, val video: Boolean, val ms: Long, val bytes: Long)

private fun load(context: Context, images: Boolean): List<Item> {
    val files = MediaStore.Files.getContentUri("external")
    val columns = arrayOf("_id", "bucket_display_name", "media_type", "duration", "_size")
    val types = if (images) "media_type IN (1, 3)" else "media_type = 3"
    return runCatching {
        context.contentResolver.query(files, columns, types, null, "date_added DESC")?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val video = c.getInt(2) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    add(Item(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1) ?: "Otros", video, c.getLong(3), c.getLong(4)))
                }
            }
        }
    }.getOrNull().orEmpty()
}

/** Selector propio, a pantalla completa: sustituye al administrador de archivos del sistema. */
@Composable
fun MediaPicker(images: Boolean = false, onDismiss: () -> Unit, onPick: (Uri) -> Unit) {
    val context = LocalContext.current
    val all by produceState<List<Item>?>(null) { value = withContext(Dispatchers.IO) { load(context, images) } }
    var album by remember { mutableStateOf<String?>(null) }
    var bySize by remember { mutableStateOf(false) }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onDismiss) { Text("Volver") }
                    Spacer(Modifier.weight(1f))
                    TextButton({ bySize = !bySize }) { Text(if (bySize) "Más pesados" else "Recientes") }
                    Box {
                        var open by remember { mutableStateOf(false) }
                        TextButton({ open = true }) { Text(album ?: "Todos los álbumes") }
                        DropdownMenu(open, { open = false }) {
                            (listOf<String?>(null) + all.orEmpty().map { it.album }.distinct()).forEach { name ->
                                DropdownMenuItem({ Text(name ?: "Todos los álbumes") }, { album = name; open = false })
                            }
                        }
                    }
                }
                val shown = remember(all, album, bySize) {
                    all.orEmpty().filter { album == null || it.album == album }
                        .let { list -> if (bySize) list.sortedByDescending { it.bytes } else list }
                }
                if (all != null && shown.isEmpty())
                    Text("No hay archivos. Revisa el permiso de acceso desde la Galería.", Modifier.padding(16.dp))
                LazyVerticalGrid(
                    GridCells.Adaptive(108.dp), Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(shown, key = { it.uri.toString() }) { item ->
                        val picture by produceState<android.graphics.Bitmap?>(null, item.uri) {
                            value = withContext(Dispatchers.IO) {
                                runCatching { context.contentResolver.loadThumbnail(item.uri, Size(384, 384), null) }.getOrNull()
                            }
                        }
                        Box(Modifier.aspectRatio(1f).clickable { onPick(item.uri); onDismiss() }) {
                            picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            val time = if (item.video) "%d:%02d · ".format(item.ms / 60000, item.ms / 1000 % 60) else ""
                            Text(
                                time + "%.1f MB".format(item.bytes / 1_000_000.0),
                                Modifier.align(Alignment.BottomEnd).background(Color(0x99000000)).padding(horizontal = 4.dp),
                                color = Color.White, style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
