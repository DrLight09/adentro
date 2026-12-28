package io.github.drlight09.adentro.duplicates

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** Cambia cuando cambian las reglas: invalida los veredictos guardados. */
const val ENGINE_VERSION = 2

private const val THUMB = 32

/** Huella barata de una foto. Solo sirve para descartar; nunca para declarar duplicados. */
class Signature(val hash: Long, val gray: ByteArray, val aspect: Float) {
    companion object {
        fun of(picture: Picture): Signature {
            val small = picture.resize(9, 8)
            var hash = 0L
            for (j in 0 until 8) for (i in 0 until 8) {
                if (small.y[j * 9 + i] < small.y[j * 9 + i + 1]) hash = hash or (1L shl (j * 8 + i))
            }
            val thumb = picture.resize(THUMB, THUMB).y
            return Signature(hash, ByteArray(thumb.size) { thumb[it].toInt().coerceIn(0, 255).toByte() }, picture.w.toFloat() / picture.h)
        }
    }

    /** ¿Vale la pena compararlas a fondo? */
    fun near(other: Signature): Boolean {
        if (abs(ln(aspect / other.aspect)) > 0.1f) return false
        if (java.lang.Long.bitCount(hash xor other.hash) > 18) return false
        return ncc(gray, other.gray) >= Limits.SIMILAR_NCC
    }

    private fun ncc(a: ByteArray, b: ByteArray): Float {
        var ma = 0f
        var mb = 0f
        for (i in a.indices) { ma += a[i].toInt() and 255; mb += b[i].toInt() and 255 }
        ma /= a.size
        mb /= b.size
        var va = 0f
        var vb = 0f
        var cov = 0f
        for (i in a.indices) {
            val x = (a[i].toInt() and 255) - ma
            val y = (b[i].toInt() and 255) - mb
            va += x * x; vb += y * y; cov += x * y
        }
        if (va < 1f || vb < 1f) return if (abs(ma - mb) < 3f) 1f else 0f
        return cov / sqrt(va * vb)
    }
}

fun sameLength(a: Long, b: Long) = abs(a - b) <= max(400L, max(a, b) / 200)

/** Lo que hace falta saber de un archivo para ordenar y agrupar. */
class Rank(val pixels: Long, val size: Long, val date: Long)

/** El archivo que se conserva y los que coinciden directamente con él. */
data class Group(val keeper: Int, val members: List<Pair<Int, Category>>) {
    val all get() = members.map { it.first } + keeper
}

/**
 * Agrupa sin encadenar: cada miembro se comparó con el que se conserva. Que A se parezca a B y B a C
 * no convierte a C en duplicado de A.
 */
fun groups(items: List<Rank>, edge: (Int, Int) -> Category?): List<Group> {
    val order = items.indices.sortedWith(
        compareByDescending<Int> { items[it].pixels }.thenByDescending { items[it].size }.thenBy { items[it].date },
    )
    val taken = BooleanArray(items.size)
    val result = ArrayList<Group>()
    for (keeper in order) {
        if (taken[keeper]) continue
        val members = order.filter { it != keeper && !taken[it] }.mapNotNull { other ->
            edge(keeper, other)?.takeIf { it == Category.IDENTICAL || it == Category.SAME_CAPTURE }?.let { other to it }
        }
        if (members.isEmpty()) continue
        taken[keeper] = true
        members.forEach { taken[it.first] = true }
        result += Group(keeper, members)
    }
    return result
}

/** Grupos en los que se marcó todo y no quedaría ninguna copia. */
fun emptied(groups: List<Group>, marked: Set<Int>): List<Group> = groups.filter { marked.containsAll(it.all) }
