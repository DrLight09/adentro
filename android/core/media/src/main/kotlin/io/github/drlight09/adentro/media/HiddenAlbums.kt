package io.github.drlight09.adentro.media

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val HIDDEN = "ocultos"
private const val INSIDE = "dentro_"

private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("albumes", 0)

private fun SharedPreferences.chosen(): Set<Long> =
    getStringSet(HIDDEN, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

private fun SharedPreferences.inside(): Map<Long, Long> = all.entries.mapNotNull { (key, value) ->
    if (!key.startsWith(INSIDE)) return@mapNotNull null
    val child = key.removePrefix(INSIDE).toLongOrNull()
    val parent = value as? Long
    if (child == null || parent == null || parent == 0L) null else child to parent
}.toMap()

/** Los que el usuario marcó con «Ocultar álbum». Para saber qué no mostrar: [concealed]. */
fun hiddenAlbums(context: Context): Set<Long> = prefs(context).chosen()

fun setHiddenAlbums(context: Context, ids: Set<Long>) {
    prefs(context).edit().putStringSet(HIDDEN, ids.map { it.toString() }.toSet()).apply()
}

fun deleteOwnAlbum(context: Context, id: Long) {
    val store = prefs(context)
    val before = store.inside()
    val (chosen, inside) = removeAlbum(id, store.chosen(), before)
    val own = store.getStringSet("propios", emptySet()).orEmpty() - id.toString()
    store.edit().apply {
        putStringSet("propios", own)
        putStringSet(HIDDEN, chosen.map { it.toString() }.toSet())
        before.keys.forEach { remove("$INSIDE$it") }
        inside.forEach { (child, parent) -> putLong("$INSIDE$child", parent) }
    }.apply()
}

/** Qué álbumes no se muestran en ninguna parte de la app, y aviso cuando eso cambia. */
object AlbumPrivacy {
    private var flow: MutableStateFlow<Set<Long>>? = null
    // Android solo guarda una referencia débil al oyente: hay que conservarlo aquí.
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun concealed(context: Context): Set<Long> = prefs(context).let { concealedAlbums(it.chosen(), it.inside()) }

    @Synchronized
    fun changes(context: Context): StateFlow<Set<Long>> = flow ?: MutableStateFlow(concealed(context)).also { created ->
        val app = context.applicationContext
        val watch = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> created.value = concealed(app) }
        listener = watch
        prefs(app).registerOnSharedPreferenceChangeListener(watch)
        flow = created
    }
}

/** Para las claves de caché: una lista guardada antes de ocultar nunca se vuelve a usar. */
fun privacyKey(context: Context): String = AlbumPrivacy.concealed(context).sorted().joinToString(",")
