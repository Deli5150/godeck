package com.godeck.launcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import java.io.File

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
    /** The intent action that starts one of its games. */
    val launchAction: String,
) {
    GameNative(
        "GameNative", listOf("app.gamenative", "app.gamenative.gold"), "gamenative",
        "In GameNative, open Settings › Frontend sync and choose any folder, then press Import again.",
        "app.gamenative.LAUNCH_GAME",
    ),
    DroidDeck(
        "DroidDeck", listOf("com.droiddeck.launcher", "com.tencent.ig", "com.antutu.benchmark.full", "com.ludashi.benchmark"),
        "droiddeck",
        "In DroidDeck, open the Games page, tap Frontend files (the sync button at the top) and choose any folder, then press Import again.",
        "com.droiddeck.launcher.LAUNCH_GAME",
    ),
}

/** What a one-click import did. */
sealed interface ImportResult {
    /** GoDeck needs All files access before it can look for the app's games. */
    data object NeedsAccess : ImportResult
    /** No export folder found: the export isn't turned on in that app yet. */
    data object NotFound : ImportResult
    data class Imported(val games: Int) : ImportResult
    /** Several possible folders, none obviously the app's; the user picks. */
    data class Choose(val folders: List<FoundFolder>) : ImportResult
}

/** A folder on the device holding frontend files. */
data class FoundFolder(val path: String, val games: Int, val allNumeric: Boolean)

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

    /**
     * The installed copy of [i]: a known package name first, then any app that accepts the
     * integration's launch request (renamed or modded builds), then an app with its name.
     */
    fun installedPackage(ctx: Context, i: Integration): String? {
        val pm = ctx.packageManager
        i.packages.firstOrNull { runCatching { pm.getPackageInfo(it, 0) }.isSuccess }?.let { return it }
        runCatching { pm.queryIntentActivities(Intent(i.launchAction), 0) }.getOrNull()
            ?.firstNotNullOfOrNull { it.activityInfo?.packageName }?.let { return it }
        val launchers = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        }.getOrDefault(emptyList())
        return launchers.firstOrNull { norm(it.loadLabel(pm).toString()).contains(norm(i.label)) }?.activityInfo?.packageName
    }

    fun folder(ctx: Context, i: Integration): Uri? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("tree:${i.name}", null)?.let(Uri::parse)

    /** Folders found by [autoImport], as file paths. */
    fun dirs(ctx: Context, i: Integration): Set<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("dirs:${i.name}", null).orEmpty()

    /** True once games from [i] are being imported (from found folders or a picked one). */
    fun isSetUp(ctx: Context, i: Integration): Boolean = folder(ctx, i) != null || dirs(ctx, i).isNotEmpty()

    fun setDirs(ctx: Context, i: Integration, paths: Set<String>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("dirs:${i.name}", paths).apply()
    }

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

    /** Stops importing [i]'s games. */
    fun clear(ctx: Context, i: Integration) {
        setFolder(ctx, i, null)
        setDirs(ctx, i, emptySet())
    }

    /** Whether GoDeck may read shared storage, which finding the export folders needs. */
    fun hasFileAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The system screen where the user grants All files access to GoDeck. */
    fun fileAccessIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
        else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    /** Folders we never look in: other apps' data and big media folders that can't hold exports. */
    private val skip = setOf("android", "dcim", "pictures", "movies", "music", "ringtones", "alarms", "notifications", "podcasts", "audiobooks", "recordings")

    /** Internal storage and every SD card or USB drive that's plugged in. */
    private fun storageRoots(ctx: Context): List<File> {
        val roots = LinkedHashSet<File>()
        roots += Environment.getExternalStorageDirectory()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                ctx.getSystemService(android.os.storage.StorageManager::class.java).storageVolumes
                    .filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
                    .mapNotNullTo(roots) { it.directory }
            }
        }
        // …/Android/data/<pkg>/files on each volume → that volume's root.
        ctx.getExternalFilesDirs(null).filterNotNull().forEach { d ->
            d.absolutePath.substringBefore("/Android/data/", "").takeIf { it.isNotEmpty() }?.let { roots += File(it) }
        }
        return roots.toList()
    }

    /** Every folder on the device's storage holding frontend files (searched several levels down). */
    fun findExportFolders(ctx: Context): List<FoundFolder> {
        val out = ArrayList<FoundFolder>()
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles() ?: return
            var games = 0
            var numeric = true
            for (f in children) {
                if (f.isFile && f.extension.lowercase() in sources) {
                    games++
                    if (numeric) numeric = runCatching { f.readText().trim().toIntOrNull() != null }.getOrDefault(false)
                }
            }
            if (games > 0) out += FoundFolder(dir.absolutePath, games, numeric)
            if (depth >= 7 || children.size > 5000) return
            for (f in children) {
                if (!f.isDirectory || f.name.startsWith(".")) continue
                if (depth == 0 && f.name.lowercase() in skip) continue
                walk(f, depth + 1)
            }
        }
        storageRoots(ctx).forEach { root ->
            runCatching { walk(root, 0) }.onFailure { Log.w("GoDeckIntegrations", "search of $root failed", it) }
        }
        return out.distinctBy { it.path }
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * One-click import: finds [i]'s export folder(s) on the device, remembers them and returns
     * how many games they list. A folder named after the app wins; otherwise a single folder not
     * already used by the other app is taken; if it's still unclear, the user is asked.
     */
    fun autoImport(ctx: Context, i: Integration): ImportResult {
        if (!hasFileAccess(ctx)) return ImportResult.NeedsAccess
        val taken = Integration.entries.filter { it != i }.flatMap { dirs(ctx, it) }.toSet()
        val found = findExportFolders(ctx).filter { it.path !in taken }
            // GameNative only exports numeric ids.
            .filter { i != Integration.GameNative || it.allNumeric }
        if (found.isEmpty()) return ImportResult.NotFound
        val named = found.filter { norm(it.path).contains(norm(i.label)) }
        val others = Integration.entries.filter { it != i }.map { norm(it.label) }
        val unclaimed = found.filter { f -> others.none { norm(f.path).contains(it) } }
        val pick = when {
            named.isNotEmpty() -> named
            unclaimed.size == 1 -> unclaimed
            unclaimed.isEmpty() -> return ImportResult.NotFound
            else -> return ImportResult.Choose(unclaimed)
        }
        return ImportResult.Imported(use(ctx, i, pick))
    }

    /** Imports from [folders] (the user's choice when [autoImport] asked). Returns the game count. */
    fun use(ctx: Context, i: Integration, folders: List<FoundFolder>): Int {
        setDirs(ctx, i, folders.map { it.path }.toSet())
        return scan(ctx, i).size
    }

    /** Every game listed in the integration's folders (and their sub-folders, one level down). */
    fun scan(ctx: Context, i: Integration): List<ExternalGame> {
        val out = ArrayList<ExternalGame>()
        scanTree(ctx, i, out)
        if (hasFileAccess(ctx)) dirs(ctx, i).forEach { scanDir(i, File(it), 0, out) }
        return out.distinctBy { it.key }
    }

    private fun scanDir(i: Integration, dir: File, depth: Int, out: MutableList<ExternalGame>) {
        for (f in dir.listFiles() ?: return) {
            if (f.isDirectory) {
                if (depth < 1) scanDir(i, f, depth + 1, out)
                continue
            }
            val source = sources[f.extension.lowercase()] ?: continue
            val gameId = runCatching { f.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() && it.length < 40 } ?: continue
            out += ExternalGame(i, source, gameId, f.nameWithoutExtension, f.lastModified())
        }
    }

    private fun scanTree(ctx: Context, i: Integration, out: MutableList<ExternalGame>) {
        val tree = folder(ctx, i) ?: return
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
    }

    /** Opens [i] (to turn on its export). */
    fun openApp(ctx: Context, i: Integration): Boolean {
        val pkg = installedPackage(ctx, i) ?: return false
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /** Starts [key]'s game in its app. False if the app isn't installed or refused the request. */
    fun launch(ctx: Context, key: String): Boolean {
        val (i, source, id) = ExternalGame.parse(key) ?: return false
        val pkg = installedPackage(ctx, i) ?: return false
        val intent = when (i) {
            Integration.GameNative -> Intent(i.launchAction)
                .setPackage(pkg)
                .putExtra("app_id", id.toIntOrNull() ?: return false)
                .putExtra("game_source", source)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            Integration.DroidDeck -> Intent(i.launchAction)
                .setClassName(pkg, "com.droiddeck.launcher.FrontEndActivity")
                .putExtra("app_id", id)
                .putExtra("game_source", source)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }
}
