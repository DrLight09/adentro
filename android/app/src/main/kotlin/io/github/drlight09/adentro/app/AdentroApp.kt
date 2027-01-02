package io.github.drlight09.adentro.app

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.drlight09.adentro.media.queryMedia
import io.github.drlight09.adentro.media.Thumbnails
import io.github.drlight09.adentro.media.MemoryCache
import io.github.drlight09.adentro.edit.preloadProjects
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import io.github.drlight09.adentro.ui.FloatingTabs
import io.github.drlight09.adentro.ui.MediaPicker
import androidx.activity.compose.BackHandler
import io.github.drlight09.adentro.viewer.ViewerScreen
import io.github.drlight09.adentro.media.LibraryViewModel
import io.github.drlight09.adentro.edit.EditorScreen
import io.github.drlight09.adentro.edit.ProjectsScreen
import io.github.drlight09.adentro.edit.CompressScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import io.github.drlight09.adentro.duplicates.ui.CompareTool
import io.github.drlight09.adentro.duplicates.ui.DuplicatesScreen
import io.github.drlight09.adentro.gallery.GalleryScreen
import io.github.drlight09.adentro.ui.ThemeMode

private enum class Tab(val label: String, val icon: Int) {
    GALLERY("Galería", R.drawable.ic_gallery),
    TOOLS("Herramientas", R.drawable.ic_tools),
    PROJECTS("Proyectos", R.drawable.ic_projects),
}

@Composable
fun AdentroApp(
    mode: ThemeMode,
    onModeChange: (ThemeMode) -> Unit,
    openDuplicates: Boolean,
    onDuplicatesOpened: () -> Unit,
    shared: String?,
    onSharedOpened: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.GALLERY) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var duplicates by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    // Se adelanta lo de las otras secciones para que al entrar ya esté puesto.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(Unit) {
        preloadProjects(appContext)
        val all = withContext(Dispatchers.IO) { runCatching { queryMedia(appContext.contentResolver) }.getOrDefault(emptyList()) }
        if (all.isNotEmpty()) {
            MemoryCache.put("duplicados:lista", all)
            // La portada de cada álbum: su archivo más reciente.
            all.groupBy { it.albumId }.values.take(40).forEach { files ->
                Thumbnails.load(appContext.contentResolver, files.maxBy { it.dateMillis }, 384)
            }
        }
    }
    LaunchedEffect(shared) {
        if (shared != null) {
            settings = false
            duplicates = false
            comparing = false
            editing = newProject(shared.toString())
            onSharedOpened()
        }
    }

    if (settings) {
        BackHandler { settings = false }
        SettingsScreen(mode, onModeChange, onBack = { settings = false })
        return
    }
    LaunchedEffect(openDuplicates) {
        if (openDuplicates) {
            settings = false
            comparing = false
            duplicates = true
            onDuplicatesOpened()
        }
    }
    if (duplicates) {
        BackHandler { duplicates = false }
        DuplicatesScreen(onBack = { duplicates = false })
        return
    }
    if (comparing) {
        CompareTool(onClose = { comparing = false })
        return
    }
    BackHandler(enabled = tab != Tab.GALLERY) { tab = Tab.GALLERY }

    // El visor y el editor van encima: la galería conserva su posición y su álbum.
    var viewing by rememberSaveable { mutableStateOf(-1L) }
    var viewingAlbum by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickVideo by remember { mutableStateOf(false) }
    if (pickVideo) MediaPicker(onDismiss = { pickVideo = false }) { uri -> editing = newProject(uri.toString()) }

    var compressing by rememberSaveable { mutableStateOf<String?>(null) }
    var pickToCompress by remember { mutableStateOf(false) }
    if (pickToCompress) MediaPicker(onDismiss = { pickToCompress = false }) { uri -> compressing = uri.toString() }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    FloatingTabs(
                        count = Tab.entries.size, current = tab.ordinal,
                        onSelect = { tab = Tab.entries[it] },
                        itemWidth = 108.dp, itemHeight = 56.dp,
                    ) { i ->
                        val entry = Tab.entries[i]
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(painterResource(entry.icon), contentDescription = null)
                            Text(entry.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                when (tab) {
                    Tab.GALLERY -> GalleryScreen(
                        onOpenSettings = { settings = true },
                        onOpen = { media, album -> viewingAlbum = album; viewing = media.id },
                    )
                    Tab.TOOLS -> ToolsScreen(
                        onDuplicates = { duplicates = true },
                        onCompare = { comparing = true },
                        onEditVideo = { pickVideo = true },
                        onCompress = { pickToCompress = true },
                    )
                    Tab.PROJECTS -> ProjectsScreen(refresh = editing, onOpen = { uri, id -> editing = "$id\n$uri" })
                }
            }
        }

        if (viewing >= 0 && editing == null) {
            val library: LibraryViewModel = viewModel()
            val state by library.state.collectAsStateWithLifecycle()
            val context = androidx.compose.ui.platform.LocalContext.current
            val items = remember(state.items, viewingAlbum) {
                val hidden = io.github.drlight09.adentro.media.hiddenAlbums(context)
                state.items.filter { if (viewingAlbum == null) it.albumId !in hidden else it.albumId == viewingAlbum }
            }
            if (items.isNotEmpty()) ViewerScreen(
                items, viewing, onClose = { viewing = -1L }, onEdit = { editing = newProject(it.uri.toString()) },
            )
        }
        compressing?.let { CompressScreen(Uri.parse(it), onClose = { compressing = null }) }
        editing?.let { key(it) { val (id, uri) = it.split('\n', limit = 2); EditorScreen(Uri.parse(uri), id, onClose = { editing = null }) } }
    }
}

/** Cada edición nueva es un proyecto aparte, aunque sea del mismo video. */
private fun newProject(uri: String) = "${java.util.UUID.randomUUID()}\n$uri"
