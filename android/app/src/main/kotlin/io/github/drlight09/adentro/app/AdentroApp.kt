package io.github.drlight09.adentro.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
) {
    var tab by rememberSaveable { mutableStateOf(Tab.GALLERY) }
    var settings by rememberSaveable { mutableStateOf(false) }

    if (settings) {
        BackHandler { settings = false }
        SettingsScreen(mode, onModeChange, onBack = { settings = false })
        return
    }
    var duplicates by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openDuplicates) {
        if (openDuplicates) {
            settings = false
            duplicates = true
            onDuplicatesOpened()
        }
    }
    if (duplicates) {
        BackHandler { duplicates = false }
        DuplicatesScreen(onBack = { duplicates = false })
        return
    }
    BackHandler(enabled = tab != Tab.GALLERY) { tab = Tab.GALLERY }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach {
                    NavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(painterResource(it.icon), contentDescription = null) },
                        label = { Text(it.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when (tab) {
                Tab.GALLERY -> GalleryScreen(onOpenSettings = { settings = true })
                Tab.TOOLS -> ToolsScreen(onDuplicates = { duplicates = true })
                Tab.PROJECTS -> Placeholder("Proyectos", "Llega con el editor. Tus proyectos siguen en la app actual.")
            }
        }
    }
}
