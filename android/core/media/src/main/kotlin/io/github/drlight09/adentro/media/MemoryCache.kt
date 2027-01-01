package io.github.drlight09.adentro.media

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Única memoria de la app para miniaturas, fotos abiertas y datos ya leídos. Con un solo límite,
 * lo más reciente se queda y entre todas las pantallas nunca se pasa de un tercio de la memoria.
 */
object MemoryCache {
    private val values = object : LruCache<String, Any>((Runtime.getRuntime().maxMemory() / 3 / 1024).toInt()) {
        override fun sizeOf(key: String, value: Any) = if (value is Bitmap) value.allocationByteCount / 1024 else 4
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String): T? = values.get(key) as T?

    fun put(key: String, value: Any) {
        values.put(key, value)
    }
}
