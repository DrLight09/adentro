package io.github.drlight09.adentro.ui

import io.github.drlight09.adentro.media.MemoryCache
import androidx.compose.runtime.*

/**
 * Como produceState, pero recuerda el resultado de [key]. Con [refresh] muestra lo guardado y lo
 * vuelve a consultar por detrás, para datos que pueden cambiar.
 */
@Composable
fun <T : Any> cachedState(key: String, refresh: Boolean = false, load: suspend () -> T?): State<T?> {
    val state = remember(key) { mutableStateOf(MemoryCache.get<T>(key)) }
    LaunchedEffect(key) {
        if (state.value == null || refresh) load()?.let {
            MemoryCache.put(key, it)
            state.value = it
        }
    }
    return state
}
