package io.github.drlight09.adentro.duplicates

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val AUDIO_STEP_MS = 50L
/** Lado de cada cuadro muestreado (gris). */
const val GRID = 64

/**
 * Un video visto por el motor. Los cuadros se piden solo en los instantes que hacen falta.
 * audio: volumen cada [AUDIO_STEP_MS]; null si no tiene; vacío si no se pudo leer.
 */
interface VideoSource {
    val durationMs: Long
    val audio: FloatArray?
    fun frame(ms: Long): ByteArray?
}

private const val SIDE = 32
/** Cuántas de las 16 zonas pueden diferir: un parche, una marca o un subtítulo. */
private const val SPARE_ZONES = 4
private const val ZONE_LIMIT = 0.45f

private class Look(val v: FloatArray, val mean: Float, val flat: Boolean)

/** Zona con imagen, sin franjas negras fijas. */
private fun box(frames: Collection<ByteArray>): IntArray {
    val rows = IntArray(GRID)
    val columns = IntArray(GRID)
    for (f in frames) for (y in 0 until GRID) for (x in 0 until GRID) {
        val v = f[y * GRID + x].toInt() and 255
        if (v > rows[y]) rows[y] = v
        if (v > columns[x]) columns[x] = v
    }
    val r = intArrayOf(
        columns.indexOfFirst { it >= 28 }, rows.indexOfFirst { it >= 28 },
        columns.indexOfLast { it >= 28 } + 1, rows.indexOfLast { it >= 28 } + 1,
    )
    return if (r[0] < 0 || r[2] - r[0] < GRID / 3 || r[3] - r[1] < GRID / 3) intArrayOf(0, 0, GRID, GRID) else r
}

private fun look(frame: ByteArray, box: IntArray, zoom: Float = 1f, mirrored: Boolean = false): Look {
    val w = (box[2] - box[0]) * zoom
    val h = (box[3] - box[1]) * zoom
    val x0 = box[0] + (box[2] - box[0] - w) / 2
    val y0 = box[1] + (box[3] - box[1] - h) / 2
    val v = FloatArray(SIDE * SIDE)
    for (j in 0 until SIDE) for (i in 0 until SIDE) {
        var sum = 0
        for (dy in 0..1) for (dx in 0..1) {
            val x = (x0 + (i + 0.25f + 0.5f * dx) * w / SIDE).toInt().coerceIn(0, GRID - 1)
            val y = (y0 + (j + 0.25f + 0.5f * dy) * h / SIDE).toInt().coerceIn(0, GRID - 1)
            sum += frame[y * GRID + x].toInt() and 255
        }
        v[j * SIDE + if (mirrored) SIDE - 1 - i else i] = sum / 4f
    }
    val mean = v.average().toFloat()
    var energy = 0f
    for (x in v) energy += (x - mean) * (x - mean)
    val deviation = sqrt(energy / v.size)
    for (k in v.indices) v[k] = (v[k] - mean) / max(deviation, 12f)
    return Look(v, mean, deviation < 6f)
}

/** Zonas (de 16) que no coinciden. */
private fun differing(a: Look, b: Look): Int {
    if (a.flat || b.flat) return if (a.flat && b.flat && abs(a.mean - b.mean) < 10f) 0 else 16
    var count = 0
    for (zy in 0 until 4) for (zx in 0 until 4) {
        var sum = 0f
        for (y in zy * 8 until zy * 8 + 8) for (x in zx * 8 until zx * 8 + 8) sum += abs(a.v[y * SIDE + x] - b.v[y * SIDE + x])
        if (sum / 64 > ZONE_LIMIT) count++
    }
    return count
}

