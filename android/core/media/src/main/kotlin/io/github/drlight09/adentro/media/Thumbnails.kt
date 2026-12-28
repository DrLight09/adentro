package io.github.drlight09.adentro.media

import android.content.ContentResolver
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Miniaturas del sistema con caché en memoria; se cancelan al salir de pantalla. */
object Thumbnails {
    private val pool = Executors.newFixedThreadPool(4)
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount / 1024
    }

    private fun key(media: Media, px: Int) = "${media.id}:${media.modifiedSeconds}:$px"

    fun cached(media: Media, px: Int): Bitmap? = cache.get(key(media, px))

    suspend fun load(resolver: ContentResolver, media: Media, px: Int): Bitmap? =
        cached(media, px) ?: suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            pool.execute {
                if (!continuation.isActive) return@execute
                val bitmap = runCatching { resolver.loadThumbnail(media.uri, Size(px, px), signal) }.getOrNull()
                if (bitmap != null) cache.put(key(media, px), bitmap)
                continuation.resume(bitmap)
            }
        }
}
