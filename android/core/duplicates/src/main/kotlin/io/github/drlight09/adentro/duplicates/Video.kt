package io.github.drlight09.adentro.duplicates

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val FRAME_STEP_MS = 250L
const val AUDIO_STEP_MS = 50L
/** Lado de cada cuadro de la huella (gris). */
const val GRID = 64
private const val SMALL = 32
private const val CELLS = SMALL * SMALL

/**
 * Huella de un video: un cuadro pequeño cada [FRAME_STEP_MS] y el volumen cada [AUDIO_STEP_MS].
 * audio: null si no tiene; vacío si lo tiene pero no se pudo leer.
 */
class VideoPrint(val durationMs: Long, val frames: List<ByteArray>, val audio: FloatArray?) {

    /** Zona con imagen, sin franjas negras fijas: izquierda, arriba, derecha, abajo (excluyentes). */
    private val box: IntArray by lazy {
        val rows = IntArray(GRID)
        val columns = IntArray(GRID)
        for (frame in frames) for (y in 0 until GRID) for (x in 0 until GRID) {
            val v = frame[y * GRID + x].toInt() and 255
            if (v > rows[y]) rows[y] = v
            if (v > columns[x]) columns[x] = v
        }
        fun first(a: IntArray) = a.indexOfFirst { it >= 28 }
        fun last(a: IntArray) = a.indexOfLast { it >= 28 } + 1
        val result = intArrayOf(first(columns), first(rows), last(columns), last(rows))
        // Si casi todo es negro no se recorta: no hay forma de saber dónde está la imagen.
        if (result[0] < 0 || result[2] - result[0] < GRID / 3 || result[3] - result[1] < GRID / 3) intArrayOf(0, 0, GRID, GRID)
        else result
    }

    /** Cuadros normalizados (media 0, norma 1), con un recorte central [zoom] y en espejo si se pide. */
    internal fun vectors(zoom: Float, mirrored: Boolean): List<Cell> {
        val (left, top, right, bottom) = box
        val w = (right - left) * zoom
        val h = (bottom - top) * zoom
        val x0 = left + (right - left - w) / 2
        val y0 = top + (bottom - top - h) / 2
        return frames.map { frame ->
            val out = FloatArray(CELLS)
            for (j in 0 until SMALL) for (i in 0 until SMALL) {
                var sum = 0
                for (dy in 0..1) for (dx in 0..1) {
                    val x = (x0 + (i + 0.25f + 0.5f * dx) * w / SMALL).toInt().coerceIn(0, GRID - 1)
                    val y = (y0 + (j + 0.25f + 0.5f * dy) * h / SMALL).toInt().coerceIn(0, GRID - 1)
                    sum += frame[y * GRID + x].toInt() and 255
                }
                out[j * SMALL + if (mirrored) SMALL - 1 - i else i] = sum / 4f
            }
            val mean = out.average().toFloat()
            var energy = 0f
            for (k in out.indices) { out[k] -= mean; energy += out[k] * out[k] }
            val flat = energy < CELLS * 36f
            if (!flat) { val norm = sqrt(energy); for (k in out.indices) out[k] /= norm }
            Cell(out, tiny(out), mean, flat)
        }
    }
}

/** [small]: versión de 8×8 para buscar el desfase sin coste cuadrático en videos largos. */
internal class Cell(val v: FloatArray, val small: FloatArray, val mean: Float, val flat: Boolean)

private fun tiny(v: FloatArray): FloatArray {
    val out = FloatArray(64)
    for (j in 0 until SMALL) for (i in 0 until SMALL) out[(j / 4) * 8 + i / 4] += v[j * SMALL + i]
    var energy = 0f
    for (x in out) energy += x * x
    if (energy > 0f) { val norm = sqrt(energy); for (k in out.indices) out[k] /= norm }
    return out
}

private fun roughly(a: Cell, b: Cell): Boolean {
    if (a.flat || b.flat) return a.flat && b.flat && abs(a.mean - b.mean) < 10f
    var sum = 0f
    for (i in 0 until 64) sum += a.small[i] * b.small[i]
    return sum >= FRAME_MATCH
}

private fun alike(a: Cell, b: Cell): Float {
    if (a.flat || b.flat) return if (a.flat && b.flat && abs(a.mean - b.mean) < 10f) 1f else 0f
    var sum = 0f
    for (i in 0 until CELLS) sum += a.v[i] * b.v[i]
    return sum
}

private const val FRAME_MATCH = 0.90f

