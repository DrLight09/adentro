package io.github.drlight09.adentro.editor

/** Recortar: queda lo de en medio. Cortar: se quita lo de en medio. Dividir: dos bloques. */
enum class PreCutMode { TRIM, CUT, SPLIT }

data class PreCut(val timeline: Timeline, val selected: Int)

/**
 * Aplica el corte previo al bloque [id]. [a] y [b] son instantes del archivo original ([b] queda fuera).
 * Si no cambia nada o algún bloque quedaría diminuto, devuelve el mismo proyecto. Si se parte, queda
 * elegido el de la derecha.
 */
fun Timeline.precut(id: Int, mode: PreCutMode, a: Long, b: Long): PreCut {
    val same = PreCut(this, id)
    val index = clips.indexOfFirst { it.id == id }
    val clip = clips.getOrNull(index) ?: return same
    val lo = clip.startMs
    val hi = clip.endMs
    val from = a.coerceIn(lo, hi)
    val to = b.coerceIn(lo, hi)
    // Al quitar lo de en medio, un resto demasiado corto para ser un bloque se quita también.
    fun snap(x: Long) = if (x - lo < MIN_CLIP_MS) lo else if (hi - x < MIN_CLIP_MS) hi else x
    val ranges = when (mode) {
        PreCutMode.TRIM -> if (to - from < MIN_CLIP_MS) return same else listOf(from to to)
        PreCutMode.CUT -> {
            if (to <= from) return same
            listOf(lo to snap(from), snap(to) to hi).filter { it.second > it.first }
        }
        PreCutMode.SPLIT ->
            if (from - lo < MIN_CLIP_MS || hi - from < MIN_CLIP_MS) return same else listOf(lo to from, from to hi)
    }
    if (ranges.isEmpty() || ranges == listOf(lo to hi)) return same
    val parts = ranges.mapIndexed { i, (start, end) -> clip.copy(id = if (i == 0) clip.id else nextId, startMs = start, endMs = end) }
    val next = copy(
        clips = clips.take(index) + parts + clips.drop(index + 1),
        nextId = if (parts.size > 1) nextId + 1 else nextId,
    )
    return PreCut(next, parts.last().id)
}
