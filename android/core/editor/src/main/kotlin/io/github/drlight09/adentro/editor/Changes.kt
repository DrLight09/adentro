package io.github.drlight09.adentro.editor

/** Nombre de la operación que lleva de [a] a [b], para avisar al deshacer o rehacer. */
fun describe(a: Timeline, b: Timeline): String {
    val old = a.clips.associateBy { it.id }
    val new = b.clips.filter { it.id !in old }
    if (b.clips.size < a.clips.size) return "eliminar bloque"
    if (b.clips.size > a.clips.size) return when {
        new.any { it.holdMs > 0 } -> "congelar fotograma"
        new.any { n -> a.clips.none { it.source == n.source } } -> "agregar videos"
        b.durationMs < a.durationMs - 50 -> "cortar fragmento"
        else -> "dividir bloque"
    }
    if (a.clips.map { it.id } != b.clips.map { it.id }) return "mover bloque"
    val pairs = b.clips.map { old.getValue(it.id) to it }
    fun differs(field: (Clip) -> Any?) = pairs.any { (x, y) -> field(x) != field(y) }
    return when {
        differs { it.muted } && !differs { it.volume } -> "cambiar sonido"
        differs { it.volume } -> "cambiar volumen"
        differs { it.speed } -> "cambiar velocidad"
        differs { it.holdMs } -> "cambiar duración"
        differs { it.startMs } || differs { it.endMs } -> "recortar bloque"
        differs { it.rotation } -> "girar"
        differs { it.mirror } -> "voltear"
        differs { it.crop } -> "encuadrar"
        else -> "cambiar lona"
    }
}
