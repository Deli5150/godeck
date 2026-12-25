package com.godeck.launcher.data.community

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Saves community artwork into the gallery: DCIM/GoDeck, the camera-roll folder gallery apps
 * (Google Photos, the stock Gallery) show alongside camera photos. Never Downloads.
 */
object MediaSaver {
    /** Reddit videos read from its website stream as HLS; save Reddit's plain MP4 of them instead. */
    private fun downloadUrl(item: ArtItem): String {
        if (".m3u8" !in item.url || "v.redd.it/" !in item.url) return item.url
        val base = item.url.substringBefore("/HLSPlaylist").substringBefore("/HLS")
        for (name in listOf("CMAF_1080", "DASH_1080", "CMAF_720", "DASH_720", "CMAF_480", "DASH_480", "CMAF_360", "DASH_360")) {
            val u = "$base/$name.mp4"
            val ok = runCatching {
                Net.http.newCall(Request.Builder().url(u).head().header("User-Agent", Net.BROWSER_UA).build()).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return u
        }
        error("Reddit didn't offer a download of this video")
    }

    suspend fun save(ctx: Context, item: ArtItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(downloadUrl(item)).header("User-Agent", Net.BROWSER_UA).build()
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
                val folder = Environment.DIRECTORY_DCIM + "/GoDeck"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                    val now = System.currentTimeMillis()
                    put(MediaStore.MediaColumns.DATE_ADDED, now / 1000)
                    put(MediaStore.MediaColumns.DATE_MODIFIED, now / 1000)
                    // Sort it by save time in the gallery's timeline.
                    if (!video) put(MediaStore.Images.Media.DATE_TAKEN, now) else put(MediaStore.Video.Media.DATE_TAKEN, now)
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
