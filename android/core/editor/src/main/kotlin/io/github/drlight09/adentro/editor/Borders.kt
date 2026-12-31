package io.github.drlight09.adentro.editor

import kotlin.math.abs

/** Lo que queda al quitar las franjas: [plain] solo las lisas, [withText] también las que llevan texto quieto. */
data class Borders(val plain: Area?, val withText: Area?)

private const val TOL = 28

private fun differs(a: Int, b: Int) =
    abs((a shr 16 and 255) - (b shr 16 and 255)) > TOL ||
        abs((a shr 8 and 255) - (b shr 8 and 255)) > TOL ||
        abs((a and 255) - (b and 255)) > TOL

/**
 * Franjas de los cuatro bordes a partir de varios cuadros ARGB de [width] × [height]. Una fila o columna es
 * franja si en todos los cuadros es del mismo color que su orilla. [text] admite además las que llevan letras
 * o iconos quietos, siempre que dentro haya imagen en movimiento. Devuelve null si no queda imagen.
 */
fun contentBox(frames: List<IntArray>, width: Int, height: Int, text: Boolean = false): Area? {
    val first = frames.first()
    val moves = BooleanArray(width * height)
    for (f in frames) for (p in moves.indices) if (differs(f[p], first[p])) moves[p] = true
    val words = text && moves.any { it }
    val checked = if (words) listOf(first) else frames

    /* at(k) = píxel k de la línea; dice si esa línea es franja del color ref. */
    fun bar(at: (Int) -> Int, size: Int, ref: Int): Boolean {
        var other = 0
        var moving = 0
        for (k in 0 until size) {
            val p = at(k)
            if (moves[p]) moving++
            if (checked.any { differs(it[p], ref) }) other++
        }
        return other <= size * (if (words) 0.45 else 0.02) && (!words || moving <= size * 0.01)
    }

    /*
     * Letras sobre una franja negra o blanca, aunque solo salgan en algunos momentos: la imagen empieza donde
     * casi toda la línea es distinta de la franja varias líneas seguidas. Las letras nunca llenan tanto.
     */
    fun underText(line: (Int) -> (Int) -> Int, from: Int, count: Int, size: Int, ref: Int): Int {
        val channels = listOf(ref shr 16 and 255, ref shr 8 and 255, ref and 255)
        if (channels.max() >= 40 && channels.min() <= 215) return from
        val run = maxOf(3, count / 40)
        var streak = 0
        var filled = 0
        for (i in from until minOf(count, count * 2 / 5 + run)) {
            val at = line(i)
            // La mediana entre cuadros ignora lo que solo aparece un rato.
            val shares = frames.map { f -> (0 until size).count { differs(f[at(it)], ref) }.toFloat() / size }.sorted()
            val share = shares[shares.size / 2]
            if (share > 0.6f) filled++
            streak = if (share >= 0.85f) streak + 1 else 0
            if (streak == run) {
                val edge = i - run + 1
                return if (filled - run <= (edge - from) * 0.2f) edge else from
            }
        }
        return from
    }

    /* Líneas que sobran desde una orilla; las 3 primeras pueden traer una raya suelta de la compresión. */
    fun trim(line: (Int) -> (Int) -> Int, count: Int, size: Int): Int {
        for (start in 0 until minOf(3, count)) {
            val edge = line(start)
            fun median(shift: Int) = IntArray(size) { first[edge(it)] shr shift and 255 }.apply { sort() }[size / 2]
            val red = median(16)
            val green = median(8)
            val blue = median(0)
            val ref = (red shl 16) or (green shl 8) or blue
            var n = start
            while (n < count && bar(line(n), size, ref)) n++
            if (n == start) continue
            /* Orla: líneas pegadas a la franja que aún son mezcla de ella con la imagen (máximo 4). */
            fun far(i: Int): Double {
                val at = line(i)
                var sum = 0L
                for (f in frames) for (k in 0 until size) {
                    val c = f[at(k)]
                    sum += abs((c shr 16 and 255) - red) + abs((c shr 8 and 255) - green) + abs((c and 255) - blue)
                }
                return sum.toDouble() / (size.toLong() * frames.size * 3)
            }
            var extra = 0
            while (extra < 4 && n + 6 < count) {
                val inside = far(n + 5)
                if (inside < 12 || far(n) > inside * 0.6) break
                n++
                extra++
            }
            return maxOf(n, underText(line, n, count, size, ref))
        }
        return 0
    }

    val top = trim({ y -> { x -> y * width + x } }, height, width)
    if (top == height) return null
    val bottom = trim({ y -> { x -> (height - 1 - y) * width + x } }, height - top, width)
    val h = height - top - bottom
    val left = trim({ x -> { y -> (top + y) * width + x } }, width, h)
    val right = trim({ x -> { y -> (top + y) * width + width - 1 - x } }, width - left, h)
    val w = width - left - right
    return if (w > 0 && h > 0) {
        Area(left.toFloat() / width, top.toFloat() / height, w.toFloat() / width, h.toFloat() / height)
    } else null
}
