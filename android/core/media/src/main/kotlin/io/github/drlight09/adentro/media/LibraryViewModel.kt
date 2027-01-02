package io.github.drlight09.adentro.media

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryState(
    val access: MediaAccess = MediaAccess.NONE,
    /** Sin los álbumes ocultos. */
    val items: List<Media> = emptyList(),
    /** Solo para la sección Ocultos. */
    val concealed: List<Media> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val resolver = application.contentResolver
    private val mutable = MutableStateFlow(LibraryState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(wait = 500)
    }

    init {
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        // Al ocultar o mostrar se reparte lo ya leído, sin esperar a leer de nuevo.
        viewModelScope.launch {
            AlbumPrivacy.changes(application).collect { hidden ->
                val now = mutable.value
                val (concealed, visible) = (now.items + now.concealed).sortedByDescending { it.dateMillis }
                    .partition { it.albumId in hidden }
                mutable.value = now.copy(items = visible, concealed = concealed)
            }
        }
    }

    fun refresh(wait: Long = 0) {
        job?.cancel()
        job = viewModelScope.launch {
            delay(wait)
            val access = mediaAccess(getApplication())
            if (access == MediaAccess.NONE) {
                mutable.value = LibraryState()
                return@launch
            }
            mutable.value = mutable.value.copy(access = access, loading = true, error = null)
            val result = withContext(Dispatchers.IO) { runCatching { loadMedia(getApplication()) } }
            mutable.value = result.fold(
                onSuccess = {
                    // Si se ocultó algo mientras se leía, manda lo de ahora.
                    val hidden = AlbumPrivacy.concealed(getApplication())
                    val (concealed, visible) = (it.visible + it.concealed).sortedByDescending { m -> m.dateMillis }
                        .partition { m -> m.albumId in hidden }
                    LibraryState(access, visible, concealed)
                },
                onFailure = { mutable.value.copy(loading = false, error = "No pude leer tus archivos.") },
            )
        }
    }

    override fun onCleared() = resolver.unregisterContentObserver(observer)
}
