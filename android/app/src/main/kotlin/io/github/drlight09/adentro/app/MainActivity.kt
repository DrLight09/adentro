package io.github.drlight09.adentro.app

import android.graphics.Color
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                AdentroApp(mode, onModeChange = { mode = it; prefs.edit().putString("tema", it.name).apply() })
            }
        }
    }
}
