package com.godeck.launcher.data.community

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Downloads community artwork into the gallery (Pictures/GoDeck or Movies/GoDeck). */
object MediaSaver {
    suspend fun save(ctx: Context, item: ArtItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(item.url).header("User-Agent", Net.BROWSER_UA).build()
            Net.http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw HttpError(r.code)
                val body = r.body ?: error("empty download")
                val type = body.contentType()?.let { "${it.type}/${it.subtype}" }
                val path = item.url.substringBefore('?').lowercase()
                val mime = when {
                    type != null && (type.startsWith("image/") || type.startsWith("video/")) -> type
                    path.endsWith(".gif") -> "image/gif"
                    path.endsWith(".png") -> "image/png"
                    path.endsWith(".webp") -> "image/webp"
                    path.endsWith(".mp4") || item.kind == ArtKind.Video -> "video/mp4"
                    else -> "image/jpeg"
                }
                val video = mime.startsWith("video/")
                val ext = when (mime) {
                    "image/gif" -> "gif"; "image/png" -> "png"; "image/webp" -> "webp"; "video/mp4" -> "mp4"; else -> "jpg"
                }
                val name = "GoDeck_${System.currentTimeMillis()}.$ext"
                val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                val folder = (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/GoDeck"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = ctx.contentResolver.insert(collection, values) ?: error("couldn't create the file")
                try {
                    ctx.contentResolver.openOutputStream(uri)!!.use { out -> body.byteStream().copyTo(out) }
                    ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                } catch (e: Exception) {
                    ctx.contentResolver.delete(uri, null, null)
                    throw e
                }
                "$folder/$name"
            }
        }
    }
}
