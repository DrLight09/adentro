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
import io.github.drlight09.adentro.duplicates.GRID
import io.github.drlight09.adentro.duplicates.VideoSource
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
    var info = ""
    private var lastUs = -1L
    private var primed = false
    private var inputDone = false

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
        fun number(key: String) = if (format.containsKey(key)) format.getInteger(key) else 0
        info = "${format.getString(MediaFormat.KEY_MIME)} ${number(MediaFormat.KEY_WIDTH)}x${number(MediaFormat.KEY_HEIGHT)} giro $rotation"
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

    /** El cuadro que se ve en [targetUs]: salta al fotograma clave anterior y decodifica hasta llegar. */
    fun <T> at(targetUs: Long, pause: () -> Unit, convert: (Image) -> T): T? {
        val decoder = codec!!
        // Si está un poco más adelante se sigue leyendo; si no, se salta.
        if (lastUs < 0 || inputDone || targetUs <= lastUs || targetUs - lastUs > 1_500_000) {
            extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            if (primed) decoder.flush()
            inputDone = false
        }
        val output = MediaCodec.BufferInfo()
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
            val index = decoder.dequeueOutputBuffer(output, 10_000)
            if (index < 0) {
                check(++idle < 500) { "El decodificador dejó de responder" }
                continue
            }
            idle = 0
            val end = output.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            var result: T? = null
            if (output.size > 0) {
                primed = true
                lastUs = output.presentationTimeUs
                if (lastUs >= targetUs - 20_000 || end) {
                    result = (decoder.getOutputImage(index) ?: error("Formato de video no compatible")).use(convert)
                }
            }
            decoder.releaseOutputBuffer(index, false)
            if (result != null) return result
            if (end) {
                inputDone = true
                return null
            }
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

/**
 * Un video del teléfono. El sonido y los cuadros leídos se guardan en la caché de la app; el
 * decodificador se abre solo si hace falta un cuadro que no está.
 */
class PhoneVideo(private val context: Context, private val uri: Uri, key: String, private val pause: () -> Unit) :
    VideoSource, AutoCloseable {
    private val folder = File(context.cacheDir, "huellas").apply { mkdirs() }
    private val file = File(folder, MessageDigest.getInstance("SHA-256")
        .digest("3|$key".toByteArray()).joinToString("") { "%02x".format(it) })
    private var decoder: Video? = null
    private val frames = HashMap<Long, ByteArray>()
    private var dirty = false

    override var durationMs = 0L
        private set
    override var audio: FloatArray? = null
        private set
    var info = ""
        private set
    var fromCache = false
        private set

    init {
        fromCache = runCatching {
            DataInputStream(GZIPInputStream(file.inputStream()).buffered()).use { input ->
                durationMs = input.readLong()
                info = input.readUTF()
                val size = input.readInt()
                audio = if (size < 0) null else FloatArray(size) { input.readFloat() }
                repeat(input.readInt()) {
                    frames[input.readLong()] = ByteArray(GRID * GRID).also { grid -> input.readFully(grid) }
                }
            }
        }.isSuccess
        if (!fromCache) {
            frames.clear()
            val video = open()
            durationMs = video.durationUs / 1000
            info = video.info
            close()
            check(durationMs > 0) { "No pude leer la duración" }
            audio = readAudio(context, uri, pause)
            dirty = true
        }
    }

    private fun open() = decoder ?: Video(context, uri).also { decoder = it }

    override fun frame(ms: Long): ByteArray? {
        frames[ms]?.let { return it }
        val video = open()
        val target = ms.coerceIn(0, maxOf(0, durationMs - 300)) * 1000
        val grid = video.at(target, pause) { grid(it, video.rotation) } ?: return null
        frames[ms] = grid
        dirty = true
        return grid
    }

    /** Resumen para el informe: un cuadro «plano» es de un solo color. */
    fun summary(): String {
        val flat = frames.values.count { grid ->
            val values = grid.map { it.toInt() and 255 }
            values.max() - values.min() < 12
        }
        return "${frames.size} cuadros leídos, $flat de un solo color"
    }

    override fun close() {
        decoder?.close()
        decoder = null
    }

    fun save() {
        if (!dirty) return
        val temporary = File(folder, file.name + ".tmp")
        DataOutputStream(GZIPOutputStream(temporary.outputStream()).buffered()).use { out ->
            out.writeLong(durationMs)
            out.writeUTF(info)
            val sound = audio
            out.writeInt(sound?.size ?: -1)
            sound?.forEach { out.writeFloat(it) }
            out.writeInt(frames.size)
            frames.forEach { (time, grid) -> out.writeLong(time); out.write(grid) }
        }
        temporary.renameTo(file)
        dirty = false
    }
}

/** El cuadro que se ve en [ms] exactamente (no el fotograma clave más cercano). */
fun exactFrame(context: Context, uri: Uri, ms: Long): Bitmap? = runCatching {
    Video(context, uri).use { video ->
        val last = maxOf(0L, video.durationUs - 200_000)
        video.at(minOf(ms * 1000, if (last > 0) last else ms * 1000), {}) { bitmap(it, video.rotation) }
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

