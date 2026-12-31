package io.github.drlight09.adentro.editor

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

/** Un tramo de un video de origen. Los tiempos [startMs] y [endMs] son del archivo original. */
data class Clip(
    val id: Int,
    val source: Int,
    val startMs: Long,
    val endMs: Long,
    val speed: Float = 1f,
    val muted: Boolean = false,
    /** Giro en sentido horario: 0, 90, 180 o 270. */
    val rotation: Int = 0,
    val mirror: Boolean = false,
    /** Encuadre sobre el cuadro ya girado y volteado. */
    val crop: Area? = null,
    /** 0 a 200; 100 es el original. */
    val volume: Int = 100,
    /** Mayor que 0: imagen fija que dura esto (el origen es la imagen). */
    val holdMs: Long = 0,
    /** Extensión antes de recortar (-1: la actual). Solo sirve para mostrar lo recortado. */
    val originMs: Long = -1,
    val originEndMs: Long = -1,
) {
    /** Lo que dura en el resultado. */
    val fromMs get() = if (originMs < 0) startMs else minOf(originMs, startMs)
    val toMs get() = if (originEndMs < 0) endMs else maxOf(originEndMs, endMs)
    val outputMs get() = if (holdMs > 0) holdMs else ((endMs - startMs) / speed).roundToLong()
}

const val MIN_CLIP_MS = 100L

/**
 * El proyecto: la lista de tramos en orden. No depende de ningún motor de video; la vista previa y la
 * exportación se construyen a partir de esto.
 */
data class Timeline(val clips: List<Clip> = emptyList(), val nextId: Int = 1, val format: Format = Format()) {
    val durationMs get() = clips.sumOf { it.outputMs }

    fun startOf(index: Int) = clips.take(index).sumOf { it.outputMs }

    /** Índice del tramo en [ms] del resultado y el instante correspondiente del archivo original. */
    fun locate(ms: Long): Pair<Int, Long>? {
        var start = 0L
        clips.forEachIndexed { index, clip ->
            if (ms < start + clip.outputMs || index == clips.lastIndex) {
                val inside = ((ms - start).coerceIn(0, clip.outputMs) * clip.speed).roundToLong()
                return index to (clip.startMs + inside).coerceAtMost(clip.endMs)
            }
            start += clip.outputMs
        }
        return null
    }

    /** Instante del cuadro anterior ([direction] = -1) o siguiente (1), según los FPS del origen. */
    fun step(ms: Long, direction: Int, fps: Double): Long {
        val (index, _) = locate(ms) ?: return ms
        val frame = 1000.0 / (fps * clips[index].speed)
        val start = startOf(index)
        val n = floor((ms - start) / frame + 0.05).toLong() + direction
        return start + ceil(n * frame - 0.001).toLong()
    }

    fun append(source: Int, durationMs: Long) =
        if (durationMs < MIN_CLIP_MS) this
        else copy(clips = clips + Clip(nextId, source, 0, durationMs), nextId = nextId + 1)

    /** Corta en dos el tramo que está en [ms]. No hace nada si algún trozo quedaría diminuto. */
    fun split(ms: Long): Timeline {
        val (index, at) = locate(ms) ?: return this
        val clip = clips[index]
        if (at - clip.startMs < MIN_CLIP_MS || clip.endMs - at < MIN_CLIP_MS) return this
        val parts = listOf(clip.copy(endMs = at, originEndMs = -1), clip.copy(id = nextId, startMs = at, originMs = -1))
        return copy(clips = clips.take(index) + parts + clips.drop(index + 1), nextId = nextId + 1)
    }

    /** Siempre queda al menos un tramo. */
    fun remove(id: Int) = if (clips.size <= 1) this else copy(clips = clips.filterNot { it.id == id })

    fun move(id: Int, step: Int): Timeline {
        val from = clips.indexOfFirst { it.id == id }
        val to = from + step
        if (from < 0 || to !in clips.indices) return this
        return copy(clips = clips.toMutableList().also { it.add(to, it.removeAt(from)) })
    }

    private fun change(id: Int, edit: (Clip) -> Clip) = copy(clips = clips.map { if (it.id == id) edit(it) else it })

    fun speed(id: Int, speed: Float) = change(id) { it.copy(speed = speed.coerceIn(0.25f, 4f)) }

    fun toggleMute(id: Int) = change(id) { it.copy(muted = !it.muted) }

    fun volume(id: Int, value: Int) = change(id) { it.copy(volume = value.coerceIn(0, 200), muted = value <= 0) }

    fun hold(id: Int, ms: Long) = change(id) { if (it.holdMs > 0) it.copy(holdMs = ms.coerceIn(100, 60_000)) else it }

    /** Inserta en [ms] la imagen fija del origen [still], partiendo el bloque si hace falta. Queda con id nextId del resultado menos 1. */
    fun freeze(ms: Long, still: Int, duration: Long = 3000): Timeline {
        val (index, at) = locate(ms) ?: return this
        val clip = clips[index]
        val base = split(ms)
        val place = if (base != this || at - clip.startMs > clip.endMs - at) index + 1 else index
        val frozen = Clip(base.nextId, still, 0, 0, rotation = clip.rotation, mirror = clip.mirror, crop = clip.crop, holdMs = duration)
        return base.copy(clips = base.clips.take(place) + frozen + base.clips.drop(place), nextId = base.nextId + 1)
    }

    fun rotate(id: Int) = change(id) { it.copy(rotation = (it.rotation + 90) % 360, crop = it.crop?.turned(!it.mirror)) }

    fun flip(id: Int) = change(id) { it.copy(mirror = !it.mirror, crop = it.crop?.mirrored()) }

    fun crop(id: Int, area: Area?) = change(id) { it.copy(crop = area) }

    fun format(value: Format) = copy(format = value)

    /** Un proyecto por bloque: cada uno con su propia proporción, sin franjas. */
    fun apart() = clips.map { Timeline(listOf(it), nextId, Format(fill = true)) }

    val muted get() = clips.isNotEmpty() && clips.all { it.muted }

    fun muteAll() = muted.let { all -> copy(clips = clips.map { it.copy(muted = !all, volume = if (all && it.volume == 0) 100 else it.volume) }) }

    /** Mueve un borde del tramo a [at] (tiempo del original), sin salirse del archivo de [sourceMs]. */
    fun setEdge(id: Int, atStart: Boolean, at: Long, sourceMs: Long) = change(id) {
        if (atStart) it.copy(originMs = it.fromMs, originEndMs = it.toMs, startMs = at.coerceIn(0, maxOf(0, it.endMs - MIN_CLIP_MS)))
        else it.copy(originMs = it.fromMs, originEndMs = it.toMs, endMs = at.coerceIn(minOf(sourceMs, it.startMs + MIN_CLIP_MS), sourceMs))
    }

    /** Recorta el tramo que está en [ms] para que empiece ([atStart]) o termine ahí. */
    fun trim(ms: Long, atStart: Boolean): Timeline {
        val (index, at) = locate(ms) ?: return this
        val clip = clips[index]
        val edited = if (atStart) clip.copy(startMs = at) else clip.copy(endMs = at)
        return if (edited.endMs - edited.startMs < MIN_CLIP_MS) this else change(clip.id) { edited }
    }
}

/** Un solo tramo entero y sin ningún cambio: se puede entregar el archivo tal cual. */
fun Timeline.untouched(sourceMs: Long): Boolean {
    val c = clips.singleOrNull() ?: return false
    return format.ratio == 0f && c.copy(originMs = -1, originEndMs = -1) == Clip(c.id, c.source, 0, sourceMs)
}
