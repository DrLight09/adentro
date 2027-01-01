package io.github.drlight09.adentro.media

import android.content.Context

private fun prefs(context: Context) = context.getSharedPreferences("albumes", 0)

/** Álbumes que Adentro no muestra. No toca los archivos. Es el único sitio que los lee y guarda. */
fun hiddenAlbums(context: Context): Set<Long> =
    prefs(context).getStringSet("ocultos", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

fun setHiddenAlbums(context: Context, ids: Set<Long>) {
    prefs(context).edit().putStringSet("ocultos", ids.map { it.toString() }.toSet()).apply()
}
