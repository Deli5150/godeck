package com.godeck.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * Which photos and videos the Media screen shows. Stored in settings as a string:
 * "screenshots", "all", or "bucket:<id>:<name>" for one album (an Android MediaStore "bucket",
 * i.e. a folder such as Camera, Screenshots or WhatsApp Images).
 */
sealed interface MediaAlbum {
    val label: String
    val key: String

    data object Screenshots : MediaAlbum {
        override val label = "Screenshots & recordings"
        override val key = "screenshots"
    }

    data object All : MediaAlbum {
        override val label = "All photos & videos"
        override val key = "all"
    }

    data class Bucket(val id: String, val name: String) : MediaAlbum {
        override val label get() = name
        override val key get() = "bucket:$id:$name"
    }

    companion object {
        /** The saved choice, or the default for the device style (phones show the whole gallery). */
        fun from(saved: String, phone: Boolean): MediaAlbum = when {
            saved == Screenshots.key -> Screenshots
            saved == All.key -> All
            saved.startsWith("bucket:") -> saved.removePrefix("bucket:").split(":", limit = 2)
                .let { Bucket(it[0], it.getOrElse(1) { "Album" }) }
            phone -> All
            else -> Screenshots
        }
    }
}

/** An album on the device with how many items it holds. */
data class AlbumInfo(val album: MediaAlbum.Bucket, val count: Int)

/** A gallery app installed on the device. */
data class GalleryApp(val pkg: String, val label: String)

object MediaLibrary {
    private const val BUCKET_ID = "bucket_id"
    private const val BUCKET_NAME = "bucket_display_name"

    /** MediaStore selection for [album] (null = everything). */
    fun selection(album: MediaAlbum): Pair<String?, Array<String>?> = when (album) {
        MediaAlbum.All -> null to null
        MediaAlbum.Screenshots -> {
            val col = MediaStore.MediaColumns.RELATIVE_PATH
            // Screenshots, screen recordings, and artwork saved from GoDeck.
            "$col LIKE ? OR $col LIKE ? OR $col LIKE ?" to arrayOf("%Screenshots%", "%Screen record%", "%/GoDeck%")
        }
        is MediaAlbum.Bucket -> "$BUCKET_ID = ?" to arrayOf(album.id)
    }

    /** Every album holding photos or videos, biggest first. */
    fun albums(ctx: Context): List<AlbumInfo> {
        data class Acc(val name: String, val path: String, var count: Int)
        val found = LinkedHashMap<String, Acc>()
        val proj = arrayOf(BUCKET_ID, BUCKET_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
        for (base in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
            runCatching {
                ctx.contentResolver.query(base, proj, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        found.getOrPut(id) { Acc(c.getString(1) ?: "Unnamed", c.getString(2).orEmpty().trimEnd('/'), 0) }.count++
                    }
                }
            }
        }
        // Two folders can share a name (DCIM/GoDeck and Pictures/GoDeck): show where each one is.
        val dupes = found.values.groupBy { it.name }.filterValues { it.size > 1 }.keys
        return found.map { (id, a) ->
            val label = if (a.name in dupes && a.path.isNotBlank()) "${a.name} (${a.path.substringBeforeLast('/', a.path)})" else a.name
            AlbumInfo(MediaAlbum.Bucket(id, label), a.count)
        }.sortedByDescending { it.count }
    }

    /** Installed gallery apps (anything that declares itself a gallery or opens pictures), GoDeck excluded. */
    fun galleryApps(ctx: Context): List<GalleryApp> {
        val pm = ctx.packageManager
        val intents = listOf(
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
            Intent(Intent.ACTION_VIEW).setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*"),
        )
        val seen = LinkedHashMap<String, GalleryApp>()
        for (intent in intents) {
            val found = runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY) }.getOrDefault(emptyList())
            for (ri in found) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == ctx.packageName || pkg in seen) continue
                // Only apps that can also be opened on their own.
                if (pm.getLaunchIntentForPackage(pkg) == null) continue
                seen[pkg] = GalleryApp(pkg, ri.loadLabel(pm).toString())
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    fun open(ctx: Context, pkg: String): Boolean =
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let {
            runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        } ?: false
}
