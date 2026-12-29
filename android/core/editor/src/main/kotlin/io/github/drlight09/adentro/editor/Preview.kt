package io.github.drlight09.adentro.editor

import kotlin.math.roundToInt

/**
 * Puerta delante del reproductor: CompositionPlayer falla (NullPointerException) si se le pide buscar
 * antes de tener una composición. Toda carga, búsqueda y reproducción pasa por aquí.
 */
class PreviewGate<C>(
    private val onLoad: (C, Long) -> Unit,
    private val onSeek: (Long) -> Unit,
    private val onPlay: () -> Unit,
) {
    var ready = false
        private set

    fun load(content: C, positionMs: Long) {
        onLoad(content, positionMs)
        ready = true // solo si la carga no lanzó
    }

    /** Sin contenido no se hace nada: la posición pedida se aplica al cargar. */
    fun seek(ms: Long) {
        if (ready) onSeek(ms)
    }

    fun play() {
        if (ready) onPlay()
    }
}

/** El mayor rectángulo de proporción [ratio] (ancho/alto) que cabe en el hueco. */
fun fit(width: Int, height: Int, ratio: Float): Size {
    if (width <= 0 || height <= 0 || ratio <= 0f) return Size(maxOf(width, 0), maxOf(height, 0))
    return if (width / ratio <= height) Size(width, (width / ratio).roundToInt())
    else Size((height * ratio).roundToInt(), height)
}
