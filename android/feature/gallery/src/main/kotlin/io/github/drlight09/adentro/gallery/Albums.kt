@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package io.github.drlight09.adentro.gallery

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.media.Media

private fun prefs(context: Context) = context.getSharedPreferences("albumes", 0)

private fun ids(context: Context, key: String) =
    prefs(context).getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

/** Álbumes que Adentro no muestra. No toca los archivos. */
fun hiddenAlbums(context: Context): Set<Long> = ids(context, "ocultos")

@Composable
internal fun AlbumsView(items: List<Media>, hidden: Set<Long>, onHidden: (Set<Long>) -> Unit, onOpen: (Long) -> Unit) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(ids(context, "fijados")) }
    var covers by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<List<Media>?>(null) }
    var picking by remember { mutableStateOf<List<Media>?>(null) }
    fun store(key: String, value: Set<Long>) = prefs(context).edit().putStringSet(key, value.map { it.toString() }.toSet()).apply()
    fun setHidden(value: Set<Long>) { store("ocultos", value); onHidden(value) }
    fun cover(list: List<Media>): Media {
        val id = prefs(context).getLong("portada_" + list.first().albumId, -1L)
        return list.firstOrNull { it.id == id } ?: list.first()
    }
    BackHandler(enabled = showHidden) { showHidden = false }

    val albums = remember(items, kind, query, order, pinned, hidden, showHidden) {
        val found = items.filter { kind == 0 || it.isVideo == (kind == 2) }.groupBy { it.albumId }.values
            .filter { (it.first().albumId in hidden) == showHidden && it.first().albumName.contains(query.trim(), ignoreCase = true) }
        val sorted = when (order) {
            1 -> found.sortedBy { it.first().albumName.lowercase() }
            2 -> found.sortedByDescending { it.size }
            else -> found.sortedByDescending { list -> list.maxOf { it.dateMillis } }
        }
        sorted.sortedByDescending { it.first().albumId in pinned }
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
            placeholder = { Text("Buscar álbum") }, shape = RoundedCornerShape(28.dp))
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Todos", "Fotos", "Videos").forEachIndexed { i, name -> FilterChip(kind == i, { kind = i }, { Text(name) }) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { order = (order + 1) % 3 }) { Text("Orden: " + listOf("recientes", "nombre", "cantidad")[order]) }
            TextButton(onClick = { showHidden = !showHidden }) { Text(if (showHidden) "← Volver" else "Ocultos · ${hidden.size}") }
        }
        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items(albums, key = { it.first().albumId }) { list ->
                val id = list.first().albumId
                Column(Modifier.combinedClickable(onClick = { if (showHidden) menu = list else onOpen(id) }, onLongClick = { menu = list })) {
                    key(covers) { Thumbnail(cover(list), Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(18.dp))) }
                    Text(list.first().albumName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text((if (id in pinned) "Fijado · " else "") + "${list.size} elementos", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    menu?.let { list ->
        val id = list.first().albumId
        ModalBottomSheet(onDismissRequest = { menu = null }) {
            Text(list.first().albumName, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleMedium)
            @Composable
            fun option(name: String, action: () -> Unit) =
                Text(name, Modifier.fillMaxWidth().clickable { menu = null; action() }.padding(horizontal = 24.dp, vertical = 16.dp))
            option(if (id in pinned) "Dejar de fijar" else "Fijar arriba") {
                pinned = if (id in pinned) pinned - id else pinned + id
                store("fijados", pinned)
            }
            option("Cambiar portada") { picking = list }
            option(if (id in hidden) "Mostrar álbum" else "Ocultar álbum") { setHidden(if (id in hidden) hidden - id else hidden + id) }
            Spacer(Modifier.height(24.dp))
        }
    }

    picking?.let { list ->
        ModalBottomSheet(onDismissRequest = { picking = null }) {
            Text("Toca la nueva portada", Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.fillMaxWidth().height(420.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(list, key = { it.id }) { media ->
                    Thumbnail(media, Modifier.aspectRatio(1f).clickable {
                        prefs(context).edit().putLong("portada_" + media.albumId, media.id).apply()
                        covers++
                        picking = null
                    })
                }
            }
        }
    }
}
