package io.github.drlight09.adentro.editor

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** La «lona»: proporción del resultado (0 = la del primer tramo) y si el video la rellena. */
data class Format(val ratio: Float = 0f, val fill: Boolean = false)

/** Color normal de los bordes, en ARGB. */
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
fun Timeline.outputSize(side: Int = 0, grow: Float = 0f, sourceOf: (Clip) -> Size): Size {
    val sizes = clips.map { it.visible(sourceOf(it)) }
    val (w, h) = sizes.firstOrNull() ?: return Size(0, 0)
    // El primer bloque manda en la proporción. El tamaño es el que deja a todos los bloques sin encoger,
    // con el tope del lado más largo que exista de verdad.
    val aspect = if (format.ratio > 0) format.ratio else w / h
    val needed = sizes.maxOf { (cw, ch) -> if (cw / ch >= aspect) max(cw, cw / aspect) else max(ch, ch * aspect) }
    // [grow] deja que el lienzo pase de ese tope (hasta esa medida) para no encoger a ningún bloque.
    val long = min(needed, max(grow, sizes.maxOf { max(it.first, it.second) }))
    var width = if (aspect < 1) long * aspect else long
    var height = if (aspect < 1) long else long / aspect
    val short = min(width, height)
    if (side > 0) {
        width *= side / short
        height *= side / short
    }
    return Size(even(width), even(height))
}

/** Mínimo para que «como el original» no salga blando: 0,12 bits por píxel y cuadro. */
fun sharpFloor(out: Size, fps: Double): Int = (out.width.toDouble() * out.height * fps.coerceIn(24.0, 60.0) * 0.12).toInt()

/** Bitrate de video: [level] sobre el del original, ajustado a los píxeles que quedan. */
fun videoBitrate(original: Long, level: Float, out: Size, full: Size): Int {
    val pixels = out.width.toDouble() * out.height / (full.width.toDouble() * full.height)
    return max(400_000.0, max(original, 500_000L) * level * pixels.pow(0.75)).toInt()
}

/**
 * Vista «dimensiones originales», solo para editar: un lienzo común donde cada bloque conserva su tamaño
 * respecto de los demás. [scale] es el mismo para todos y solo baja de 1 si el lienzo pasa del límite.
 */
data class OriginalView(val canvas: Size, val scale: Float) {
    /** Lo que ocupa en el lienzo un bloque con [visible] píxeles. */
    fun size(visible: Pair<Float, Float>) = Size(
        min(even(visible.first * scale), canvas.width),
        min(even(visible.second * scale), canvas.height),
    )

    /** Lo mismo, centrado y en fracciones del lienzo. */
    fun area(visible: Pair<Float, Float>): Area {
        val (width, height) = size(visible)
        val w = width.toFloat() / canvas.width
        val h = height.toFloat() / canvas.height
        return Area((1 - w) / 2, (1 - h) / 2, w, h)
    }
}

/** El lienzo es el menor rectángulo donde caben todos los bloques. Necesita al menos uno. */
fun Timeline.originalView(limit: Int = 1920, sourceOf: (Clip) -> Size): OriginalView {
    val sizes = clips.map { it.visible(sourceOf(it)) }
    val width = sizes.maxOf { it.first }
    val height = sizes.maxOf { it.second }
    val scale = min(1f, limit / max(width, height))
    return OriginalView(Size(even(width * scale), even(height * scale)), scale)
}

/** Opción «Calidad original»: margen sobre el bitrate del original para que no se note la recodificación. */
const val SAME_QUALITY = 2f

/** Sin ningún cambio visual: los cuadros pueden copiarse (el tramo puede estar recortado). */
private fun Clip.sameFrames() = speed == 1f && rotation == 0 && !mirror && crop == null && holdMs == 0L

/** Un bloque sin cambios visuales, recortado o no. */
fun Timeline.keepsFrames() = format.ratio == 0f && clips.singleOrNull()?.sameFrames() == true

/** La imagen sale tal como entró (un bloque entero, sin cambios visuales): no hace falta recodificarla. */
fun Timeline.keepsPicture(sourceMs: Long) = keepsFrames() && clips[0].startMs == 0L && clips[0].endMs == sourceMs

/** Varios videos enteros sin cambios visuales. Falta comprobar que sus formatos sean idénticos. */
fun Timeline.joinsWhole(sourceMs: (Clip) -> Long) = format.ratio == 0f && clips.size > 1 &&
    clips.all { it.sameFrames() && it.startMs == 0L && it.endMs == sourceMs(it) }

/** El sonido sale tal como entró (puede estar recortado): no hace falta recodificarlo. */
fun Timeline.keepsSound(): Boolean {
    val c = clips.singleOrNull() ?: return false
    return c.speed == 1f && c.volume == 100 && !c.muted && c.holdMs == 0L
}
