package io.github.drlight09.adentro.editor

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** La «lona»: proporción del resultado (0 = la del primer tramo) y si el video la rellena. */
data class Format(val ratio: Float = 0f, val fill: Boolean = false, val color: Int = BLACK)

/** Color de los bordes, en ARGB. */
const val BLACK = -0x1000000

/** Rectángulo en fracciones del cuadro, con el origen arriba a la izquierda. */
data class Area(val x: Float = 0f, val y: Float = 0f, val w: Float = 1f, val h: Float = 1f) {
    /** El mismo recorte visto en el cuadro volteado de izquierda a derecha. */
    fun mirrored() = copy(x = (1f - x - w).coerceAtLeast(0f))

    /** El mismo recorte visto en el cuadro girado un cuarto de vuelta. */
    fun turned(clockwise: Boolean) =
        if (clockwise) Area((1f - y - h).coerceAtLeast(0f), x, h, w) else Area(y, (1f - x - w).coerceAtLeast(0f), h, w)

    fun move(dx: Float, dy: Float) = copy(x = (x + dx).coerceIn(0f, 1f - w), y = (y + dy).coerceIn(0f, 1f - h))

    /**
     * Arrastra una esquina o un lado; lo opuesto queda fijo. [west]/[north] en null = ese eje no se arrastra.
     * [k] = w/h en fracciones (0 = libre).
     */
    fun drag(west: Boolean?, north: Boolean?, dx: Float, dy: Float, k: Float): Area {
        val ax = if (west == true) x + w else x
        val ay = if (north == true) y + h else y
        val maxW = if (west == true) ax else 1 - ax
        val maxH = if (north == true) ay else 1 - ay
        var nw = if (west == null) w else (w + if (west) -dx else dx).coerceIn(min(MIN, maxW), maxW)
        var nh = if (north == null) h else (h + if (north) -dy else dy).coerceIn(min(MIN, maxH), maxH)
        if (k > 0) {
            if (west == null) nw = nh * k
            nw = minOf(nw, maxW, maxH * k)
            nh = nw / k
        }
        return Area(if (west == true) ax - nw else min(ax, 1 - nw), if (north == true) ay - nh else min(ay, 1 - nh), nw, nh)
    }

    companion object {
        private const val MIN = 0.05f

        /** El mayor recorte centrado con [k] = w/h en fracciones. */
        fun centered(k: Float): Area {
            val w = min(1f, k)
            val h = w / k
            return Area((1 - w) / 2, (1 - h) / 2, w, h)
        }
    }
}

data class Size(val width: Int, val height: Int)

private fun even(n: Float) = max(2, (n / 2).roundToInt() * 2)

/** Píxeles visibles de un tramo cuyo archivo mide [source]: girado y después recortado. */
fun Clip.visible(source: Size): Pair<Float, Float> {
    val turned = rotation % 180 != 0
    val w = if (turned) source.height else source.width
    val h = if (turned) source.width else source.height
    return w * (crop?.w ?: 1f) to h * (crop?.h ?: 1f)
}

/** Tamaño del resultado. [side] fija el lado corto, subiendo o bajando (0 = el del original). */
fun Timeline.outputSize(side: Int = 0, sourceOf: (Clip) -> Size): Size {
    val sizes = clips.map { it.visible(sourceOf(it)) }
    val (w, h) = sizes.firstOrNull() ?: return Size(0, 0)
    // El primer bloque manda, en proporción y en tamaño: él no lleva borde y los demás se acomodan a él.
    val long = max(w, h)
    val aspect = if (format.ratio > 0) format.ratio else w / h
    var width = if (aspect < 1) long * aspect else long
    var height = if (aspect < 1) long else long / aspect
    val short = min(width, height)
    if (side > 0) {
        width *= side / short
        height *= side / short
    }
    return Size(even(width), even(height))
}

/** Bitrate de video: [level] sobre el del original, ajustado a los píxeles que quedan. */
fun videoBitrate(original: Long, level: Float, out: Size, full: Size): Int {
    val pixels = out.width.toDouble() * out.height / (full.width.toDouble() * full.height)
    return max(400_000.0, max(original, 500_000L) * level * pixels.pow(0.75)).toInt()
}
