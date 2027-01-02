package io.github.drlight09.adentro.edit

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import io.github.drlight09.adentro.editor.Area
import io.github.drlight09.adentro.editor.Clip
import io.github.drlight09.adentro.editor.Format
import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.media.concealment
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal data class Draft(val uris: List<Uri>, val durations: List<Long>, val state: ProjectState)

/** Lo que Proyectos muestra de cada borrador. [uri] es el video de partida. */
internal data class DraftEntry(val file: File, val uri: Uri, val name: String?, val modified: Long, val uris: List<Uri> = listOf(uri))

private fun folder(context: Context) = File(context.filesDir, "borradores").apply { mkdirs() }

/** El nombre va aparte: así el autoguardado no lo pisa. */
private fun nameFile(draft: File) = File(draft.parentFile, draft.nameWithoutExtension + ".nombre")

/** La miniatura de Android y, si el origen no la ofrece, un cuadro sacado del propio video. */
internal fun videoThumbnail(context: Context, uri: Uri): android.graphics.Bitmap? =
    runCatching { context.contentResolver.loadThumbnail(uri, android.util.Size(192, 192), null) }.getOrNull()
        ?: runCatching {
            val reader = android.media.MediaMetadataRetriever()
            try {
                reader.setDataSource(context, uri)
                reader.getScaledFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320)
            } finally {
                reader.release()
            }
        }.getOrNull()

/** Falso si el video ya no está o se perdió el permiso para leerlo. */
internal fun canRead(context: Context, uri: Uri): Boolean =
    runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { true } == true }.getOrDefault(false)

internal fun coverFile(draft: File) = File(draft.parentFile, draft.nameWithoutExtension + ".jpg")

/** Un archivo por proyecto: el mismo video puede tener varios. No copia los videos. */
internal class Drafts(context: Context, private val key: String) {
    private val app = context.applicationContext
    private val file = AtomicFile(File(folder(context), "$key.json"))

    companion object {
        /** Borrados en esta sesión: el editor no debe reutilizar lo que tenía en memoria. */
        val removed = mutableSetOf<String>()

        /**
         * Los más recientes primero. Un archivo dañado no oculta los demás.
         * Un proyecto que usa algo de un álbum oculto no sale (ni se borra) hasta que se muestre.
         */
        fun list(context: Context): List<DraftEntry> = folder(context).listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { file ->
                runCatching {
                    val sources = JSONObject(AtomicFile(file).readFully().decodeToString()).getJSONArray("sources")
                    val uris = List(sources.length()) { Uri.parse(sources.getJSONObject(it).getString("uri")) }
                    val name = nameFile(file).takeIf { it.exists() }?.readText()
                    DraftEntry(file, uris.first(), name, file.lastModified(), uris)
                }.getOrNull()
            }.sortedByDescending { it.modified }
            .let { entries ->
                val concealed = concealment(context)
                entries.filterNot { entry -> entry.uris.any(concealed) }
            }

        fun rename(entry: DraftEntry, name: String) = nameFile(entry.file).writeText(name)

        fun delete(entry: DraftEntry) {
            AtomicFile(entry.file).delete()
            nameFile(entry.file).delete()
            coverFile(entry.file).delete()
            // Sus imágenes congeladas, salvo que se estén exportando.
            if (!Exporter.state.value.running) entry.uris.filter { it.scheme == "file" && it.path.orEmpty().endsWith(".png") }
                .forEach { File(it.path!!).delete() }
            removed += entry.file.nameWithoutExtension
        }
    }

    fun discard() {
        file.delete()
        nameFile(file.baseFile).delete()
        coverFile(file.baseFile).delete()
        removed += key
    }

    fun read(): Draft? {
        if (!file.baseFile.exists()) return null
        val json = JSONObject(file.readFully().decodeToString())
        val sources = json.getJSONArray("sources").objects()
        return Draft(
            sources.map { Uri.parse(it.getString("uri")) },
            sources.map { it.getLong("duration") },
            ProjectState(
                timeline = timeline(json.getJSONObject("timeline")),
                undo = json.getJSONArray("undo").objects().map(::timeline),
                redo = json.getJSONArray("redo").objects().map(::timeline),
                selected = json.getInt("selected"),
            ),
        )
    }

    /** La portada se guarda mientras hay acceso al video; después puede perderse. */
    private fun cover(state: ProjectState) {
        val image = coverFile(file.baseFile)
        val uri = state.sources.firstOrNull()?.uri ?: return
        if (image.exists()) return
        runCatching {
            val shot = videoThumbnail(app, uri) ?: return
            image.outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        }
    }

    fun backup() {
        runCatching { file.baseFile.copyTo(File(file.baseFile.path + ".roto"), overwrite = true) }
    }

    @Synchronized
    fun write(state: ProjectState) {
        val json = JSONObject()
            .put("sources", JSONArray(state.sources.map { JSONObject().put("uri", it.uri.toString()).put("duration", it.durationMs) }))
            .put("timeline", json(state.timeline))
            .put("undo", JSONArray(state.undo.takeLast(50).map(::json)))
            .put("redo", JSONArray(state.redo.takeLast(50).map(::json)))
            .put("selected", state.selected)
        cover(state)
        // Sin cambios en el montaje no se reescribe: abrirlo no le cambia la fecha.
        val same = runCatching {
            val old = JSONObject(file.readFully().decodeToString()).apply { remove("selected") }.toString()
            old == JSONObject(json.toString()).apply { remove("selected") }.toString()
        }.getOrDefault(false)
        if (same) return
        val out = file.startWrite()
        try {
            out.write(json.toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    private fun json(timeline: Timeline) = JSONObject()
        .put("nextId", timeline.nextId)
        .put("ratio", timeline.format.ratio.toDouble())
        .put("fill", timeline.format.fill)
        .put("clips", JSONArray(timeline.clips.map { clip ->
            JSONObject()
                .put("id", clip.id).put("source", clip.source)
                .put("start", clip.startMs).put("end", clip.endMs)
                .put("hold", clip.holdMs).put("origin", clip.originMs).put("originEnd", clip.originEndMs).put("volume", clip.volume).put("speed", clip.speed.toDouble()).put("muted", clip.muted)
                .put("rotation", clip.rotation).put("mirror", clip.mirror)
                .apply { clip.crop?.let { put("crop", JSONArray(listOf(it.x, it.y, it.w, it.h).map(Float::toDouble))) } }
        }))

    private fun timeline(json: JSONObject) = Timeline(
        json.getJSONArray("clips").objects().map { c ->
            Clip(
                c.getInt("id"), c.getInt("source"), c.getLong("start"), c.getLong("end"),
                c.getDouble("speed").toFloat(), c.getBoolean("muted"), c.getInt("rotation"), c.getBoolean("mirror"),
                c.optJSONArray("crop")?.let { a ->
                    Area(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())
                },
                c.optInt("volume", 100),
                c.optLong("hold", 0),
                c.optLong("origin", -1),
                c.optLong("originEnd", -1),
            )
        },
        json.getInt("nextId"),
        Format(json.getDouble("ratio").toFloat(), json.getBoolean("fill")),
    )
}
