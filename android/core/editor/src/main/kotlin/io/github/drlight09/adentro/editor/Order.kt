package io.github.drlight09.adentro.editor

/** Deja los bloques en el orden de [ids]; los que no estén se quitan. Nunca deja el montaje vacío. */
fun Timeline.arrange(ids: List<Int>): Timeline {
    val byId = clips.associateBy { it.id }
    val next = ids.distinct().mapNotNull(byId::get)
    return if (next.isEmpty() || next == clips) this else copy(clips = next)
}
