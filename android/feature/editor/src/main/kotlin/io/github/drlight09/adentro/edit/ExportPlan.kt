package io.github.drlight09.adentro.edit

import android.content.Context
import android.media.MediaCodecList
import androidx.media3.common.MimeTypes
import io.github.drlight09.adentro.editor.SAME_QUALITY
import io.github.drlight09.adentro.editor.Size
import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.editor.joinsWhole
import io.github.drlight09.adentro.editor.keepsFrames
import io.github.drlight09.adentro.editor.keepsPicture
import io.github.drlight09.adentro.editor.keepsSound
import io.github.drlight09.adentro.editor.outputSize
import io.github.drlight09.adentro.editor.sharpFloor
import io.github.drlight09.adentro.editor.untouched
import io.github.drlight09.adentro.editor.videoBitrate

/** Medida hasta la que puede crecer el lienzo en «Calidad original» para no encoger bloques. */
private const val GROW = 3840f

/**
 * Cómo se va a sacar un archivo, de menor a mayor pérdida: copia exacta, imagen copiada (entera, recortada
 * o unida) o recodificada. Un bitrate 0 significa «esa pista no se recodifica».
 */
internal class ExportPlan(
    val copy: Boolean, val videoBitrate: Int, val audioBitrate: Int, val bytes: Long,
    val trim: Boolean = false, val join: Boolean = false,
    val videoMime: String = MimeTypes.VIDEO_H264, val grow: Float = 0f, val hdr: Boolean = false,
    /** Lo que se hace si copiar la imagen no resulta en este teléfono. */
    val fallback: ExportPlan? = null,
)

internal fun exportPlan(context: Context, sources: List<SourceInfo>, part: Timeline, side: Int, level: Float,
    /** El tamaño pedido es el original. */ sameSize: Boolean, /** Falso en «Comprimir o convertir». */ allowCopy: Boolean,
    /** Pide HEVC: a igual calidad pesa menos. */ light: Boolean): ExportPlan {
    val used = part.clips.map { sources[it.source] }
    val first = used.first()
    val best = level == SAME_QUALITY
    val asIs = allowCopy && best && sameSize && !light && used.none { it.still }
    fun fileSize(source: SourceInfo) = runCatching { context.contentResolver.openFileDescriptor(source.uri, "r")?.use { it.statSize } }
        .getOrNull()?.takeIf { it > 0 } ?: (source.bitrate * source.durationMs / 8000)
    if (asIs && part.untouched(first.durationMs) && context.contentResolver.getType(first.uri) == "video/mp4")
        return ExportPlan(true, 0, 0, fileSize(first))

    // HDR solo si todo el archivo es del mismo tipo de HDR; mezclado con SDR hay que convertir.
    val hdr = best && first.hdr != 0 && used.all { it.hdr == first.hdr && !it.still }
    val mime = if (light || hdr) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
    val grow = if (best && sameSize) GROW else 0f
    val audio = when {
        best && part.keepsSound() && first.audioMime == "audio/mp4a-latm" -> 0
        best -> 256_000
        else -> 192_000
    }
    val audioRate = if (audio > 0) audio else 256_000
    val out = part.outputSize(side, grow) { sources[it.source].size }
    var video = videoBitrate(
        part.clips.maxOf { sources[it.source].bitrate }.takeIf { it > 0 } ?: sources.maxOf { it.bitrate }, level,
        out, part.outputSize { sources[it.source].size },
    )
    if (level >= 1f) video = maxOf(video, sharpFloor(out, used.maxOf { it.fps }))
    if (mime == MimeTypes.VIDEO_H265) video = video / 3 * 2
    video = minOf(video, 120_000_000)
    val encode = ExportPlan(false, video, audio, (video + audioRate.toLong()) * part.durationMs / 8000,
        videoMime = mime, grow = grow, hdr = hdr)

    val copyable = first.videoMime in setOf("video/avc", "video/hevc")
    if (!asIs || !copyable) return encode
    if (part.keepsPicture(first.durationMs))
        return ExportPlan(false, 0, audio, fileSize(first), fallback = encode)
    // Recortar copiando exige que el sonido también pueda copiarse.
    if (part.keepsFrames() && audio == 0 && context.contentResolver.getType(first.uri) == "video/mp4")
        return ExportPlan(false, 0, 0, fileSize(first) * part.durationMs / first.durationMs, trim = true, fallback = encode)
    if (part.joinsWhole { sources[it.source].durationMs } && first.videoKey != null && used.all { it.videoKey == first.videoKey }) {
        val sound = part.clips.all { it.volume == 100 && !it.muted } && first.audioMime == "audio/mp4a-latm" &&
            first.audioKey != null && used.all { it.audioKey == first.audioKey }
        return ExportPlan(false, 0, if (sound) 0 else 256_000, part.clips.sumOf { fileSize(sources[it.source]) },
            join = true, fallback = encode)
    }
    return encode
}

internal fun ExportPlan.job(sources: List<SourceInfo>, part: Timeline, side: Int, suffix: String): ExportJob {
    val source = sources[part.clips.first().source]
    if (copy) return ExportJob(composition(sources, part), 0, suffix, copy = source.uri, bytes = bytes)
    val backup = fallback?.job(sources, part, side, suffix)
    if (videoBitrate == 0) return ExportJob(untouchedPicture(sources, part, join && audioBitrate == 0), 0, suffix,
        bytes = bytes, audioBitrate = audioBitrate, trim = trim, fromStart = part.clips[0].startMs == 0L, fallback = backup)
    val out = part.outputSize(side, grow) { sources[it.source].size }
    val frame = encodable(out, videoMime)
    return ExportJob(composition(sources, part, side, grow, hdr, frame), videoBitrate, suffix, frame.width, frame.height,
        bytes = bytes, audioBitrate = audioBitrate, videoMime = videoMime, hdr = source.hdr != 0 && hdr)
}

/**
 * La menor medida, igual o mayor que [size] y en múltiplos de 16, que algún codificador acepta. Si se le pide
 * otra, Media3 reescala toda la imagen y se pierde detalle.
 */
private fun encodable(size: Size, mime: String): Size = runCatching {
    val encoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        .filter { it.isEncoder && it.supportedTypes.any { type -> type.equals(mime, true) } }
        .mapNotNull { it.getCapabilitiesForType(mime).videoCapabilities }
    // Si el teléfono admite la medida exacta (p. ej. 1920 × 1080), no se redondea.
    if (encoders.any { it.isSizeSupported(maxOf(size.width, size.height), minOf(size.width, size.height)) }) return@runCatching size
    fun up(value: Int, step: Int) = (value + step - 1) / step * step
    encoders.flatMap { encoder ->
        val x = maxOf(16, encoder.widthAlignment)
        val y = maxOf(16, encoder.heightAlignment)
        (0..6).flatMap { i -> (0..6).map { j -> Size(up(size.width, x) + i * x, up(size.height, y) + j * y) } }
            // Media3 codifica en horizontal y gira los verticales.
            .filter { encoder.isSizeSupported(maxOf(it.width, it.height), minOf(it.width, it.height)) }
    }.minByOrNull { it.width.toLong() * it.height } ?: size
}.getOrDefault(size)
