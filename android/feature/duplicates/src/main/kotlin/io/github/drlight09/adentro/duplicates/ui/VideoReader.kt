package io.github.drlight09.adentro.duplicates.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.drlight09.adentro.duplicates.FRAME_STEP_MS
import io.github.drlight09.adentro.duplicates.GRID
import io.github.drlight09.adentro.duplicates.VideoPrint
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** ImageFormat.YCBCR_P010 (video de 10 bits): dos bytes por muestra, el útil es el segundo. */
private const val P010 = 54

private class Video(context: Context, uri: Uri) : AutoCloseable {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    var rotation = 0
    var durationUs = 0L

    fun open(context: Context, uri: Uri) {
        extractor.setDataSource(context, uri, null)
        // Algunos archivos traen la portada como otra pista de «video»: se elige la que dura más.
        val track = (0 until extractor.trackCount).filter {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        }.maxByOrNull {
            val f = extractor.getTrackFormat(it)
            val length = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L
            val still = f.getString(MediaFormat.KEY_MIME)!!.contains("jpeg")
            if (still) -1L else length
        } ?: error("No tiene pista de video")
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        if (format.containsKey(MediaFormat.KEY_ROTATION)) rotation = format.getInteger(MediaFormat.KEY_ROTATION)
        if (format.containsKey(MediaFormat.KEY_DURATION)) durationUs = format.getLong(MediaFormat.KEY_DURATION)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        // Decodificar tan rápido como se pueda, no al ritmo de reproducción.
        format.setInteger(MediaFormat.KEY_PRIORITY, 1)
        format.setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        fun create() = MediaCodec.createDecoderByType(mime).also {
            codec = it
            it.configure(format, null, null, 0)
            it.start()
        }
        try {
            create()
        } catch (e: Exception) {
            codec?.release()
            format.removeKey(MediaFormat.KEY_OPERATING_RATE)
            create()
        }
    }

