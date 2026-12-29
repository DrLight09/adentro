package io.github.drlight09.adentro.duplicates.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.drlight09.adentro.duplicates.AUDIO_STEP_MS
import io.github.drlight09.adentro.duplicates.Picture
import io.github.drlight09.adentro.duplicates.Still
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

fun sha256(context: Context, uri: Uri, pause: () -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    context.contentResolver.openInputStream(uri)!!.use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            pause()
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/** La transparencia se pinta sobre un tablero gris para que ningún dibujo quede invisible. */
internal fun picture(bitmap: Bitmap): Picture {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
        val p = pixels[i]
        val alpha = p ushr 24
        if (alpha == 255) continue
        val back = if (((i % w) / 8 + (i / w) / 8) % 2 == 0) 96 else 160
        fun mix(shift: Int) = ((p shr shift and 255) * alpha + back * (255 - alpha)) / 255
        pixels[i] = (255 shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }
    return Picture.fromArgb(pixels, w, h)
}

class LoadedImage(val still: Still, val animated: Boolean)

fun readImage(context: Context, uri: Uri): LoadedImage {
    var pixels = 0L
    var animated = false
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        pixels = info.size.width.toLong() * info.size.height
        animated = info.isAnimated
        val long = max(info.size.width, info.size.height)
        if (long > 1024) decoder.setTargetSize(max(1, info.size.width * 1024 / long), max(1, info.size.height * 1024 / long))
    }
    val takenAt = runCatching {
        context.contentResolver.openInputStream(uri)!!.use { input ->
            val exif = ExifInterface(input)
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?.let { it + "." + exif.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL).orEmpty() }
        }
    }.getOrNull()
    val loaded = picture(bitmap)
    bitmap.recycle()
    return LoadedImage(Still(loaded, takenAt, pixels), animated)
}

/** null = no hay pista de audio. Un arreglo vacío = la hay, pero no se pudo leer. */
fun readAudio(context: Context, uri: Uri, pause: () -> Unit): FloatArray? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    var hasTrack = false
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        hasTrack = true
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()

        val levels = ArrayList<Float>()
        val limit = (60 * 60 * 1000 / AUDIO_STEP_MS).toInt()
        var perWindow = 0
        var isFloat = false
        var sum = 0.0
        var count = 0
        var inputDone = false
        var idle = 0
        val info = MediaCodec.BufferInfo()

        fun readFormat(output: MediaFormat) {
            val rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            perWindow = max(1, (rate * AUDIO_STEP_MS / 1000).toInt() * channels)
            isFloat = output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) == 4
        }

        while (levels.size < limit) {
            pause()
            while (!inputDone) {
                val index = decoder.dequeueInputBuffer(0)
                if (index < 0) break
                run {
                    val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val index = decoder.dequeueOutputBuffer(info, 2_000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) readFormat(decoder.outputFormat)
            if (index < 0) {
                if (inputDone && ++idle > 1000) break
                continue
            }
            idle = 0
            if (perWindow == 0) readFormat(decoder.outputFormat)
            val buffer = decoder.getOutputBuffer(index)!!.order(ByteOrder.nativeOrder())
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            // Se copia el búfer de una vez y basta una de cada cuatro muestras para medir el volumen.
            val floats = if (isFloat) buffer.asFloatBuffer().let { b -> FloatArray(b.remaining()).also { b.get(it) } } else null
            val shorts = if (isFloat) null else buffer.asShortBuffer().let { b -> ShortArray(b.remaining()).also { b.get(it) } }
            val length = floats?.size ?: shorts!!.size
            var at = 0
            while (at < length) {
                val take = minOf(perWindow - count, length - at)
                var k = at + (4 - count % 4) % 4
                while (k < at + take) {
                    val sample = if (floats != null) floats[k].toDouble() else shorts!![k] / 32768.0
                    sum += sample * sample
                    k += 4
                }
                at += take
                count += take
                if (count == perWindow) {
                    levels += ln(1 + 100 * sqrt(sum / ((count + 3) / 4))).toFloat()
                    sum = 0.0
                    count = 0
                }
            }
            decoder.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return levels.toFloatArray()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        return if (hasTrack) FloatArray(0) else throw e
    } finally {
        codec?.release()
        extractor.release()
    }
}
