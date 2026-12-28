package io.github.drlight09.adentro.duplicates

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Imagen en luminancia (y) y color (u, v). */
class Picture(val w: Int, val h: Int, val y: FloatArray, val u: FloatArray, val v: FloatArray) {

    /** Reduce o amplía promediando áreas, igual en el teléfono y en las pruebas. */
    fun resize(nw: Int, nh: Int): Picture {
        if (nw == w && nh == h) return this
        return Picture(nw, nh, scale(y, nw, nh), scale(u, nw, nh), scale(v, nw, nh))
    }

    private fun scale(src: FloatArray, nw: Int, nh: Int): FloatArray {
        val out = FloatArray(nw * nh)
        val sx = w.toFloat() / nw
        val sy = h.toFloat() / nh
        for (j in 0 until nh) {
            val y0 = j * sy
            val y1 = min(h.toFloat(), (j + 1) * sy)
            for (i in 0 until nw) {
                val x0 = i * sx
                val x1 = min(w.toFloat(), (i + 1) * sx)
                var sum = 0f
                var area = 0f
                var yy = y0.toInt()
                while (yy < y1) {
                    val wy = min(y1, yy + 1f) - max(y0, yy.toFloat())
                    var xx = x0.toInt()
                    while (xx < x1) {
                        val a = wy * (min(x1, xx + 1f) - max(x0, xx.toFloat()))
                        sum += src[yy * w + xx] * a
                        area += a
                        xx++
                    }
                    yy++
                }
                out[j * nw + i] = if (area > 0f) sum / area else 0f
            }
        }
        return out
    }

    /** Mismo tamaño con el lado mayor en [long] como máximo. */
    fun fit(long: Int): Picture {
        val big = max(w, h)
        if (big <= long) return this
        val k = long.toFloat() / big
        return resize(max(1, (w * k).roundToInt()), max(1, (h * k).roundToInt()))
    }

    companion object {
        fun fromArgb(pixels: IntArray, w: Int, h: Int): Picture {
            val y = FloatArray(w * h)
            val u = FloatArray(w * h)
            val v = FloatArray(w * h)
            for (i in 0 until w * h) {
                val p = pixels[i]
                val r = (p shr 16 and 255).toFloat()
                val g = (p shr 8 and 255).toFloat()
                val b = (p and 255).toFloat()
                y[i] = 0.299f * r + 0.587f * g + 0.114f * b
                u[i] = b - y[i]
                v[i] = r - y[i]
            }
            return Picture(w, h, y, u, v)
        }
    }
}
