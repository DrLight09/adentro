package io.github.drlight09.adentro.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.drlight09.adentro.ui.AdentroTheme
import io.github.drlight09.adentro.ui.ThemeMode

class MainActivity : ComponentActivity() {
    private var openDuplicates by mutableStateOf(false)

    private fun asksForDuplicates(intent: Intent) = intent.getStringExtra("abrir") == "duplicados"

    private var shared by mutableStateOf<String?>(null)

    /** Video que otra app manda con «Compartir». */
    @Suppress("DEPRECATION") // la variante con tipo llega en Android 13
    private fun sharedVideo(intent: Intent) =
        if (intent.action == Intent.ACTION_SEND) intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.toString() else null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (asksForDuplicates(intent)) openDuplicates = true
        sharedVideo(intent)?.let { shared = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && asksForDuplicates(intent)) openDuplicates = true
        if (savedInstanceState == null) shared = sharedVideo(intent)
        val prefs = getSharedPreferences("ajustes", MODE_PRIVATE)
        setContent {
            var mode by remember {
                mutableStateOf(ThemeMode.entries.firstOrNull { it.name == prefs.getString("tema", null) } ?: ThemeMode.SYSTEM)
            }
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            AdentroTheme(dark) {
                AdentroApp(
                    mode,
                    onModeChange = { mode = it; prefs.edit().putString("tema", it.name).apply() },
                    openDuplicates = openDuplicates,
                    onDuplicatesOpened = { openDuplicates = false },
                    shared = shared,
                    onSharedOpened = { shared = null },
                )
            }
        }
    }
}
