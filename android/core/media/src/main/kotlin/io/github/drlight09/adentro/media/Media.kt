package io.github.drlight09.adentro.media

import android.Manifest.permission
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns

data class Media(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val dateMillis: Long,
    val modifiedSeconds: Long,
    val durationMs: Long,
    val albumId: Long,
    val albumName: String,
    val mimeType: String,
    val name: String,
    val size: Long,
    val pixels: Long,
)

enum class MediaAccess { FULL, PARTIAL, NONE }

fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(permission.READ_MEDIA_IMAGES, permission.READ_MEDIA_VIDEO, permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(permission.READ_MEDIA_IMAGES, permission.READ_MEDIA_VIDEO)
    else -> arrayOf(permission.READ_EXTERNAL_STORAGE)
}

fun mediaAccess(context: Context): MediaAccess {
    fun has(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
    if (Build.VERSION.SDK_INT < 33) return if (has(permission.READ_EXTERNAL_STORAGE)) MediaAccess.FULL else MediaAccess.NONE
    val images = has(permission.READ_MEDIA_IMAGES)
    val video = has(permission.READ_MEDIA_VIDEO)
    return when {
        images && video -> MediaAccess.FULL
        images || video -> MediaAccess.PARTIAL
        Build.VERSION.SDK_INT >= 34 && has(permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.PARTIAL
        else -> MediaAccess.NONE
    }
}

/** Fotos y videos del teléfono, leídos del índice de Android: no se copia ningún archivo. */
fun queryMedia(resolver: ContentResolver): List<Media> {
    val columns = arrayOf(
        FileColumns._ID, FileColumns.MEDIA_TYPE, FileColumns.DATE_TAKEN, FileColumns.DATE_ADDED,
        FileColumns.DATE_MODIFIED, FileColumns.DURATION, FileColumns.BUCKET_ID,
        FileColumns.BUCKET_DISPLAY_NAME, FileColumns.MIME_TYPE, FileColumns.DISPLAY_NAME,
        FileColumns.SIZE, FileColumns.WIDTH, FileColumns.HEIGHT,
    )
    val selection = "${FileColumns.MEDIA_TYPE} IN (${FileColumns.MEDIA_TYPE_IMAGE}, ${FileColumns.MEDIA_TYPE_VIDEO})"
    val result = ArrayList<Media>()
    resolver.query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), columns, selection, null, null)?.use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0)
            val video = c.getInt(1) == FileColumns.MEDIA_TYPE_VIDEO
            val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            result += Media(
                id = id,
                uri = ContentUris.withAppendedId(base, id),
                isVideo = video,
                dateMillis = c.getLong(2).takeIf { it > 0 } ?: (c.getLong(3) * 1000),
                modifiedSeconds = c.getLong(4),
                durationMs = c.getLong(5),
                albumId = c.getLong(6),
                albumName = c.getString(7) ?: "Sin álbum",
                mimeType = c.getString(8) ?: if (video) "video/*" else "image/*",
                name = c.getString(9).orEmpty(),
                size = c.getLong(10),
                pixels = c.getLong(11) * c.getLong(12),
            )
        }
    } ?: error("Android no devolvió la lista de archivos")
    result.sortByDescending { it.dateMillis }
    return result
}

/** Mueve a la papelera de Android (o recupera). Android siempre pide confirmación. */
fun trashRequest(resolver: ContentResolver, uris: List<Uri>, trashed: Boolean): IntentSender =
    MediaStore.createTrashRequest(resolver, uris, trashed).intentSender
