package com.godeck.launcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log

/**
 * Apps whose games GoDeck can list and launch. Both keep a "frontend" folder with one small file
 * per installed game, named after the game and holding its id; the extension says which store
 * it's from (`.steam`, `.epic`, `.gog`…). GoDeck reads that folder and launches each game
 * straight into the app.
 *
 * - GameNative: Settings › Frontend sync. Launch: action `app.gamenative.LAUNCH_GAME` with
 *   `app_id` (int) and `game_source` (STEAM, EPIC, GOG, AMAZON, CUSTOM_GAME).
 * - DroidDeck: Games page › Frontend files. Launch: `com.droiddeck.launcher.LAUNCH_GAME` to
 *   `FrontEndActivity` with `app_id` (string) and `game_source`.
 */
enum class Integration(
    val label: String,
    /** Release builds' package names, in order of preference. */
    val packages: List<String>,
    /** Prefix of the library ids GoDeck gives this app's games. */
    val prefix: String,
    /** Where the user turns on the folder export in that app. */
    val howTo: String,
) {
    GameNative(
        "GameNative", listOf("app.gamenative", "app.gamenative.gold"), "gamenative",
        "In GameNative, open Settings › Frontend sync and choose a folder for your games. Then pick the same folder here.",
    ),
    DroidDeck(
        "DroidDeck", listOf("com.droiddeck.launcher", "com.tencent.ig", "com.antutu.benchmark.full", "com.ludashi.benchmark"),
        "droiddeck",
        "In DroidDeck, open the Games page and use Frontend files (the sync button at the top) to choose a folder. Then pick the same folder here.",
    ),
}

/** A game that lives in GameNative or DroidDeck. */
data class ExternalGame(val integration: Integration, val source: String, val id: String, val title: String, val modified: Long) {
    /** Library id: unique and stable, so artwork, favourites and play time stick to it. */
    val key: String get() = "${integration.prefix}:$source:$id"

    companion object {
        fun parse(key: String): Triple<Integration, String, String>? {
            val parts = key.split(":", limit = 3)
            if (parts.size != 3) return null
            val integration = Integration.entries.firstOrNull { it.prefix == parts[0] } ?: return null
            return Triple(integration, parts[1], parts[2])
        }
    }
}

object Integrations {
    private const val PREFS = "integrations"

    /** File extension → game source, for both apps' exports. */
    private val sources = mapOf(
        "steam" to "STEAM", "epic" to "EPIC", "gog" to "GOG", "amazon" to "AMAZON", "pcgame" to "CUSTOM_GAME",
        "xbox" to "XBOX", "ubisoft" to "UBISOFT", "ea" to "EA", "rockstar" to "ROCKSTAR", "battlenet" to "BATTLENET",
        "itch" to "ITCH", "gamejolt" to "GAMEJOLT",
    )

    fun installedPackage(ctx: Context, i: Integration): String? =
        i.packages.firstOrNull { runCatching { ctx.packageManager.getPackageInfo(it, 0) }.isSuccess }

    fun folder(ctx: Context, i: Integration): Uri? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("tree:${i.name}", null)?.let(Uri::parse)

    fun setFolder(ctx: Context, i: Integration, tree: Uri?) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        folder(ctx, i)?.takeIf { it != tree }?.let { old ->
            runCatching { ctx.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        if (tree == null) {
            prefs.edit().remove("tree:${i.name}").apply()
        } else {
            ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            prefs.edit().putString("tree:${i.name}", tree.toString()).apply()
        }
    }

    /** Every game listed in the integration's folder (and its sub-folders, one level down). */
    fun scan(ctx: Context, i: Integration): List<ExternalGame> {
        val tree = folder(ctx, i) ?: return emptyList()
        val out = ArrayList<ExternalGame>()
        fun walk(docId: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val cols = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            runCatching {
                ctx.contentResolver.query(children, cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < 1) walk(id, depth + 1)
                            continue
                        }
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val source = sources[ext] ?: continue
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        val gameId = runCatching {
                            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString().trim() }
                        }.getOrNull()?.takeIf { it.isNotBlank() && it.length < 40 } ?: continue
                        out += ExternalGame(i, source, gameId, name.substringBeforeLast('.'), c.getLong(3))
                    }
                }
            }.onFailure { Log.w("GoDeckIntegrations", "can't read ${i.label} folder", it) }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), 0)
        return out.distinctBy { it.key }
    }

    /** Starts [key]'s game in its app. False if the app isn't installed or refused the request. */
    fun launch(ctx: Context, key: String): Boolean {
        val (i, source, id) = ExternalGame.parse(key) ?: return false
        val pkg = installedPackage(ctx, i) ?: return false
        val intent = when (i) {
            Integration.GameNative -> Intent("app.gamenative.LAUNCH_GAME")
                .setPackage(pkg)
                .putExtra("app_id", id.toIntOrNull() ?: return false)
                .putExtra("game_source", source)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            Integration.DroidDeck -> Intent("com.droiddeck.launcher.LAUNCH_GAME")
                .setClassName(pkg, "com.droiddeck.launcher.FrontEndActivity")
                .putExtra("app_id", id)
                .putExtra("game_source", source)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }
}
