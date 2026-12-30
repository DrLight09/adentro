package io.github.drlight09.adentro.editor

import kotlin.math.roundToLong

/** El archivo entero de un bloque a velocidad normal, para mover sus bordes: el tiempo es el del original. */
fun Timeline.whole(id: Int, sourceMs: Long): Timeline =
    copy(clips = clips.filter { it.id == id }.map { it.copy(startMs = 0, endMs = sourceMs, speed = 1f) })

/** Un bloque sin encuadre ni lona, para encuadrarlo viendo el cuadro completo. */
fun Timeline.uncropped(id: Int): Timeline = Timeline(clips.filter { it.id == id }.map { it.copy(crop = null) }, nextId)

/**
 * Adónde saltar al tocar el bloque [id] estando en [position]: a su último cuadro si está a la izquierda,
 * al primero si está a la derecha. Null si el cursor ya está en él.
 */
fun Timeline.jump(id: Int, position: Long, fps: Double): Long? {
    val target = clips.indexOfFirst { it.id == id }
    val current = locate(position)?.first ?: return null
    if (target < 0 || target == current) return null
    val start = startOf(target)
    if (target > current) return start
    val clip = clips[target]
    val frame = (1000.0 / (fps * clip.speed)).roundToLong().coerceAtLeast(1)
    return maxOf(start, start + clip.outputMs - frame)
}
