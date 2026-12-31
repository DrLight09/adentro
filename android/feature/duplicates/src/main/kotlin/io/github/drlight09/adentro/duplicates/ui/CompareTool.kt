package io.github.drlight09.adentro.duplicates.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun read(context: Context, uri: Uri): Item? = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri).orEmpty()
    var name = "Archivo"
    var size = 0L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
        if (it.moveToFirst()) {
            name = it.getString(0) ?: name
            size = it.getLong(1)
        }
    }
    var duration = 0L
    var pixels = 0L
    if (mime.startsWith("video/")) {
        val meta = MediaMetadataRetriever()
        try {
            meta.setDataSource(context, uri)
            fun number(key: Int) = meta.extractMetadata(key)?.toLongOrNull() ?: 0L
            duration = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
            pixels = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) * number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        } finally {
            meta.release()
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        pixels = maxOf(0, bounds.outWidth).toLong() * maxOf(0, bounds.outHeight)
    }
    Item(uri, uri.toString(), name, size, mime, pixels, duration, 0L, "", false)
}.getOrNull()

/** Comparar dos archivos elegidos a mano, sin pasar por el análisis. */
@Composable
fun CompareTool(onClose: () -> Unit) {
    val context = LocalContext.current
    var first by rememberSaveable { mutableStateOf<String?>(null) }
    var second by rememberSaveable { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun load(uri: String?): Item? {
        val item by produceState<Item?>(null, uri) {
            value = uri?.let { withContext(Dispatchers.IO) { read(context, Uri.parse(it)) } }
        }
        return item?.takeIf { it.uri.toString() == uri }
    }
    val a = load(first)
    val b = load(second)
    val sameKind = a != null && b != null && a.isVideo == b.isVideo

    if (open && a != null && b != null) {
        BackHandler { open = false }
        Comparator(a, b, 0L, onBack = { open = false })
        return
    }
    BackHandler(onBack = onClose)
    val pickA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) first = it.toString() }
    val pickB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) second = it.toString() }
    val types = arrayOf("video/*", "image/*")

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onClose) { Text("Volver") }
            Text("Comparar", style = MaterialTheme.typography.headlineMedium)
            listOf(Triple("A", a, pickA), Triple("B", b, pickB)).forEach { (letter, item, picker) ->
                Surface(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).clickable { picker.launch(types) },
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(Modifier.padding(20.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                        Text(letter, style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
                        Text(item?.name ?: "Elegir video o imagen", style = MaterialTheme.typography.titleMedium)
                        if (item != null) Text("Toca para cambiar", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (a != null && b != null && !sameKind) Text("Elige dos videos o dos imágenes.")
            Button(onClick = { open = true }, enabled = sameKind, modifier = Modifier.fillMaxWidth()) { Text("Comparar") }
        }
    }
}
