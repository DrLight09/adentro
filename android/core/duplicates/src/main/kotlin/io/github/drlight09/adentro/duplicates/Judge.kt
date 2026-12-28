package io.github.drlight09.adentro.duplicates

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class Category { IDENTICAL, SAME_CAPTURE, FRAGMENT, SIMILAR, DISTINCT }

/** [offsetMs]: en un fragmento, dónde empieza el video corto dentro del largo. */
data class Verdict(val category: Category, val reasons: List<String>, val offsetMs: Long? = null)

/** Umbrales. Provisionales hasta medirlos con casos reales. */
object Limits {
    const val LOCAL = 0.55f
    /** Con la misma resolución la recompresión apenas cambia zonas: se exige más (textos, cifras). */
    const val LOCAL_SAME_SIZE = 0.25f
    const val COLOR = 20f
    const val NCC = 0.97f
    const val SIMILAR_NCC = 0.85f
    const val AUDIO = 0.90f
}

private fun n(x: Float) = String.format(Locale.ROOT, "%.3f", x)

private fun Difference.matches(limit: Float = Limits.LOCAL) =
    sameShape && ncc >= Limits.NCC && local <= limit && color <= Limits.COLOR

/** [pixels]: resolución del archivo original, antes de reducirlo para analizarlo. */
class Still(val picture: Picture, val takenAt: String?, val pixels: Long = picture.w.toLong() * picture.h)

fun judgeImages(a: Still, b: Still): Verdict {
    val d = compare(a.picture, b.picture)
    val data = "parecido general ${n(d.ncc)}, peor zona ${n(d.local)}, color ${n(d.color)}"
    val otherShot = a.takenAt != null && b.takenAt != null && a.takenAt != b.takenAt
    return when {
        otherShot && d.ncc >= Limits.SIMILAR_NCC -> Verdict(Category.SIMILAR, listOf("La cámara registró momentos distintos", data))
        otherShot -> Verdict(Category.DISTINCT, listOf(data))
        d.matches(if (a.pixels == b.pixels) Limits.LOCAL_SAME_SIZE else Limits.LOCAL) -> Verdict(Category.SAME_CAPTURE, listOf("Ninguna zona cambia de forma apreciable", data))
        d.ncc >= Limits.SIMILAR_NCC -> Verdict(
            Category.SIMILAR,
            listOf(if (!d.sameShape) "Proporciones distintas" else "Hay zonas que no coinciden", data),
        )
        else -> Verdict(Category.DISTINCT, listOf(data))
    }
}

/** Un video visto por el motor. Los cuadros se piden solo cuando hacen falta. */
interface Clip {
    val durationMs: Long
    /** Volumen cada [AUDIO_STEP_MS]; null si no hay audio legible. */
    val audio: FloatArray?
    fun frame(ms: Long): Picture?
}

const val AUDIO_STEP_MS = 50L

/** Correlación del volumen de [short] colocado en la posición [lag] de [long]; null si es silencio. */
private fun correlation(short: FloatArray, long: FloatArray, lag: Int): Float? {
    val from = max(0, -lag)
    val to = min(short.size, long.size - lag)
    val count = to - from
    if (count < 40 || count < short.size * 0.9f) return null
    var ma = 0f
    var mb = 0f
    for (i in from until to) { ma += short[i]; mb += long[i + lag] }
    ma /= count
    mb /= count
    var va = 0f
    var vb = 0f
    var cov = 0f
    for (i in from until to) {
        val x = short[i] - ma
        val z = long[i + lag] - mb
        va += x * x; vb += z * z; cov += x * z
    }
    if (va / count < 0.01f || vb / count < 0.01f) return null
    return cov / sqrt(va * vb)
}

private fun bestLag(short: FloatArray, long: FloatArray, lags: IntRange): Pair<Int, Float>? {
    var best: Pair<Int, Float>? = null
    for (lag in lags) {
        val c = correlation(short, long, lag) ?: continue
        if (best == null || c > best.second) best = lag to c
    }
    return best
}

/** Instantes repartidos por todo el video, sin los extremos. */
private fun instants(durationMs: Long): List<Long> {
    val count = (durationMs / 1000).toInt().coerceIn(8, 32)
    return (0 until count).map { (durationMs * (it + 0.5) / count).toLong() }
}

private class Coverage(val matched: Int, val total: Int, val varied: Boolean) {
    val complete get() = total >= 6 && matched == total
}

