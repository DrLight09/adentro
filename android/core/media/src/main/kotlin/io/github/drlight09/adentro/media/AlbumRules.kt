package io.github.drlight09.adentro.media

/* Reglas de los álbumes ocultos, sin Android para poder probarlas. */

/**
 * Los álbumes que no se muestran: los elegidos y todo lo metido dentro de ellos.
 * [inside] dice en qué álbum está metido cada uno.
 */
fun concealedAlbums(chosen: Set<Long>, inside: Map<Long, Long>): Set<Long> =
    if (chosen.isEmpty()) chosen else chosen + inside.keys.filter { id ->
        // El límite corta un posible ciclo guardado por error.
        generateSequence(id) { inside[it] }.take(inside.size + 1).any { it in chosen }
    }

/**
 * Borrar un álbum propio no destapa lo que tenía dentro: sus álbumes pasan al de arriba
 * y, si el borrado estaba oculto, quedan ocultos ellos.
 */
fun removeAlbum(id: Long, chosen: Set<Long>, inside: Map<Long, Long>): Pair<Set<Long>, Map<Long, Long>> {
    val children = inside.filterValues { it == id }.keys
    val parent = inside[id]
    val moved = (inside - id - children) + (if (parent == null) emptyMap() else children.associateWith { parent })
    return (if (id in chosen) chosen - id + children else chosen) to moved
}

/** Número en el índice de Android de un archivo, o null si el enlace no es de ese índice. */
fun mediaId(authority: String?, lastSegment: String?): Long? = when (authority) {
    "media" -> lastSegment?.toLongOrNull()
    // El selector de archivos de Android lo escribe como «video:123».
    "com.android.providers.media.documents" -> lastSegment?.substringAfter(':')?.toLongOrNull()
    else -> null
}
