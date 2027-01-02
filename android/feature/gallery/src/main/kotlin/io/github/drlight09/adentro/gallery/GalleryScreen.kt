package io.github.drlight09.adentro.gallery

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Surface
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import io.github.drlight09.adentro.ui.FloatingTabs
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import io.github.drlight09.adentro.media.hiddenAlbums
import androidx.compose.runtime.mutableIntStateOf
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
fun GalleryScreen(
    onOpenSettings: () -> Unit,
    /** Abre un elemento; [album] indica entre cuáles se puede deslizar (null: todos). */
    onOpen: (Media, album: Long?) -> Unit,
    library: LibraryViewModel = viewModel(),
) {
    val state by library.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { library.refresh() }
    var albums by rememberSaveable { mutableStateOf(false) }
    var album by rememberSaveable { mutableStateOf<Long?>(null) }
    var hidden by remember { mutableStateOf(hiddenAlbums(context)) }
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
    // Animación de abrir y cerrar un álbum.
    val scope = rememberCoroutineScope()
    val opening = remember { Animatable(1f) }
    var closing by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf<Rect?>(null) }
    var area by remember { mutableStateOf(Rect.Zero) }
    BackHandler(enabled = selection.isNotEmpty()) { selection = emptySet() }

    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var filtering by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var create by remember { mutableStateOf(false) }
    BackHandler(enabled = query != null) { query = null }
    // La búsqueda y el filtro valen para todas las fotos y para el álbum abierto.
    fun narrowed(list: List<Media>): List<Media> {
        val text = query?.trim().orEmpty()
        val found = list.filter {
            (filter != 1 || it.isVideo) &&
                (text.isEmpty() || it.name.contains(text, ignoreCase = true) || it.albumName.contains(text, ignoreCase = true))
        }
        return if (filter == 2) found.sortedByDescending { it.size } else found
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
            val inAlbums = albums && album == null
            IconButton({ query = if (query == null) "" else null }) { Icon(AppIcons.Search, "Buscar") }
            Box {
                IconButton({ filtering = true }) { Icon(AppIcons.Tune, "Filtrar") }
                DropdownMenu(filtering, { filtering = false }) {
                    val names = if (inAlbums) listOf("Recientes", "Por nombre", "Por cantidad") else listOf("Todo", "Videos", "Más pesados")
                    names.forEachIndexed { i, name ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = { if (inAlbums) order = i else filter = i; filtering = false },
                            trailingIcon = { if (i == (if (inAlbums) order else filter)) Icon(AppIcons.Check, null) },
                        )
                    }
                }
            }
            Box {
                IconButton({ more = true }) { Icon(AppIcons.More, "Más opciones") }
                DropdownMenu(more, { more = false }) {
                    if (inAlbums) DropdownMenuItem(text = { Text("Nuevo álbum") }, onClick = { more = false; create = true })
                    DropdownMenuItem(text = { Text("Ajustes") }, onClick = { more = false; onOpenSettings() })
                }
            }
        }
        query?.let { text ->
            OutlinedTextField(
                text, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
                placeholder = { Text(if (albums && album == null) "Buscar álbum" else "Buscar por nombre o álbum") },
                shape = RoundedCornerShape(28.dp),
            )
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

        when {
            albums -> Box(Modifier.fillMaxSize().onGloballyPositioned { area = it.boundsInRoot() }) {
                // La lista sigue debajo: al cerrar no tiene que volver a cargar.
                AlbumsView(state.items, hidden, { hidden = it }, query, order, create, { create = false }) { id, from ->
                    query = null
                    origin = from
                    closing = false
                    scope.launch {
                        opening.snapTo(0f)
                        album = id
                        opening.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
                    }
                }
                album?.let { selected ->
                    fun close() {
                        closing = true
                        scope.launch {
                            opening.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                            album = null
                            opening.snapTo(1f)
                            closing = false
                        }
                    }
                    BackHandler(enabled = selection.isEmpty() && query == null) { close() }
                    val items = remember(state.items, selected) { state.items.filter { it.albumId == selected } }
                    val inside = remember(items, query, filter) { narrowed(items) }
                    Surface(
                        Modifier.fillMaxSize().graphicsLayer {
                            // Crece desde el álbum tocado; al salir se va al fondo y se desvanece.
                            val p = opening.value
                            val from = origin ?: area.deflate(area.width * 0.3f)
                            if (closing) {
                                scaleX = 0.88f + 0.12f * p
                                scaleY = 0.88f + 0.12f * p
                                alpha = p
                                shape = RoundedCornerShape((28f * (1f - p)).dp)
                                clip = true
                            } else if (p < 1f && area.width > 0f && area.height > 0f) {
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = from.width / area.width + (1f - from.width / area.width) * p
                                scaleY = from.height / area.height + (1f - from.height / area.height) * p
                                translationX = (from.left - area.left) * (1f - p)
                                translationY = (from.top - area.top) * (1f - p)
                                alpha = (p * 4f).coerceAtMost(1f)
                                shape = RoundedCornerShape((64f * (1f - p)).dp)
                                clip = true
                            }
                        },
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        Column {
                            TextButton(onClick = { close() }) {
                                Icon(AppIcons.Back, "Volver")
                                Text(items.firstOrNull()?.albumName ?: "Álbumes")
                            }
                            MediaGrid(inside, rememberLazyGridState(), selection, onOpen = { onOpen(it, selected) }, onSelect = toggle, byMonth = filter != 2)
                        }
                    }
                }
            }
            else -> {
                val shown = remember(state.items, hidden, query, filter) { narrowed(state.items.filter { it.albumId !in hidden }) }
                MediaGrid(shown, photosGrid, selection, onOpen = { onOpen(it, null) }, onSelect = toggle, byMonth = filter != 2)
            }
        }
    }
    // Barra flotante: todas las fotos o los álbumes.
    if (state.access != MediaAccess.NONE && selection.isEmpty()) FloatingTabs(
        count = 2, current = if (albums) 1 else 0,
        onSelect = { albums = it == 1; album = null; query = null },
        itemWidth = 80.dp,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
    ) { i ->
        Icon(if (i == 0) AppIcons.Photos else AppIcons.Albums, if (i == 0) "Fotos" else "Álbumes", Modifier.size(28.dp))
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