/** Comprueba cada instante de [a] contra [b] desplazado [offset] ms. */
private fun coverage(a: Clip, b: Clip, times: List<Long>, offset: Long, pause: () -> Unit): Coverage {
    var matched = 0
    var total = 0
    var first: Picture? = null
    var varied = false
    for ((index, t) in times.withIndex()) {
        pause()
        val x = a.frame(t) ?: continue
        total++
        if (first == null) first = x else if (!varied) varied = !compare(first, x, 320).matches()
        // La recompresión puede mover un cuadro: se prueba también justo antes y después.
        val ok = longArrayOf(0, -40, 40).any { shift ->
            b.frame((t + offset + shift).coerceIn(0, b.durationMs))?.let { compare(x, it, 320).matches() } == true
        }
        if (ok) matched++
        // Con varios fallos ya no puede ser completo ni interesa seguir decodificando.
        if (total - matched >= 6 && index >= 8) break
    }
    return Coverage(matched, total, varied)
}

fun judgeClips(first: Clip, second: Clip, pause: () -> Unit = {}): Verdict {
    val (a, b) = if (first.durationMs <= second.durationMs) first to second else second to first
    val gap = b.durationMs - a.durationMs
    val sameLength = gap <= max(400L, b.durationMs / 200)
    val sa = a.audio
    val sb = b.audio

    if (sameLength) {
        val seen = coverage(a, b, instants(a.durationMs), 0, pause)
        val frames = "${seen.matched} de ${seen.total} cuadros coinciden, duraciones ${a.durationMs} y ${b.durationMs} ms"
        if (!seen.complete) return partial(seen, frames)
        if (sa == null && sb == null) {
            return if (seen.varied) Verdict(Category.SAME_CAPTURE, listOf("Misma duración e imagen de principio a fin; ninguno tiene audio", frames))
            else Verdict(Category.SIMILAR, listOf("Imagen casi fija y sin audio: no hay prueba suficiente", frames))
        }
        if (sa == null || sb == null) return Verdict(Category.SIMILAR, listOf("Misma imagen, pero solo uno tiene audio", frames))
        val c = bestLag(sa, sb, -8..8)?.second
            ?: return Verdict(Category.SIMILAR, listOf("Misma imagen; el audio no permite confirmarlo", frames))
        return if (c >= Limits.AUDIO) Verdict(Category.SAME_CAPTURE, listOf("Misma duración, imagen y audio", frames, "audio ${n(c)}"))
        else Verdict(Category.SIMILAR, listOf("Misma imagen con audio distinto", frames, "audio ${n(c)}"))
    }

    if (a.durationMs < 3000) return Verdict(Category.DISTINCT, listOf("Duraciones distintas y el corto es demasiado breve para buscarlo"))
    val times = instants(a.durationMs)
    val heard = if (sa != null && sb != null) bestLag(sa, sb, 0..max(0, sb.size - sa.size + 4)) else null
    // Con audio en los dos, un fragmento exige que el sonido aparezca; así no se recorre el video en vano.
    val offsets = when {
        sa == null || sb == null -> visualOffsets(a, b, times[times.size / 2], pause)
        heard != null && heard.second >= Limits.AUDIO -> listOf(heard.first * AUDIO_STEP_MS)
        else -> return Verdict(Category.DISTINCT, listOf("El sonido del video corto no aparece en el largo"))
    }

    var best: Pair<Long, Coverage>? = null
    for (offset in offsets) {
        val seen = coverage(a, b, times, offset, pause)
        if (best == null || seen.matched > best.second.matched) best = offset to seen
        if (seen.complete) break
    }
    val (offset, seen) = best ?: return Verdict(Category.DISTINCT, listOf("No encontré el video corto dentro del largo"))
    val frames = "${seen.matched} de ${seen.total} cuadros del corto coinciden desde ${offset} ms del largo"
    if (!seen.complete) return partial(seen, frames)
    if ((sa == null || sb == null) && !seen.varied) {
        return Verdict(Category.SIMILAR, listOf("Imagen casi fija sin audio en ambos: no hay prueba suficiente", frames))
    }
    return Verdict(Category.FRAGMENT, listOf("El video corto entero está dentro del largo", frames), offset)
}

private fun partial(seen: Coverage, detail: String) =
    if (seen.matched >= 3) Verdict(Category.SIMILAR, listOf("Comparten algunas escenas, no todo", detail))
    else Verdict(Category.DISTINCT, listOf(detail))

/** Sin audio útil: busca en el largo los mejores sitios para un cuadro central del corto. */
private fun visualOffsets(a: Clip, b: Clip, anchor: Long, pause: () -> Unit): List<Long> {
    val x = a.frame(anchor)?.fit(64) ?: return emptyList()
    fun score(offset: Long): Float {
        pause()
        val y = b.frame(anchor + offset) ?: return -1f
        return compare(x, y.fit(64), 64).ncc
    }
    val last = b.durationMs - a.durationMs
    val step = max(500L, last / 240)
    return (0..last step step).map { it to score(it) }
        .sortedByDescending { it.second }.take(3)
        .filter { it.second >= Limits.SIMILAR_NCC }
        .map { (coarse, _) ->
            (-step / 2..step / 2 step 100).map { coarse + it }.filter { it in 0..last }.maxByOrNull(::score) ?: coarse
        }
}