/** [offset]: b[i + offset] corresponde a a[i]. */
/** [exact]: parecido medio sin holgura; desempata entre desfases vecinos. */
private class Alignment(val offset: Int, val matched: Int, val overlap: Int, val exact: Float) {
    val ratio get() = if (overlap == 0) 0f else matched.toFloat() / overlap
}

private fun measure(a: List<Cell>, b: List<Cell>, offset: Int, stride: Int): Alignment {
    var matched = 0
    var overlap = 0
    var sum = 0f
    var i = max(0, -offset)
    while (i < a.size && i + offset < b.size) {
        val j = i + offset
        overlap++
        // Se admite un desajuste de una muestra.
        val here = alike(a[i], b[j])
        sum += here
        if (here >= FRAME_MATCH ||
            (j > 0 && alike(a[i], b[j - 1]) >= FRAME_MATCH) ||
            (j + 1 < b.size && alike(a[i], b[j + 1]) >= FRAME_MATCH)
        ) matched++
        i += stride
    }
    return Alignment(offset, matched, overlap, if (overlap == 0) 0f else sum / overlap)
}

/** El mejor desfase. Exige solapar al menos el 60 % del más corto. */
private fun align(a: List<Cell>, b: List<Cell>, pause: () -> Unit): Alignment? {
    val short = min(a.size, b.size)
    val need = max(8, (short * 0.6f).roundToInt())
    if (short < need) return null
    val offsets = (need - a.size)..(b.size - need)
    // Paso grueso: como mucho 160 cuadros de muestra por desfase, comparados a 8×8.
    val step = max(1, a.size / 160)
    val ratios = FloatArray(offsets.last - offsets.first + 1)
    for (offset in offsets) {
        if (offset % 64 == 0) pause()
        var matched = 0
        var seen = 0
        var i = max(0, -offset)
        while (i < a.size && i + offset < b.size) {
            val j = i + offset
            seen++
            if (roughly(a[i], b[j]) || (j > 0 && roughly(a[i], b[j - 1])) || (j + 1 < b.size && roughly(a[i], b[j + 1]))) matched++
            i += step
        }
        ratios[offset - offsets.first] = if (seen < 4) 0f else matched.toFloat() / seen
    }
    val coarse = offsets.sortedWith(compareByDescending<Int> { ratios[it - offsets.first] }.thenBy { abs(it) }).take(8)
    // Paso fino, con los vecinos de los mejores.
    return coarse.flatMap { listOf(it - 1, it, it + 1) }.distinct().filter { it in offsets }
        .map { pause(); measure(a, b, it, max(1, short / 600)) }
        .maxWithOrNull(compareBy<Alignment> { (it.ratio * 100).roundToInt() }.thenBy { it.exact }.thenBy { it.overlap })
}

/** Parecido del volumen con b desplazado [lag] muestras; null si no hay con qué medir. */
private fun correlation(a: FloatArray, b: FloatArray, lag: Int): Float? {
    val from = max(0, -lag)
    val to = min(a.size, b.size - lag)
    val count = to - from
    if (count < 40) return null
    var ma = 0f
    var mb = 0f
    for (i in from until to) { ma += a[i]; mb += b[i + lag] }
    ma /= count
    mb /= count
    var va = 0f
    var vb = 0f
    var cov = 0f
    for (i in from until to) {
        val x = a[i] - ma
        val z = b[i + lag] - mb
        va += x * x; vb += z * z; cov += x * z
    }
    if (va / count < 0.01f || vb / count < 0.01f) return null
    return cov / sqrt(va * vb)
}

private fun varied(cells: List<Cell>): Boolean {
    val first = cells.firstOrNull() ?: return false
    return cells.count { alike(first, it) < 0.93f } >= max(2, cells.size / 10)
}

/** Escenas realmente distintas, no solo movimiento dentro del mismo fondo. */
private fun changesScene(cells: List<Cell>): Boolean {
    val first = cells.firstOrNull() ?: return false
    return cells.count { alike(first, it) < 0.6f } >= max(2, cells.size / 5)
}

private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.1f s", ms / 1000.0)