    init {
        try {
            open(context, uri)
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    /** Recorre los cuadros en orden de presentación hasta que [onFrame] devuelva false. */
    fun decode(pause: () -> Unit, onFrame: (Long, () -> Image) -> Boolean) {
        val decoder = codec!!
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        while (true) {
            pause()
            while (!inputDone) {
                val index = decoder.dequeueInputBuffer(0)
                if (index < 0) break
                val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                if (size < 0) {
                    decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
            val index = decoder.dequeueOutputBuffer(info, 10_000)
            if (index < 0) {
                check(++idle < 500) { "El decodificador dejó de responder" }
                continue
            }
            idle = 0
            var more = true
            if (info.size > 0) more = onFrame(info.presentationTimeUs) {
                decoder.getOutputImage(index) ?: error("Formato de video no compatible")
            }
            decoder.releaseOutputBuffer(index, false)
            if (!more || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    }

    override fun close() {
        codec?.release()
        codec = null
        extractor.release()
    }
}

private class Planes(image: Image) {
    private val planes = image.planes
    private val wide = if (image.format == P010) 1 else 0
    val crop = image.cropRect

    fun read(plane: Int, x: Int, y: Int): Int {
        val p = planes[plane]
        return p.buffer.get(y * p.rowStride + x * p.pixelStride + wide).toInt() and 255
    }
}

/** Cuadro reducido a gris, ya girado como se ve. */
private fun grid(image: Image, rotation: Int): ByteArray {
    val planes = Planes(image)
    val crop = planes.crop
    val out = ByteArray(GRID * GRID)
    for (y in 0 until GRID) for (x in 0 until GRID) {
        val sx: Int
        val sy: Int
        when (rotation) {
            90 -> { sx = y; sy = GRID - 1 - x }
            180 -> { sx = GRID - 1 - x; sy = GRID - 1 - y }
            270 -> { sx = GRID - 1 - y; sy = x }
            else -> { sx = x; sy = y }
        }
        var sum = 0
        for (j in 0 until 3) for (i in 0 until 3) {
            val px = crop.left + ((sx + (i + 0.5f) / 3) * crop.width() / GRID).toInt()
            val py = crop.top + ((sy + (j + 0.5f) / 3) * crop.height() / GRID).toInt()
            sum += planes.read(0, px, py)
        }
        out[y * GRID + x] = (sum / 9).toByte()
    }
    return out
}

fun readPrint(context: Context, uri: Uri, pause: () -> Unit, progress: (Int) -> Unit): VideoPrint {
    val frames = ArrayList<ByteArray>()
    var duration = 0L
    Video(context, uri).use { video ->
        duration = video.durationUs / 1000
        var first = -1L
        video.decode(pause) { time, image ->
            if (first < 0) first = time
            val at = (time - first) / 1000
            if (at >= frames.size * FRAME_STEP_MS) {
                val small = image().use { grid(it, video.rotation) }
                while (frames.size * FRAME_STEP_MS <= at) frames += small
                if (duration > 0 && frames.size % 40 == 0) progress((at * 100 / duration).toInt().coerceIn(0, 100))
            }
            frames.size < 30 * 60 * 4
        }
    }
    check(frames.isNotEmpty()) { "No pude decodificar el video" }
    check(frames.size * FRAME_STEP_MS >= duration * 7 / 10) {
        "Solo pude leer ${frames.size * FRAME_STEP_MS / 1000} s de ${duration / 1000} s"
    }
    return VideoPrint(if (duration > 0) duration else frames.size * FRAME_STEP_MS, frames, readAudio(context, uri, pause))
}

/** El cuadro que se ve en [ms] exactamente (no el fotograma clave más cercano). */
fun exactFrame(context: Context, uri: Uri, ms: Long): Bitmap? = runCatching {
    Video(context, uri).use { video ->
        video.extractor.seekTo(ms * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        var result: Bitmap? = null
        video.decode({}) { time, image ->
            // Si el video termina antes, se queda el último cuadro visto.
            if (time < ms * 1000 - 20_000) true
            else {
                result = image().use { bitmap(it, video.rotation) }
                false
            }
        }
        result
    }
}.getOrNull()

private fun bitmap(image: Image, rotation: Int): Bitmap {
    val planes = Planes(image)
    val crop = planes.crop
    val k = minOf(1f, 960f / maxOf(crop.width(), crop.height()))
    val w = maxOf(1, (crop.width() * k).toInt())
    val h = maxOf(1, (crop.height() * k).toInt())
    val pixels = IntArray(w * h)
    for (j in 0 until h) for (i in 0 until w) {
        val x = crop.left + i * crop.width() / w
        val y = crop.top + j * crop.height() / h
        val luma = 1.164f * (planes.read(0, x, y) - 16)
        val u = planes.read(1, x / 2, y / 2) - 128
        val v = planes.read(2, x / 2, y / 2) - 128
        val r = (luma + 1.793f * v).toInt().coerceIn(0, 255)
        val g = (luma - 0.213f * u - 0.533f * v).toInt().coerceIn(0, 255)
        val b = (luma + 2.112f * u).toInt().coerceIn(0, 255)
        pixels[j * w + i] = (255 shl 24) or (r shl 16) or (g shl 8) or b
    }
    val upright = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    if (rotation == 0) return upright
    return Bitmap.createBitmap(upright, 0, 0, w, h, Matrix().apply { postRotate(rotation.toFloat()) }, true)
}

/** Huellas en la caché de la app: Android puede borrarlas si falta espacio y se vuelven a calcular. */
class Prints(context: Context) {
    private val folder = File(context.cacheDir, "huellas").apply { mkdirs() }

    private fun file(key: String) = File(folder, MessageDigest.getInstance("SHA-256")
        .digest("2|$key".toByteArray()).joinToString("") { "%02x".format(it) })

    fun has(key: String) = file(key).exists()

    fun load(key: String): VideoPrint? = runCatching {
        DataInputStream(GZIPInputStream(file(key).inputStream()).buffered()).use { input ->
            val duration = input.readLong()
            val frames = List(input.readInt()) { ByteArray(GRID * GRID).also { input.readFully(it) } }
            val size = input.readInt()
            VideoPrint(duration, frames, if (size < 0) null else FloatArray(size) { input.readFloat() })
        }
    }.getOrNull()

    fun save(key: String, print: VideoPrint) {
        val temporary = File(folder, file(key).name + ".tmp")
        DataOutputStream(GZIPOutputStream(temporary.outputStream()).buffered()).use { out ->
            out.writeLong(print.durationMs)
            out.writeInt(print.frames.size)
            print.frames.forEach { out.write(it) }
            val audio = print.audio
            out.writeInt(audio?.size ?: -1)
            audio?.forEach { out.writeFloat(it) }
        }
        temporary.renameTo(file(key))
    }
}
