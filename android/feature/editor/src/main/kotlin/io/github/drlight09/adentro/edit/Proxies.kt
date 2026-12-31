@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package io.github.drlight09.adentro.edit

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Copia ligera para la vista previa: todos los cuadros son clave, así buscar (también hacia atrás) decodifica uno solo. La exportación usa el original. */
internal suspend fun proxy(context: Context, source: SourceInfo): Uri? {
    val folder = File(context.cacheDir, "copias").apply { mkdirs() }
    val done = File(folder, "${source.uri.toString().hashCode()}-${source.durationMs}-v2.mp4")
    if (done.exists()) return Uri.fromFile(done)
    val part = File(folder, done.name + ".part")
    // Las copias pesan mucho (todo cuadros clave): se borran las más viejas al pasar de 1 GB.
    var total = 0L
    folder.listFiles().orEmpty().filter { it.extension == "mp4" }.sortedByDescending { it.lastModified() }
        .forEach { total += it.length(); if (total > 1_000_000_000L) it.delete() }
    return suspendCancellableCoroutine { next ->
        val encoder = DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder().setiFrameIntervalSeconds(0f).setBitrate(8_000_000).build()).build()
        val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(encoder)
            .setUsePlatformDiagnostics(false)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, result: ExportResult) {
                    next.resume(if (part.renameTo(done)) Uri.fromFile(done) else null)
                }
                override fun onError(composition: Composition, result: ExportResult, error: ExportException) {
                    part.delete(); next.resume(null)
                }
            }).build()
        val item = EditedMediaItem.Builder(MediaItem.fromUri(source.uri))
        val scale = minOf(1f, 544f / minOf(source.width, source.height))
        fun aligned(side: Int) = maxOf(16, Math.round(side * scale / 16f) * 16)
        item.setEffects(Effects(emptyList(), listOf(
            Presentation.createForWidthAndHeight(aligned(source.width), aligned(source.height), Presentation.LAYOUT_STRETCH_TO_FIT))))
        next.invokeOnCancellation { transformer.cancel(); part.delete() }
        transformer.start(item.build(), part.path)
    }
}