fun judgeVideos(a: VideoPrint, b: VideoPrint, pause: () -> Unit = {}): Verdict {
    if (a.frames.size < 8 || b.frames.size < 8) return Verdict(Category.DISTINCT, listOf("Video demasiado breve"))
    val plain = b.vectors(1f, false)
    var cells = a.vectors(1f, false)
    var best = align(cells, plain, pause)
    var variant = ""
    fun good(x: Alignment?) = x != null && x.ratio >= 0.92f

    // Solo si no coincide tal cual: otro encuadre (recorte o zoom) y después en espejo.
    val tries = listOf(
        Triple(0.9f to 1f, false, "con distinto encuadre"), Triple(1f to 0.9f, false, "con distinto encuadre"),
        Triple(0.8f to 1f, false, "con distinto encuadre"), Triple(1f to 0.8f, false, "con distinto encuadre"),
        Triple(1f to 1f, true, "volteado en espejo"),
    )
    for ((zoom, mirrored, name) in tries) {
        if (good(best)) break
        val x = a.vectors(zoom.first, mirrored)
        val found = align(x, b.vectors(zoom.second, false), pause) ?: continue
        if (found.ratio > (best?.ratio ?: 0f) + 0.05f) {
            best = found
            cells = x
            variant = name
        }
    }
    val found = best ?: return Verdict(Category.DISTINCT, listOf("Duraciones demasiado distintas para solaparse"))
    val offset = found.offset * FRAME_STEP_MS
    val shared = (min(a.frames.size, b.frames.size - found.offset) - max(0, -found.offset)) * FRAME_STEP_MS
    val detail = "${(found.ratio * 100).roundToInt()} % de los cuadros coincide en ${seconds(shared)}; " +
        "duran ${seconds(a.durationMs)} y ${seconds(b.durationMs)}; desfase ${seconds(offset)}"

    val score = found.ratio
    fun verdict(category: Category, reasons: List<String>) = Verdict(category, reasons, offset, score)
    if (found.ratio < 0.92f) {
        return if (found.ratio >= 0.4f) verdict(Category.SIMILAR, listOf("Comparten parte de las escenas", detail))
        else verdict(Category.DISTINCT, listOf(detail))
    }

    val sa = a.audio?.takeUnless { it.isNotEmpty() && silent(it) }
    val sb = b.audio?.takeUnless { it.isNotEmpty() && silent(it) }
    val lag = (offset / AUDIO_STEP_MS).toInt()
    // ±3 s: el sonido y la imagen de un archivo recortado no siempre empiezan a la vez.
    val sound = if (sa == null || sb == null) null else (lag - 60..lag + 60).mapNotNull { correlation(sa, sb, it) }.maxOrNull()
    val silentBoth = sa == null && sb == null

    val whole = abs(a.durationMs - b.durationMs) <= max(1000L, max(a.durationMs, b.durationMs) / 100) &&
        shared >= max(a.durationMs, b.durationMs) * 0.97f - 1000
    val notes = listOf(detail) + listOfNotNull(
        variant.takeIf { it.isNotEmpty() }?.let { "Coincide $it" },
        sound?.let { "Parecido del sonido ${(it * 100).roundToInt()} %" },
        "Primero: ${heard(a.audio)}; segundo: ${heard(b.audio)}".takeIf { sound == null },
    )
    // Un tramo largo, con escenas que cambian y casi todo igual, basta para señalar un fragmento (nunca se borra en bloque).
    val clearFragment = !whole && found.ratio >= 0.97f && shared >= 60_000 && changesScene(cells) && variant != "volteado en espejo"
    // Con imagen casi fija (misma sala, mismo fondo) la imagen sola no demuestra nada: decide el sonido.
    if (sound != null && sound < Limits.AUDIO) {
        return if (clearFragment) verdict(Category.FRAGMENT, listOf("La misma imagen en un tramo largo; el sonido difiere") + notes)
        else verdict(Category.SIMILAR, listOf("Misma imagen con sonido distinto") + notes)
    }
    if (sound == null && !(silentBoth && varied(cells))) {
        return if (clearFragment) verdict(Category.FRAGMENT, listOf("La misma imagen en un tramo largo, sin sonido que comparar") + notes)
        else verdict(Category.SIMILAR, listOf("La imagen coincide, pero no hay sonido con que confirmarlo") + notes)
    }
    if (variant == "volteado en espejo") return verdict(Category.SIMILAR, listOf("Es el mismo video volteado") + notes)

    return if (whole) verdict(Category.SAME_CAPTURE, listOf("El mismo video de principio a fin") + notes)
    else verdict(Category.FRAGMENT, listOf("Coinciden ${seconds(shared)}; no duran lo mismo o no empiezan igual") + notes)
}

fun silent(audio: FloatArray): Boolean {
    if (audio.isEmpty()) return false
    val mean = audio.average()
    return audio.sumOf { (it - mean) * (it - mean) } / audio.size < 0.01
}

/** Estado del sonido, para los informes. */
fun heard(audio: FloatArray?): String = when {
    audio == null -> "sin audio"
    audio.isEmpty() -> "audio ilegible"
    silent(audio) -> "audio en silencio"
    else -> "con audio"
}
