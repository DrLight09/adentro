package io.github.drlight09.adentro.media

import java.io.ByteArrayOutputStream
import android.util.LruCache
import android.graphics.BitmapFactory
import android.content.ContentResolver
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.util.Size
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Miniaturas del sistema con caché en memoria; se cancelan al salir de pantalla. */
object Thumbnails {
    private val pool = Executors.newFixedThreadPool(4)
    private fun key(media: Media, px: Int) = "${media.id}:${media.modifiedSeconds}:$px"

    /** Copia comprimida (unos 20 KB por foto): caben más de mil aunque la imagen ya se haya soltado. */
    private val small = object : LruCache<String, ByteArray>(24 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size / 1024 + 1
    }

    /** Lo ya visto sale en el primer cuadro, sin parpadeo. */
    fun cached(media: Media, px: Int): Bitmap? {
        val key = key(media, px)
        MemoryCache.get<Bitmap>(key)?.let { return it }
        val bytes = small.get(key) ?: return null
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.also { MemoryCache.put(key, it) }
    }

    suspend fun load(resolver: ContentResolver, media: Media, px: Int): Bitmap? =
        cached(media, px) ?: suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            pool.execute {
                if (!continuation.isActive) return@execute
                val bitmap = runCatching { resolver.loadThumbnail(media.uri, Size(px, px), signal)
                    // La mitad de memoria por miniatura: caben el doble sin volver a cargarlas.
                    .let { it.copy(Bitmap.Config.RGB_565, false) ?: it } }.getOrNull()
                if (bitmap != null) {
                    MemoryCache.put(key(media, px), bitmap)
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    small.put(key(media, px), out.toByteArray())
                }
                continuation.resume(bitmap)
            }
        }
}
