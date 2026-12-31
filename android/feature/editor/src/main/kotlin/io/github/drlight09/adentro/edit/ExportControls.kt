package io.github.drlight09.adentro.edit

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.drlight09.adentro.editor.Timeline

/** Opciones, permiso de avisos y avance. Lo usan el editor y «Comprimir o convertir». */
@Composable
internal fun ExportControls(sources: List<SourceInfo>, timeline: Timeline, allowCopy: Boolean = true) {
    val context = LocalContext.current
    val export by Exporter.state.collectAsStateWithLifecycle()
    var jobs by remember { mutableStateOf(emptyList<ExportJob>()) }
    fun start() = Exporter.start(context.applicationContext, jobs)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { start() }
    if (export.running) {
        LinearProgressIndicator(progress = { export.percent / 100f }, modifier = Modifier.fillMaxWidth().padding(12.dp))
        TextButton(onClick = Exporter::cancel) { Text("Cancelar exportación (${export.percent} %)") }
    } else {
        ExportPanel(sources, timeline, allowCopy) {
            jobs = it
            if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
        }
        if (export.message.isNotEmpty()) Text(export.message, Modifier.padding(12.dp))
    }
}
