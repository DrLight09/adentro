package io.github.drlight09.adentro.duplicates

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * ncc: parecido general (-1..1). local: la mayor diferencia en una zona pequeña, relativa a su contraste.
 * color: la mayor diferencia de color en una zona.
 */
data class Difference(val ncc: Float, val local: Float, val color: Float, val sameShape: Boolean)

private const val WINDOW = 8

fun compare(a: Picture, b: Picture, long: Int = 512): Difference {
    val sameShape = abs(ln((a.w.toFloat() / a.h) / (b.w.toFloat() / b.h))) < 0.03f
    // Se compara a la resolución del más pequeño: ampliar no añade detalle.
    val side = min(long, min(max(a.w, a.h), max(b.w, b.h)))
    val k = side.toFloat() / max(a.w, a.h)
    val w = max(WINDOW, (a.w * k).roundToInt())
    val h = max(WINDOW, (a.h * k).roundToInt())
    val pa = a.resize(w, h)
    val pb = b.resize(w, h)
    val ya = blur(pa.y, w, h)
    val yb = blur(pb.y, w, h)

    var ma = 0.0
    var mb = 0.0
    for (i in ya.indices) { ma += ya[i]; mb += yb[i] }
    ma /= ya.size
    mb /= yb.size
    var va = 0.0
    var vb = 0.0
    var cov = 0.0
    for (i in ya.indices) {
        val x = ya[i] - ma
        val z = yb[i] - mb
        va += x * x; vb += z * z; cov += x * z
    }
    val flat = va / ya.size < 4 || vb / yb.size < 4
    val ncc = if (flat) (if (abs(ma - mb) < 3 && va / ya.size < 4 && vb / yb.size < 4) 1f else 0f)
    else (cov / sqrt(va * vb)).toFloat()
    // Se corrige un cambio leve de brillo o contraste antes de buscar diferencias locales.
    val gain = if (flat) 1.0 else (cov / vb).coerceIn(0.85, 1.18)
    val offset = ma - gain * mb

    val local = ArrayList<Float>()
    val color = ArrayList<Float>()
    for (top in starts(h)) for (left in starts(w)) {
        var diff = 0f
        var du = 0f
        var dv = 0f
        var sum = 0f
        var square = 0f
        for (j in top until top + WINDOW) for (i in left until left + WINDOW) {
            val n = j * w + i
            diff += abs(ya[n] - (gain * yb[n] + offset).toFloat())
            du += pa.u[n] - pb.u[n]
            dv += pa.v[n] - pb.v[n]
            sum += ya[n]
            square += ya[n] * ya[n]
        }
        val count = (WINDOW * WINDOW).toFloat()
        val deviation = sqrt(max(0f, square / count - (sum / count) * (sum / count)))
        local += (diff / count) / (16f + 0.5f * deviation)
        color += (abs(du) + abs(dv)) / count
    }
    local.sortDescending()
    color.sortDescending()
    // La tercera peor zona: una sola ventana ruidosa no decide.
    return Difference(ncc, local[min(2, local.size - 1)], color[min(2, color.size - 1)], sameShape)
}

private fun starts(size: Int): List<Int> = ((0..size - WINDOW step WINDOW / 2).toList() + (size - WINDOW)).distinct()

private fun blur(src: FloatArray, w: Int, h: Int): FloatArray {
    val out = FloatArray(src.size)
    for (j in 0 until h) for (i in 0 until w) {
        var sum = 0f
        var n = 0
        for (y in max(0, j - 1)..min(h - 1, j + 1)) for (x in max(0, i - 1)..min(w - 1, i + 1)) {
            sum += src[y * w + x]
            n++
        }
        out[j * w + i] = sum / n
    }
    return out
}
