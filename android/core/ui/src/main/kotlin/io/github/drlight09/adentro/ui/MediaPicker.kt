package io.github.drlight09.adentro.ui

import io.github.drlight09.adentro.media.visibleMedia
import io.github.drlight09.adentro.media.AlbumPrivacy
import io.github.drlight09.adentro.media.privacyKey
import io.github.drlight09.adentro.media.Thumbnails
import io.github.drlight09.adentro.media.Media
import android.content.Context
import android.net.Uri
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

private val lists = java.util.concurrent.ConcurrentHashMap<String, List<Media>>()

private fun load(context: Context, images: Boolean): List<Media> =
    runCatching { visibleMedia(context) }.getOrDefault(emptyList()).filter { images || it.isVideo }

/** Selector propio, a pantalla completa: sustituye al administrador de archivos del sistema. */
@Composable
fun MediaPicker(images: Boolean = false, onDismiss: () -> Unit, onPick: (Uri) -> Unit) =
    Picker(images, onDismiss, emptySet()) { onPick(it); onDismiss() }

/** El mismo selector para varios archivos: se marcan y se confirman. */
@Composable
fun MultiMediaPicker(images: Boolean = false, onDismiss: () -> Unit, onPick: (List<Uri>) -> Unit) {
    var chosen by remember { mutableStateOf(emptySet<Uri>()) }
    Picker(
        images, onDismiss, chosen,
        confirm = { if (chosen.isNotEmpty()) Button({ onPick(chosen.toList()); onDismiss() }, Modifier.fillMaxWidth().padding(12.dp)) { Text("Elegir ${chosen.size}") } },
    ) { chosen = if (it in chosen) chosen - it else chosen + it }
}

@Composable
private fun Picker(
    images: Boolean, onDismiss: () -> Unit, marked: Set<Uri>,
    confirm: @Composable () -> Unit = {}, onTap: (Uri) -> Unit,
) {
    val context = LocalContext.current
    // La clave cambia al ocultar o mostrar: nunca sale una lista guardada de antes.
    val hidden by AlbumPrivacy.changes(context).collectAsState()
    val key = "$images:" + remember(hidden) { privacyKey(context) }
    val all by produceState(lists[key], key) { value = withContext(Dispatchers.IO) { load(context, images).also { lists[key] = it } } }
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
                            (listOf<String?>(null) + all.orEmpty().map { it.albumName }.distinct()).forEach { name ->
                                DropdownMenuItem({ Text(name ?: "Todos los álbumes") }, { album = name; open = false })
                            }
                        }
                    }
                }
                val shown = remember(all, album, bySize) {
                    all.orEmpty().filter { album == null || it.albumName == album }
                        .let { list -> if (bySize) list.sortedByDescending { it.size } else list }
                }
                if (all != null && shown.isEmpty())
                    Text("No hay archivos. Revisa el permiso de acceso desde la Galería.", Modifier.padding(16.dp))
                val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyVerticalGrid(
                    GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), state = grid,
                    horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(shown, key = { it.uri.toString() }) { item ->
                        // Mismas miniaturas que la galería: lo que ya se vio allí sale al instante.
                        val picture by produceState(Thumbnails.cached(item, 384), item.id, item.modifiedSeconds) {
                            value = Thumbnails.load(context.contentResolver, item, 384)
                        }
                        Box(Modifier.aspectRatio(1f).clickable { onTap(item.uri) }) {
                            picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            if (item.uri in marked) Box(Modifier.fillMaxSize().background(Color(0x66000000))) {
                                Icon(AppIcons.Check, "Elegido", Modifier.align(Alignment.Center), tint = Color.White)
                            }
                            val time = if (item.isVideo) "%d:%02d · ".format(item.durationMs / 60000, item.durationMs / 1000 % 60) else ""
                            Text(
                                time + "%.1f MB".format(item.size / 1_000_000.0),
                                Modifier.align(Alignment.BottomEnd).background(Color(0x99000000)).padding(horizontal = 4.dp),
                                color = Color.White, style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                FastScroll(grid, Modifier.align(Alignment.CenterEnd))
                }
                confirm()
            }
        }
    }
}
