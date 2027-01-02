@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
package io.github.drlight09.adentro.gallery

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import io.github.drlight09.adentro.media.setHiddenAlbums
import io.github.drlight09.adentro.media.hiddenAlbums
import io.github.drlight09.adentro.media.deleteOwnAlbum
import io.github.drlight09.adentro.media.AlbumPrivacy
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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


/** Dónde estaba al salir a ver las fotos, para volver al mismo álbum. */
private var lastPath = emptyList<Long>()

/** Un álbum del teléfono o uno propio, que solo agrupa otros. */
private class Node(val id: Long, val name: String, val own: Boolean, val files: List<Media>)

@Composable
internal fun AlbumsView(items: List<Media>, concealedItems: List<Media>, query: String?, order: Int, create: Boolean, onCreate: () -> Unit, onOpen: (Long, Rect?) -> Unit) {
    // Dónde está cada álbum en pantalla, para abrirlo desde su sitio.
    val spots = remember { HashMap<Long, Rect>() }
    val context = LocalContext.current
    val store = remember { prefs(context) }
    var version by remember { mutableIntStateOf(0) }
    var path by remember { mutableStateOf(lastPath) }
    // Sin rememberSaveable: al salir de la pantalla se vuelve a bloquear.
    var showHidden by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<Node?>(null) }
    var picking by remember { mutableStateOf<Node?>(null) }
    var moving by remember { mutableStateOf<Node?>(null) }
    var naming by remember { mutableStateOf<String?>(null) }
    val unlock = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { if (it.resultCode == android.app.Activity.RESULT_OK) showHidden = true }

    // «Nuevo álbum» se pide desde el menú de arriba.
    LaunchedEffect(create) {
        if (create) {
            naming = ""
            onCreate()
        }
    }

    // Marcados por el usuario y, aparte, todo lo que por eso no se muestra.
    val concealed by AlbumPrivacy.changes(context).collectAsState()
    val hidden = remember(version, concealed) { hiddenAlbums(context) }
    val pinned = remember(version) { ids(context, "fijados") }
    val nodes = remember(items, concealedItems, version) {
        val real = (items + concealedItems).groupBy { it.albumId }.map { (id, files) -> Node(id, files.first().albumName, false, files) }
        val own = ids(context, "propios").map { Node(it, store.getString("nombre_$it", null) ?: "Álbum", true, emptyList()) }
        (own + real).associateBy { it.id }
    }
    // Un álbum metido en otro que ya no existe vuelve al inicio.
    fun parent(id: Long): Long? = store.getLong("dentro_$id", 0L).takeIf { it != 0L && it in nodes }
    fun children(id: Long) = nodes.values.filter { parent(it.id) == id && (showHidden || it.id !in concealed) }
    fun files(node: Node): List<Media> = node.files + children(node.id).flatMap { files(it) }
    fun within(id: Long, ancestor: Long): Boolean = id == ancestor || parent(id)?.let { within(it, ancestor) } == true
    fun sorted(list: List<Node>) = when (order) {
        1 -> list.sortedBy { it.name.lowercase() }
        2 -> list.sortedByDescending { files(it).size }
        else -> list.sortedByDescending { node -> files(node).maxOfOrNull { it.dateMillis } ?: Long.MAX_VALUE }
    }
    fun save(change: android.content.SharedPreferences.Editor.() -> Unit) {
        store.edit().apply(change).apply()
        version++
    }
    fun set(key: String, value: Set<Long>) = save { putStringSet(key, value.map { it.toString() }.toSet()) }
    fun go(value: List<Long>) { path = value; lastPath = value }
    fun cover(node: Node): Media? {
        val all = files(node)
        val id = store.getLong("portada_" + node.id, -1L)
        return all.firstOrNull { it.id == id } ?: all.maxByOrNull { it.dateMillis }
    }
    fun open(node: Node) {
        if (showHidden) menu = node
        else if (node.own || children(node.id).isNotEmpty()) go(path + node.id)
        else onOpen(node.id, spots[node.id])
    }
    fun secret() {
        // PIN, patrón o huella del teléfono; sin bloqueo de pantalla no hay qué pedir.
        @Suppress("DEPRECATION")
        val ask = context.getSystemService(android.app.KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent("Álbumes ocultos", "Confirma que eres tú")
        if (ask == null) showHidden = true else unlock.launch(ask)
    }

    val here = path.lastOrNull()?.takeIf { it !in concealed }?.let { nodes[it] }
    BackHandler(enabled = showHidden || here != null) { if (showHidden) showHidden = false else go(path.dropLast(1)) }

    val search = query?.trim().orEmpty()
    val shown = sorted(nodes.values.filter {
        when {
            showHidden -> it.id in hidden
            it.id in concealed -> false
            search.isNotEmpty() -> it.name.contains(search, ignoreCase = true)
            here != null -> parent(it.id) == here.id
            else -> parent(it.id) == null && it.id !in pinned
        }
    })
    val pins = if (showHidden || here != null || search.isNotEmpty()) emptyList()
        else sorted(nodes.values.filter { it.id in pinned && it.id !in concealed })

    @Composable
    fun picture(node: Node, modifier: Modifier) {
        val media = cover(node)
        if (media != null) key(media.id) { Thumbnail(media, modifier) }
        else Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }

    LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (here != null || showHidden) item(span = { GridItemSpan(maxLineSpan) }) {
            TextButton({ if (showHidden) showHidden = false else go(path.dropLast(1)) }) { Icon(AppIcons.Back, "Volver") }
        }
        if (pins.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Anclado", style = MaterialTheme.typography.headlineSmall) }
            items(pins, key = { "pin" + it.id }, span = { GridItemSpan(3) }) { node ->
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.onGloballyPositioned { spots[node.id] = it.boundsInRoot() }.combinedClickable(onClick = { open(node) }, onLongClick = { menu = node }).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        picture(node, Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)))
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${files(node).size}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            // Los ocultos no tienen botón: se entra manteniendo presionado este título.
            Text(if (showHidden) "Ocultos" else here?.name ?: "Álbumes",
                Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { secret() }),
                style = MaterialTheme.typography.headlineSmall)
        }
        if (here != null && here.files.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            FilledTonalButton({ onOpen(here.id, null) }, Modifier.fillMaxWidth()) { Text("Ver sus ${here.files.size} archivos") }
        }
        items(shown, key = { it.id }, span = { GridItemSpan(2) }) { node ->
            Column(Modifier.onGloballyPositioned { spots[node.id] = it.boundsInRoot() }.combinedClickable(onClick = { open(node) }, onLongClick = { menu = node })) {
                picture(node, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
                Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text("${files(node).size}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    @Composable
    fun option(name: String, action: () -> Unit) =
        Text(name, Modifier.fillMaxWidth().clickable { menu = null; moving = null; action() }.padding(horizontal = 24.dp, vertical = 16.dp))

    menu?.let { node ->
        val id = node.id
        ModalBottomSheet({ menu = null }) {
            Text(node.name, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleMedium)
            option(if (id in pinned) "Desanclar" else "Anclar arriba") { set("fijados", if (id in pinned) pinned - id else pinned + id) }
            option("Cambiar portada") { picking = node }
            option("Meter dentro de otro álbum") { moving = node }
            if (parent(id) != null) option("Sacar al inicio") { save { remove("dentro_$id") } }
            option(if (id in hidden) "Mostrar álbum" else "Ocultar álbum") {
                val show = id in hidden
                // «Mostrar» de verdad: si además está dentro de un oculto, sale al inicio.
                if (show && parent(id)?.let { it in concealed } == true) save { remove("dentro_$id") }
                setHiddenAlbums(context, if (show) hidden - id else hidden + id)
                version++
            }
            if (node.own) option("Eliminar álbum (no borra archivos)") {
                deleteOwnAlbum(context, id)
                version++
                if (path.lastOrNull() == id) go(path.dropLast(1))
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    moving?.let { node ->
        ModalBottomSheet({ moving = null }) {
            Text("Meter «${node.name}» en…", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                // Ni en sí mismo ni en uno que ya esté dentro de él.
                nodes.values.filter { it.id !in concealed && !within(it.id, node.id) }.sortedBy { it.name.lowercase() }.forEach { target ->
                    option(target.name) { save { putLong("dentro_${node.id}", target.id) } }
                }
            }
        }
    }

    naming?.let { text ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text("Nuevo álbum") },
            text = { OutlinedTextField(text, { naming = it }, singleLine = true, placeholder = { Text("Nombre") }) },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    val id = -System.currentTimeMillis()
                    val own = ids(context, "propios") + id
                    save {
                        putStringSet("propios", own.map { it.toString() }.toSet())
                        putString("nombre_$id", text.trim())
                        here?.let { putLong("dentro_$id", it.id) }
                    }
                    naming = null
                }) { Text("Crear") }
            },
            dismissButton = { TextButton({ naming = null }) { Text("Cancelar") } },
        )
    }

    picking?.let { node ->
        ModalBottomSheet({ picking = null }) {
            Text("Toca la nueva portada", Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.fillMaxWidth().height(420.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(files(node), key = { it.id }) { media ->
                    Thumbnail(media, Modifier.aspectRatio(1f).clickable {
                        save { putLong("portada_" + node.id, media.id) }
                        picking = null
                    })
                }
            }
        }
    }
}
