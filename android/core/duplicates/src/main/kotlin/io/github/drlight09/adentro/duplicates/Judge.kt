package io.github.drlight09.adentro.duplicates

import java.util.Locale

enum class Category { IDENTICAL, SAME_CAPTURE, FRAGMENT, SIMILAR, DISTINCT }

/** [offsetMs]: en videos, instante del segundo menos el instante del primero para la misma imagen. */
data class Verdict(
    val category: Category,
    val reasons: List<String>,
    val offsetMs: Long? = null,
    /** En videos, fracción de cuadros que coincide; sirve para explicar lo que no se relacionó. */
    val score: Float = 0f,
)

/** Umbrales. Provisionales hasta medirlos con casos reales. */
object Limits {
    const val LOCAL = 0.55f
    /** Con la misma resolución la recompresión apenas cambia zonas: se exige más (textos, cifras). */
    const val LOCAL_SAME_SIZE = 0.25f
    const val COLOR = 20f
    const val NCC = 0.97f
    const val SIMILAR_NCC = 0.85f
    /** Volumen: por debajo, el sonido no es el mismo. */
    const val AUDIO = 0.80f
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
