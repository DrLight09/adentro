package io.github.drlight09.adentro.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class ThemeMode { SYSTEM, LIGHT, DARK }

// Paleta de la app actual (95-adentro.css).
private val Light = lightColorScheme(
    primary = Color(0xFFAD351B), onPrimary = Color.White,
    secondaryContainer = Color(0xFFFBE3DC), onSecondaryContainer = Color(0xFF17153B),
    background = Color(0xFFF4F1EA), onBackground = Color(0xFF17153B),
    surface = Color(0xFFF4F1EA), onSurface = Color(0xFF17153B),
    surfaceContainer = Color.White, onSurfaceVariant = Color(0xFF55527A),
    outlineVariant = Color(0xFFDFDACD),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFF6B4A), onPrimary = Color(0xFF210A04),
    secondaryContainer = Color(0xFF4A2219), onSecondaryContainer = Color(0xFFF4F1EA),
    background = Color(0xFF110F14), onBackground = Color(0xFFF4F1EA),
    surface = Color(0xFF110F14), onSurface = Color(0xFFF4F1EA),
    surfaceContainer = Color(0xFF1C1922), onSurfaceVariant = Color(0xFFB9B4C4),
    outlineVariant = Color(0xFF2E2A38),
)

@Composable
fun AdentroTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
