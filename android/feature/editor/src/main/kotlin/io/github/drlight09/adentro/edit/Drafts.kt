package io.github.drlight09.adentro.edit

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import io.github.drlight09.adentro.editor.Area
import io.github.drlight09.adentro.editor.Clip
import io.github.drlight09.adentro.editor.Format
import io.github.drlight09.adentro.editor.Timeline
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

internal data class Draft(val uris: List<Uri>, val durations: List<Long>, val state: ProjectState)

/** Un borrador por video de partida, en el almacenamiento privado de la app. No copia los videos. */
internal class Drafts(context: Context, uri: Uri) {
    private val file: AtomicFile

    init {
        val name = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        file = AtomicFile(File(File(context.filesDir, "borradores").apply { mkdirs() }, "$name.json"))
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

    fun write(state: ProjectState) {
        val json = JSONObject()
            .put("sources", JSONArray(state.sources.map { JSONObject().put("uri", it.uri.toString()).put("duration", it.durationMs) }))
            .put("timeline", json(state.timeline))
            .put("undo", JSONArray(state.undo.takeLast(50).map(::json)))
            .put("redo", JSONArray(state.redo.takeLast(50).map(::json)))
            .put("selected", state.selected)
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
                .put("speed", clip.speed.toDouble()).put("muted", clip.muted)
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
            )
        },
        json.getInt("nextId"),
        Format(json.getDouble("ratio").toFloat(), json.getBoolean("fill")),
    )
}
