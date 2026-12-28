package io.github.drlight09.adentro.duplicates.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.drlight09.adentro.duplicates.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun label(category: Category) = when (category) {
    Category.IDENTICAL -> "Idénticos"
    Category.SAME_CAPTURE -> "Misma toma"
    Category.FRAGMENT -> "Comparten un fragmento"
    Category.SIMILAR -> "Parecidos (no son duplicados seguros)"
    Category.DISTINCT -> "Distintos"
}

private fun report(state: RunState, version: String) = buildString {
    appendLine("Adentro $version · detector de duplicados")
    appendLine("${state.step}: ${state.done}/${state.total} parejas, ${state.distinct} distintas, ${state.seconds} s")
    state.results.forEach {
        appendLine()
        appendLine("[${it.verdict.category}] ${it.a.name} (${it.a.size}) | ${it.b.name} (${it.b.size})")
        it.verdict.reasons.forEach { reason -> appendLine("  $reason") }
    }
    state.errors.forEach { appendLine("ERROR $it") }
}

@Composable
fun DuplicatesScreen(onBack: () -> Unit, model: DuplicatesViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { model.start(it) }

    // La pantalla no se apaga mientras analiza: en esta etapa no hay servicio en segundo plano.
    DisposableEffect(state.running) {
        view.keepScreenOn = state.running
        onDispose { view.keepScreenOn = false }
    }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                TextButton(onClick = onBack) { Text("Volver") }
                Text("Probar detector", style = MaterialTheme.typography.headlineMedium)
                Text("Elige hasta $MAX_FILES fotos o videos. Solo analiza: no borra ni cambia nada.")
            }
            item {
                if (state.running) OutlinedButton(onClick = model::cancel) { Text("Cancelar") }
                else Button(onClick = { pick.launch(arrayOf("image/*", "video/*")) }) { Text("Elegir archivos") }
            }
            if (state.step.isNotEmpty()) item {
                Text(state.step)
                if (state.running && state.total > 0) LinearProgressIndicator(
                    progress = { state.done.toFloat() / state.total }, modifier = Modifier.fillMaxWidth(),
                )
                else if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (!state.running && state.step == "Terminado") item {
                Text("${state.files} archivos, ${state.results.size} parejas con relación, ${state.distinct} distintas, ${state.seconds} s")
            }
            if (!state.running && state.step.isNotEmpty()) item {
                OutlinedButton(onClick = {
                    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Informe", report(state, version)))
                    Toast.makeText(context, "Informe copiado (incluye nombres de archivo)", Toast.LENGTH_SHORT).show()
                }) { Text("Copiar informe") }
            }
            items(state.results) { result ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HorizontalDivider()
                    Text(label(result.verdict.category), style = MaterialTheme.typography.titleMedium)
                    listOf(result.a, result.b).forEach { entry ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Preview(context, entry)
                            Text(entry.name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    result.verdict.reasons.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            items(state.errors) { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun Preview(context: Context, entry: Entry) {
    val bitmap by produceState<Bitmap?>(null, entry.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(entry.uri, Size(256, 256), null) }.getOrNull()
        }
    }
    Box(Modifier.size(96.dp)) {
        bitmap?.let { Image(it.asImageBitmap(), entry.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}
