package io.github.drlight09.adentro.edit

import android.content.Context
import io.github.drlight09.adentro.editor.SAME_QUALITY
import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.editor.keepsPicture
import io.github.drlight09.adentro.editor.keepsSound
import io.github.drlight09.adentro.editor.outputSize
import io.github.drlight09.adentro.editor.sharpFloor
import io.github.drlight09.adentro.editor.untouched
import io.github.drlight09.adentro.editor.videoBitrate

/**
 * Cómo se va a sacar un archivo, de menor a mayor pérdida: copia exacta, imagen copiada o recodificada.
 * Un bitrate 0 significa «esa pista no se recodifica».
 */
internal class ExportPlan(val copy: Boolean, val videoBitrate: Int, val audioBitrate: Int, val bytes: Long)

internal fun exportPlan(context: Context, sources: List<SourceInfo>, part: Timeline, side: Int, level: Float,
    /** El tamaño pedido es el original. */ sameSize: Boolean, /** Falso en «Comprimir o convertir». */ allowCopy: Boolean): ExportPlan {
    val first = sources[part.clips.first().source]
    val best = level == SAME_QUALITY
    val asIs = allowCopy && best && sameSize && !first.still
    fun fileSize() = runCatching { context.contentResolver.openFileDescriptor(first.uri, "r")?.use { it.statSize } }
        .getOrNull()?.takeIf { it > 0 }
    if (asIs && part.untouched(first.durationMs) && context.contentResolver.getType(first.uri) == "video/mp4")
        return ExportPlan(true, 0, 0, fileSize() ?: (first.bitrate * first.durationMs / 8000))

    val audio = when {
        best && part.keepsSound() && first.audioMime == "audio/mp4a-latm" -> 0
        best -> 256_000
        else -> 192_000
    }
    val audioRate = if (audio > 0) audio else 256_000
    if (asIs && part.keepsPicture(first.durationMs) && first.videoMime in setOf("video/avc", "video/hevc"))
        return ExportPlan(false, 0, audio, fileSize() ?: ((first.bitrate + audioRate) * part.durationMs / 8000))

    val out = part.outputSize(side) { sources[it.source].size }
    var video = videoBitrate(
        part.clips.maxOf { sources[it.source].bitrate }.takeIf { it > 0 } ?: sources.maxOf { it.bitrate }, level,
        out, part.outputSize { sources[it.source].size },
    )
    if (level >= 1f) video = maxOf(video, sharpFloor(out, part.clips.maxOf { sources[it.source].fps }))
    video = minOf(video, 120_000_000)
    return ExportPlan(false, video, audio, (video + audioRate.toLong()) * part.durationMs / 8000)
}

internal fun ExportPlan.job(sources: List<SourceInfo>, part: Timeline, side: Int, suffix: String): ExportJob {
    val source = sources[part.clips.first().source]
    if (copy) return ExportJob(composition(sources, part), 0, suffix, copy = source.uri, bytes = bytes)
    if (videoBitrate == 0) return ExportJob(untouchedPicture(sources, part), 0, suffix, bytes = bytes, audioBitrate = audioBitrate)
    val out = part.outputSize(side) { sources[it.source].size }
    return ExportJob(composition(sources, part, side), videoBitrate, suffix, out.width, out.height, bytes = bytes, audioBitrate = audioBitrate)
}