private fun correlation(a: FloatArray, b: FloatArray, lag: Int): Float? {
    val from = max(0, -lag)
    val to = min(a.size, b.size - lag)
    val count = to - from
    if (count < 16 || count < a.size / 2) return null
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

private fun shrink(a: FloatArray) = FloatArray(a.size / 10) { i -> var s = 0f; for (k in 0 until 10) s += a[i * 10 + k]; s / 10 }

/** Dónde suena [short] dentro de [long]: primero en grueso (cada ½ s) y luego fino. Devuelve muestras y parecido. */
private fun findSound(short: FloatArray, long: FloatArray): Pair<Int, Float>? {
    val a = shrink(short)
    val b = shrink(long)
    var coarse: Pair<Int, Float>? = null
    for (lag in -a.size / 10..b.size - a.size + a.size / 10) {
        val c = correlation(a, b, lag) ?: continue
        if (coarse == null || c > coarse.second) coarse = lag to c
    }
    val center = (coarse ?: return null).first * 10
    var best: Pair<Int, Float>? = null
    for (lag in center - 15..center + 15) {
        val c = correlation(short, long, lag) ?: continue
        if (best == null || c > best.second) best = lag to c
    }
    return best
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

private fun seconds(ms: Long) = String.format(Locale.ROOT, "%.1f s", ms / 1000.0)

/** [zones]: media de zonas distintas en los cuadros que coinciden. */
private class Check(val matched: Int, val total: Int, val zones: Float, val scenes: Int, val variant: String) {
    val ratio get() = if (total == 0) 0f else matched.toFloat() / total
}

private const val SAMPLES = 12

/** Compara cuadros repartidos del corto con los del largo desplazados [offset] ms. */
private fun check(short: VideoSource, long: VideoSource, offset: Long, zoomShort: Float, zoomLong: Float, mirrored: Boolean, name: String, pause: () -> Unit): Check {
    // Repartidos por dentro (la portada no decide) y el último cuadro.
    val times = (0 until SAMPLES).map { (short.durationMs * (it + 0.5) / SAMPLES).toLong() } + (short.durationMs - 500)
    val mine = ArrayList<Pair<Long, ByteArray>>()
    val theirs = ArrayList<ByteArray>()
    for (t in times) {
        pause()
        if (t + offset < 0 || t + offset >= long.durationMs) continue
        val x = short.frame(t) ?: continue
        val y = long.frame(t + offset) ?: continue
        mine += t to x
        theirs += y
    }
    val left = box(mine.map { it.second })
    val right = box(theirs)
    var matched = 0
    var zones = 0
    var scenes = 0
    var first: Look? = null
    for ((i, pair) in mine.withIndex()) {
        pause()
        val x = look(pair.second, left, zoomShort, mirrored)
        if (first == null) first = x else if (differing(first, x) > 10) scenes++
        var best = differing(x, look(theirs[i], right, zoomLong))
        // El corte puede no caer en el mismo cuadro: se prueba un poco antes y después.
        if (best > SPARE_ZONES && (i < 2 || matched * 3 >= i)) for (shift in longArrayOf(250, -250)) {
            val y = long.frame((pair.first + offset + shift).coerceIn(0, long.durationMs)) ?: continue
            best = min(best, differing(x, look(y, right, zoomLong)))
            if (best <= SPARE_ZONES) break
        }
        if (best <= SPARE_ZONES) { matched++; zones += best }
        if (i >= 3 && matched == 0) return Check(0, mine.size, 0f, scenes, name)
    }
    return Check(matched, mine.size, if (matched == 0) 0f else zones.toFloat() / matched, scenes, name)
}

fun judgeVideos(first: VideoSource, second: VideoSource, pause: () -> Unit = {}): Verdict {
    val swapped = first.durationMs > second.durationMs
    val a = if (swapped) second else first
    val b = if (swapped) first else second
    if (a.durationMs < 3000) return Verdict(Category.DISTINCT, listOf("Video demasiado breve"))
    val sa = a.audio?.takeUnless { it.isNotEmpty() && silent(it) }
    val sb = b.audio?.takeUnless { it.isNotEmpty() && silent(it) }
    val audible = sa != null && sb != null && sa.isNotEmpty() && sb.isNotEmpty()
    val found = if (audible) findSound(sa!!, sb!!) else null
    val soundOffset = found?.takeIf { it.second >= Limits.AUDIO }?.let { it.first * AUDIO_STEP_MS }

    // Dónde probar: donde dice el sonido, alineados al principio y alineados al final.
    val unrelatedSound = found != null && found.second < 0.5f && b.durationMs - a.durationMs > b.durationMs / 100
    val offsets = if (unrelatedSound) listOf(0L) else listOfNotNull(soundOffset, 0L, b.durationMs - a.durationMs).distinct()
    var offset = offsets.first()
    var best: Check? = null
    for (candidate in offsets) {
        val seen = check(a, b, candidate, 1f, 1f, false, "", pause)
        if (best == null || seen.ratio > best.ratio) { best = seen; offset = candidate }
        if (seen.ratio >= 0.85f) break
    }
    var seen = best!!
    if (seen.ratio < 0.85f && (seen.matched >= 2 || soundOffset != null)) {
        for ((zoom, mirrored, name) in listOf(
            Triple(0.9f to 1f, false, "con distinto encuadre"), Triple(1f to 0.9f, false, "con distinto encuadre"),
            Triple(1f to 1f, true, "volteado en espejo"),
        )) {
            val other = check(a, b, offset, zoom.first, zoom.second, mirrored, name, pause)
            if (other.ratio > seen.ratio + 0.15f) seen = other
            if (seen.ratio >= 0.85f) break
        }
    }

    val sound = when {
        !audible -> null
        soundOffset != null && abs(soundOffset - offset) <= 1000 -> found!!.second
        else -> {
            val lag = (offset / AUDIO_STEP_MS).toInt()
            (lag - 20..lag + 20).mapNotNull { correlation(sa!!, sb!!, it) }.maxOrNull()
        }
    }
    val signed = if (swapped) -offset else offset
    fun verdict(category: Category, title: String) = Verdict(
        category,
        listOfNotNull(
            title,
            "Coinciden ${seen.matched} de ${seen.total} cuadros; duran ${seconds(first.durationMs)} y ${seconds(second.durationMs)}; desfase ${seconds(signed)}",
            sound?.let { "Parecido del sonido ${(it * 100).roundToInt()} %" }
                ?: "Primero: ${heard(first.audio)}; segundo: ${heard(second.audio)}",
            seen.variant.takeIf { it.isNotEmpty() }?.let { "Coincide $it" },
            "Hay una zona distinta (parche, marca o texto): mira cuál conservar".takeIf { seen.zones >= 0.5f },
        ),
        signed,
        seen.ratio,
    )

    val whole = b.durationMs - a.durationMs <= max(1000L, b.durationMs / 100) && abs(offset) <= 1000
    val noSound = sa == null && sb == null
    val changes = seen.scenes >= 3
    val needed = if (sound != null && sound >= 0.95f) 0.75f else 0.85f
    if (seen.ratio >= needed && seen.total >= 6) {
        val confirmed = (sound != null && sound >= Limits.AUDIO) || (noSound && changes)
        return when {
            seen.variant == "volteado en espejo" -> verdict(Category.SIMILAR, "Es el mismo video volteado")
            confirmed && whole -> verdict(Category.SAME_CAPTURE, "El mismo video de principio a fin")
            confirmed -> verdict(Category.FRAGMENT, "Uno está dentro del otro")
            !whole && changes && seen.ratio >= 0.97f && a.durationMs >= 60_000 ->
                verdict(Category.FRAGMENT, "La misma imagen en un tramo largo, sin sonido que lo confirme")
            else -> verdict(Category.SIMILAR, "La imagen coincide, el sonido no lo confirma")
        }
    }
    // El sonido es una prueba aparte: avisa aunque la imagen no coincida. Nunca basta para borrar en bloque.
    if (sound != null && sound >= 0.95f) return verdict(Category.SIMILAR, "Suenan igual, pero la imagen no coincide: revísalos")
    return if (seen.ratio >= 0.4f) verdict(Category.SIMILAR, "Comparten parte de las escenas")
    else verdict(Category.DISTINCT, "No coinciden")
}
