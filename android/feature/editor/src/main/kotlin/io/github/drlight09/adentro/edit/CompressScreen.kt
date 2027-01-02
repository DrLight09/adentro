package io.github.drlight09.adentro.edit

import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import io.github.drlight09.adentro.ui.cachedState
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.editor.Timeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Comprimir o convertir a MP4 (H.264 y AAC): un montaje de un solo tramo, exportado igual que en el editor. */
@Composable
fun CompressScreen(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    val result by cachedState<Result<SourceInfo>>("video:$uri", refresh = true) {
        withContext(Dispatchers.IO) { runCatching { probe(context, uri) } }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
            TextButton(onClick = onClose) {
                Icon(AppIcons.Back, "Volver")
                Text("Comprimir o convertir")
            }
            val source = result?.getOrNull()
            when {
                result == null -> CircularProgressIndicator(Modifier.padding(16.dp))
                source == null -> Text("No pude abrir este video.", Modifier.padding(16.dp))
                else -> {
                    Text("${source.name} · ${source.width} × ${source.height}", Modifier.padding(16.dp))
                    ExportControls(listOf(source), Timeline().append(0, source.durationMs), allowCopy = false)
                }
            }
        }
    }
}
