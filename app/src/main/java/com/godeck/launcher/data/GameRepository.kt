package com.godeck.launcher.data

import kotlinx.coroutines.withContext

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import android.os.storage.StorageManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

class GameRepository(
    private val context: Context,
    private val settings: Settings,
    val sgdb: SteamGridDb,
    val steam: SteamStore,
    /** Cloud gaming services (GeForce NOW, Xbox Cloud Gaming), in the order the Streaming tab lists them. */
    val cloud: List<CloudService>,
) {
    /** The service a cloud game streams from. */
    fun cloudService(id: String): CloudService? = cloud.firstOrNull { it.id == id }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pm: PackageManager = context.packageManager
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val metaFile = File(context.filesDir, "library.json")
    private val sessionPrefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val metaLock = Mutex()

    private var meta: MutableMap<String, AppMeta> = loadMeta()

    /** Called after any user-visible library change is persisted (used by cloud sync). */
    var onLocalChange: (() -> Unit)? = null

    private val collectionsFile = File(context.filesDir, "collections.json")
    private val _collections = MutableStateFlow(loadCollections())
    val collections: StateFlow<List<GameCollection>> = _collections.asStateFlow()

    private val _apps = MutableStateFlow<List<Game>>(emptyList())
    /** Every launchable app (games and non-games), including hidden ones — the UI filters those. */
    val apps: StateFlow<List<Game>> = _apps.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _artStatus = MutableStateFlow<String?>(null)
    /** Human-readable status of the background artwork downloader, or null when idle. */
    val artStatus: StateFlow<String?> = _artStatus.asStateFlow()

    private var autoArtJob: Job? = null
    private var raw: List<RawApp> = emptyList()

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) = refresh()
            },
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        refresh()
        // Cloud library changes (sign-in, refresh, sign-out) update the cloud games.
        scope.launch {
            kotlinx.coroutines.flow.combine(cloud.map { it.library }) { it.toList() }.collect {
                // A library that arrives while the apps are still loading is applied once they're
                // loaded (dropping it would leave that service's games out until the next refresh).
                _loaded.first { it }
                raw = raw.filter { r -> r.cloud == null } + queryCloud()
                publish()
                startAutoArt()
            }
        }
    }

    // ---------------------------------------------------------------- loading

    private data class RawApp(
        val packageName: String,
        val label: String,
        val art: IconArt?,
        val isGame: Boolean,
        val installTime: Long,
        val updateTime: Long,
        val versionName: String?,
        val sizeBytes: Long,
        val host: Integration? = null,
        val cloud: CloudGame? = null,
        val clouds: List<CloudGame> = listOfNotNull(cloud),
    )

    /** Prepared icons, keyed by package + update time so unchanged apps are never re-processed. */
    private val artCache = java.util.concurrent.ConcurrentHashMap<String, IconArt>()
    private var refreshJob: Job? = null

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            // Phase 1: names and icons — enough to draw everything. Publish right away.
            raw = queryInstalled() + queryIntegrations() + queryCloud()
            syncUsageStats()
            publish()
            _loaded.value = true
            startAutoArt()
            // Phase 2: sizes on disk are slow to query; fill them in afterwards.
            val usage = hasUsageAccess()
            raw = raw.map { r ->
                if (r.host != null || r.cloud != null) r
                else runCatching { r.copy(sizeBytes = sizeOf(pm.getApplicationInfo(r.packageName, 0), usage)) }.getOrDefault(r)
            }
            publish()
        }
    }

    private suspend fun queryInstalled(): List<RawApp> {
        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
        )
        val packages = intents.flatMap { pm.queryIntentActivities(it, 0) }
            .map { it.activityInfo.packageName }
            .filter { it != context.packageName }
            .distinct()
        val previousSizes = raw.associate { it.packageName to it.sizeBytes }
        // Icons are the slow part; load them in parallel across cores.
        return coroutineScope {
            packages.map { pkg ->
                async {
                    runCatching {
                        val pi = pm.getPackageInfo(pkg, 0)
                        val ai = pi.applicationInfo ?: return@runCatching null
                        @Suppress("DEPRECATION")
                        val isGame = ai.category == ApplicationInfo.CATEGORY_GAME ||
                            (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                        val artKey = "$pkg@${pi.lastUpdateTime}"
                        val art = artCache[artKey] ?: runCatching { IconArt.from(ai.loadIcon(pm)) }.getOrNull()
                            ?.also { artCache[artKey] = it }
                        RawApp(
                            packageName = pkg,
                            label = ai.loadLabel(pm).toString(),
                            art = art,
                            isGame = isGame,
                            installTime = pi.firstInstallTime,
                            updateTime = pi.lastUpdateTime,
                            versionName = pi.versionName,
                            sizeBytes = previousSizes[pkg] ?: apkSize(ai),
                        )
                    }.onFailure { Log.w(TAG, "skip $pkg", it) }.getOrNull()
                }
            }.awaitAll().filterNotNull()
        }
    }

    /** Games listed by GameNative / DroidDeck (only while that app is installed). */
    private fun queryIntegrations(): List<RawApp> = Integration.entries.flatMap { i ->
        val pkg = Integrations.installedPackage(context, i) ?: return@flatMap emptyList()
        // Their covers start from the host app's icon until SteamGridDB artwork arrives.
        val hostArt = runCatching {
            val pi = pm.getPackageInfo(pkg, 0)
            val key = "$pkg@${pi.lastUpdateTime}"
            artCache[key] ?: IconArt.from(pi.applicationInfo!!.loadIcon(pm)).also { artCache[key] = it }
        }.getOrNull()
        Integrations.scan(context, i).map { g ->
            RawApp(
                packageName = g.key, label = g.title, art = hostArt, isGame = true,
                installTime = g.modified, updateTime = g.modified, versionName = null, sizeBytes = 0, host = i,
            )
        }
    }

    /** Games in the cloud services' libraries (while signed in). They're always games, never installed. */
    // The same game in more than one service's library is one game, with each service's copy;
    // it keeps the first service's key (GeForce NOW before Xbox), so its play time and artwork stick.
    private fun queryCloud(): List<RawApp> = cloud.flatMap { it.library.value }.distinctBy { it.key }
        .groupBy { cloudTitleKey(it.title) }.values.map { copies ->
            // The entry is keyed by one of its copies: the one this game's history, pins and
            // collections were saved under (here or on a synced device signed in elsewhere).
            val g = copies.maxBy { c -> meta[c.key]?.let { m -> maxOf(m.lastPlayed, m.streamPinnedAt, 1L) } ?: 0L }
            RawApp(
                packageName = g.key, label = g.title, art = null, isGame = true,
                installTime = 0L, updateTime = 0L, versionName = null, sizeBytes = 0, cloud = g, clouds = copies,
            )
        }

    /** A cloud game's title reduced to what identifies the game, to spot it on several services. */
    private fun cloudTitleKey(title: String): String {
        var t = title.lowercase(java.util.Locale.ROOT)
            .replace(Regex("[™®©]"), "")
            .replace("&", " and ")
        // Platform tags the stores add to the same game's name.
        for (suffix in CLOUD_TITLE_SUFFIXES) t = t.replace(Regex("[\\s:\\-–(]+" + Regex.escape(suffix) + "\\)?\\s*$"), "")
        return t.replace(Regex("[^\\p{L}\\p{N}]+"), "")
    }

    /** Re-reads the integrations' folders (they change as games are installed in those apps). */
    fun refreshIntegrations() {
        scope.launch {
            val ext = queryIntegrations()
            val before = raw.filter { it.host != null }.map { it.packageName }.toSet()
            if (ext.map { it.packageName }.toSet() != before) {
                raw = raw.filter { it.host == null } + ext
                publish()
                startAutoArt()
            }
        }
    }

    private fun apkSize(ai: ApplicationInfo): Long =
        (listOfNotNull(ai.sourceDir) + (ai.splitSourceDirs?.toList() ?: emptyList())).sumOf { File(it).length() }

    private fun sizeOf(ai: ApplicationInfo, usage: Boolean): Long {
        if (usage) {
            runCatching {
                val ssm = context.getSystemService(StorageStatsManager::class.java)
                val st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, Process.myUserHandle())
                return st.appBytes + st.dataBytes
            }
        }
        return apkSize(ai)
    }

    private fun publish() {
        _apps.value = raw.map { r ->
            Game(
                packageName = r.packageName,
                label = r.label,
                art = r.art,
                isGameByCategory = r.isGame,
                installTime = r.installTime,
                updateTime = r.updateTime,
                versionName = r.versionName,
                sizeBytes = r.sizeBytes,
                meta = (meta[r.packageName] ?: AppMeta(r.packageName)).let { m ->
                    // The cloud service's own pictures stand in until other artwork is chosen or found.
                    val c = r.cloud ?: return@let m
                    m.copy(
                        capsuleUrl = m.capsuleUrl ?: c.boxArt,
                        wideUrl = m.wideUrl ?: c.banner ?: c.hero,
                        heroUrl = m.heroUrl ?: c.hero ?: c.banner,
                    )
                },
                host = r.host,
                cloud = r.cloud,
                clouds = r.clouds,
            )
        }.sortedBy { it.name.lowercase() }
    }

    // ---------------------------------------------------------------- metadata

    private fun loadMeta(): MutableMap<String, AppMeta> = runCatching {
        if (!metaFile.exists()) return@runCatching mutableMapOf()
        json.decodeFromString<List<AppMeta>>(metaFile.readText()).associateBy { it.packageName }.toMutableMap()
    }.getOrElse { mutableMapOf() }

    private var saveJob: Job? = null
    private fun scheduleSave(notify: Boolean = true) {
        saveJob?.cancel()
        saveJob = scope.launch(Dispatchers.IO) {
            delay(400)
            val snapshot = metaLock.withLock { meta.values.toList() }
            val tmp = File(metaFile.parentFile, metaFile.name + ".tmp")
            tmp.writeText(json.encodeToString(snapshot))
            tmp.renameTo(metaFile)
            if (notify) onLocalChange?.invoke()
        }
    }

    /** Snapshot of every app's metadata, for cloud sync. */
    suspend fun exportMeta(): List<AppMeta> = metaLock.withLock { meta.values.toList() }

    /** Folder for pictures imported as artwork (also where synced ones are downloaded). */
    val customArtDir: File get() = File(context.filesDir, "custom-art").apply { mkdirs() }

    /** Sets art from another device's synced pictures, without echoing the change back. */
    suspend fun applySyncedArt(art: List<Triple<String, ArtType, String>>) {
        if (art.isEmpty()) return
        metaLock.withLock {
            for ((pkg, type, url) in art) meta[pkg] = (meta[pkg] ?: AppMeta(pkg)).withArt(type, url)
        }
        publish()
        scheduleSave(notify = false)
    }

    /**
     * Applies metadata from another device. Choices (art, favourites, names, hidden…) come from
     * the cloud copy; play statistics keep whichever is larger so neither device loses time.
     */
    suspend fun importMeta(remote: List<AppMeta>) {
        metaLock.withLock {
            for (r in remote) {
                val local = meta[r.packageName]
                var merged = if (local == null) r else r.copy(
                    playTimeMs = maxOf(r.playTimeMs, local.playTimeMs),
                    lastPlayed = maxOf(r.lastPlayed, local.lastPlayed),
                    sessions = (r.sessions + local.sessions).distinct(),
                    // The streaming service goes with whichever device played it last.
                    lastCloudService = if (local.lastPlayed > r.lastPlayed) local.lastCloudService
                        else r.lastCloudService ?: local.lastCloudService,
                )
                // Art imported from a picture lives only on the device it was imported on: don't
                // take another device's file path, keep this device's own choice instead.
                for (t in ArtType.entries) {
                    if (merged.art(t)?.startsWith("file:") == true) merged = merged.withArt(t, local?.art(t))
                }
                meta[r.packageName] = merged
            }
        }
        publish()
        scheduleSave(notify = false)
    }

    // ---------------------------------------------------------------- collections

    private fun loadCollections(): List<GameCollection> = runCatching {
        if (!collectionsFile.exists()) return@runCatching emptyList()
        json.decodeFromString<List<GameCollection>>(collectionsFile.readText())
    }.getOrElse { emptyList() }

    private fun setCollections(list: List<GameCollection>, notify: Boolean = true) {
        _collections.value = list
        scope.launch(Dispatchers.IO) {
            val tmp = File(collectionsFile.parentFile, collectionsFile.name + ".tmp")
            tmp.writeText(json.encodeToString(list))
            tmp.renameTo(collectionsFile)
            if (notify) onLocalChange?.invoke()
        }
    }

    fun createCollection(name: String, firstPackage: String? = null): GameCollection {
        val c = GameCollection(
            id = java.util.UUID.randomUUID().toString(),
            name = name.trim(),
            packages = listOfNotNull(firstPackage),
        )
        setCollections(_collections.value + c)
        return c
    }

    fun renameCollection(id: String, name: String) =
        setCollections(_collections.value.map { if (it.id == id) it.copy(name = name.trim()) else it })

    fun deleteCollection(id: String) = setCollections(_collections.value.filterNot { it.id == id })

    fun toggleInCollection(id: String, pkg: String) = setCollections(
        _collections.value.map { c ->
            if (c.id != id) c
            else c.copy(packages = if (pkg in c.packages) c.packages - pkg else c.packages + pkg)
        },
    )

    fun importCollections(list: List<GameCollection>) = setCollections(list, notify = false)

    fun updateMeta(pkg: String, block: (AppMeta) -> AppMeta) {
        scope.launch {
            metaLock.withLock { meta[pkg] = block(meta[pkg] ?: AppMeta(pkg)) }
            publish()
            scheduleSave()
        }
    }

    fun toggleFavorite(pkg: String) = updateMeta(pkg) { it.copy(favorite = !it.favorite) }
    fun togglePinned(pkg: String) = updateMeta(pkg) { it.copy(pinnedAt = if (it.pinnedAt > 0) 0L else System.currentTimeMillis()) }
    fun toggleStreamPinned(pkg: String) =
        updateMeta(pkg) { it.copy(streamPinnedAt = if (it.streamPinnedAt > 0) 0L else System.currentTimeMillis()) }
    fun setHidden(pkg: String, hidden: Boolean) = updateMeta(pkg) { it.copy(hidden = hidden) }
    fun setGameOverride(pkg: String, isGame: Boolean?) = updateMeta(pkg) { it.copy(isGameOverride = isGame) }
    fun rename(pkg: String, name: String?) = updateMeta(pkg) { it.copy(customName = name?.takeIf { n -> n.isNotBlank() }) }
    fun setLogoPlacement(pkg: String, p: LogoPlacement) =
        updateMeta(pkg) { it.copy(logoX = p.x, logoY = p.y, logoScale = p.scale) }
    fun setArt(pkg: String, type: ArtType, url: String?) = updateMeta(pkg) { it.withArt(type, url) }

    /**
     * Copies a picture the user picked into GoDeck's own storage and uses it as [type] art for
     * [pkg] (the picked file may be temporary or later deleted from the gallery).
     */
    suspend fun importArt(pkg: String, type: ArtType, uri: android.net.Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dir = java.io.File(context.filesDir, "custom-art").apply { mkdirs() }
            // Replace any earlier import for the same slot.
            dir.listFiles { f -> f.name.startsWith("$pkg-${type.name}-") }?.forEach { it.delete() }
            val ext = when (context.contentResolver.getType(uri)) {
                "image/png" -> "png"; "image/webp" -> "webp"; "image/gif" -> "gif"; else -> "jpg"
            }
            val file = java.io.File(dir, "$pkg-${type.name}-${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
            setArt(pkg, type, android.net.Uri.fromFile(file).toString())
        }.isSuccess
    }
    /** Saves an already-cropped picture as [type] art for [pkg] (PNG for logos, to keep transparency). */
    suspend fun importArtBitmap(pkg: String, type: ArtType, bitmap: android.graphics.Bitmap): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val dir = java.io.File(context.filesDir, "custom-art").apply { mkdirs() }
            dir.listFiles { f -> f.name.startsWith("$pkg-${type.name}-") }?.forEach { it.delete() }
            val png = type == ArtType.Logo
            val file = java.io.File(dir, "$pkg-${type.name}-${System.currentTimeMillis()}.${if (png) "png" else "jpg"}")
            file.outputStream().use {
                bitmap.compress(if (png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG, 92, it)
            }
            setArt(pkg, type, android.net.Uri.fromFile(file).toString())
        }.isSuccess
    }

    fun resetArt(pkg: String) = updateMeta(pkg) {
        it.copy(capsuleUrl = null, wideUrl = null, heroUrl = null, logoUrl = null, sgdbGameId = null, autoArtTried = true)
    }

    // ---------------------------------------------------------------- launching & play time

    /** Streams a cloud game; play time is counted until GoDeck is back, as for host games. */
    /** [service]: which service's copy to stream; null streams the one it was last streamed from. */
    fun stream(game: Game, browser: Boolean = false, service: String? = null): StreamResult {
        val c = game.clouds.firstOrNull { it.service == service } ?: game.lastCloud ?: return StreamResult.Failed
        val result = cloudService(c.service)?.stream(c, browser) ?: StreamResult.Failed
        if (result != StreamResult.Failed) {
            val now = System.currentTimeMillis()
            sessionPrefs.edit().putString("pkg", game.packageName).putLong("start", now).apply()
            updateMeta(game.packageName) { it.copy(lastPlayed = now, lastCloudService = c.service) }
        }
        return result
    }

    fun launch(game: Game): Boolean {
        if (game.cloud != null) return stream(game) != StreamResult.Failed
        if (game.host != null) {
            // Played through GameNative / DroidDeck; time is counted until GoDeck is back.
            if (!Integrations.launch(context, game.packageName)) return false
            val now = System.currentTimeMillis()
            sessionPrefs.edit().putString("pkg", game.packageName).putLong("start", now).apply()
            updateMeta(game.packageName) { it.copy(lastPlayed = now) }
            return true
        }
        val intent = pm.getLaunchIntentForPackage(game.packageName)
            ?: pm.getLeanbackLaunchIntentForPackage(game.packageName)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try {
            context.startActivity(intent)
            val now = System.currentTimeMillis()
            sessionPrefs.edit().putString("pkg", game.packageName).putLong("start", now).apply()
            updateMeta(game.packageName) { it.copy(lastPlayed = now) }
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** Call when the launcher comes back to the foreground: closes the open play session. */
    fun onLauncherResumed() {
        val pkg = sessionPrefs.getString("pkg", null)
        val start = sessionPrefs.getLong("start", 0L)
        if (pkg != null && start > 0) {
            sessionPrefs.edit().clear().apply()
            val duration = (System.currentTimeMillis() - start).coerceIn(0, 12L * 60 * 60 * 1000)
            if (duration > 10_000) {
                updateMeta(pkg) { m ->
                    val cutoff = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
                    m.copy(
                        playTimeMs = m.playTimeMs + duration,
                        sessions = (m.sessions + Session(start, duration)).filter { it.start >= cutoff },
                    )
                }
            }
        }
        scope.launch { if (syncUsageStats()) publish() }
        refreshIntegrations()
    }

    /**
     * When usage access is granted, Android's own records are more accurate than ours
     * (they include time from launches outside GoDeck), so take the larger of the two.
     */
    private suspend fun syncUsageStats(): Boolean {
        if (!hasUsageAccess()) return false
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return false
        val now = System.currentTimeMillis()
        val stats = runCatching { usm.queryAndAggregateUsageStats(0, now) }.getOrNull() ?: return false
        val twoWeeks = runCatching {
            usm.queryAndAggregateUsageStats(now - 14L * 24 * 60 * 60 * 1000, now)
        }.getOrNull().orEmpty()
        var changed = false
        metaLock.withLock {
            for (app in raw) {
                val s = stats[app.packageName] ?: continue
                val m = meta[app.packageName] ?: AppMeta(app.packageName)
                val recent = twoWeeks[app.packageName]?.totalTimeInForeground ?: 0L
                val tracked2w = m.sessions.filter { it.start >= now - 14L * 24 * 60 * 60 * 1000 }.sumOf { it.durationMs }
                val newMeta = m.copy(
                    playTimeMs = maxOf(m.playTimeMs, s.totalTimeInForeground),
                    lastPlayed = maxOf(m.lastPlayed, s.lastTimeVisible),
                    sessions = if (recent > tracked2w) {
                        // Collapse into one synthetic session so "last two weeks" reflects Android's figure.
                        listOf(Session(now - 1, recent))
                    } else m.sessions,
                )
                if (newMeta != m) {
                    meta[app.packageName] = newMeta; changed = true
                }
            }
        }
        if (changed) scheduleSave()
        return changed
    }

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    // ---------------------------------------------------------------- auto-artwork (SteamGridDB, then the Steam Store)

    fun startAutoArt(force: Boolean = false) {
        val s = settings.value
        if (!s.autoFetchArt && !force) return
        if (autoArtJob?.isActive == true) return
        autoArtJob = scope.launch(Dispatchers.IO) {
            if (force) metaLock.withLock {
                meta.replaceAll { _, m -> if (m.capsuleUrl == null) m.copy(autoArtTried = false) else m }
            }
            val todo = _apps.value.filter { g ->
                // Cloud games show the service's pictures until then, so look at what was saved.
                val capsule = if (g.cloud != null) meta[g.packageName]?.capsuleUrl else g.meta.capsuleUrl
                (g.isGame || s.libraryShowsAllApps) && !g.meta.hidden && !g.meta.autoArtTried && capsule == null
            }
            todo.forEachIndexed { i, g ->
                _artStatus.value = "Fetching artwork ${i + 1} of ${todo.size}: ${g.name}"
                runCatching { autoMatch(g) }
                    .onFailure {
                        Log.w(TAG, "auto art failed for ${g.packageName}", it)
                    }
                delay(250)
            }
            _artStatus.value = null
        }
    }

    /** Steam app id for games from GameNative / DroidDeck's Steam library (an exact match). */
    fun steamAppIdOf(pkg: String): String? =
        ExternalGame.parse(pkg)?.takeIf { it.second == "STEAM" }?.third?.takeIf { it.all(Char::isDigit) }

    private suspend fun autoMatch(g: Game) {
        val steamId = steamAppIdOf(g.packageName)
        // SteamGridDB first (when there's a key); the Steam Store then fills in whatever is missing.
        if (sgdb.hasKey) runCatching {
            val exact = steamId?.let { runCatching { sgdb.gameForSteamApp(it) }.getOrNull() }
            val match = exact ?: sgdb.search(cleanName(g.name)).firstOrNull()
            if (match != null) applySgdbGame(g.packageName, match.id, onlyMissing = true)
        }.onFailure { Log.w(TAG, "SteamGridDB art failed for ${g.packageName}", it) }
        val m = meta[g.packageName]
        if (m == null || ArtType.entries.any { m.art(it) == null }) {
            // Only take a Steam game whose name matches exactly, so apps never get a stranger's artwork.
            val appId = steamId?.toLongOrNull() ?: run {
                val want = storeKey(cleanName(g.name))
                steam.search(cleanName(g.name)).firstOrNull { storeKey(it.name) == want }?.appId
            }
            if (appId != null) applySteamGame(g.packageName, appId, onlyMissing = true)
        }
        updateMeta(g.packageName) { it.copy(autoArtTried = true) }
    }

    /** Use Steam's official artwork of every type for [appId] on [pkg]. */
    suspend fun applySteamGame(pkg: String, appId: Long, onlyMissing: Boolean = false) {
        val current = meta[pkg] ?: AppMeta(pkg)
        val picked = ArtType.entries.associateWith { type ->
            if (onlyMissing && current.art(type) != null) current.art(type)
            else runCatching { steam.art(appId, type).firstOrNull()?.url }.getOrNull() ?: current.art(type)
        }
        updateMeta(pkg) {
            it.copy(
                autoArtTried = true,
                capsuleUrl = picked[ArtType.Capsule],
                wideUrl = picked[ArtType.Wide],
                heroUrl = picked[ArtType.Hero],
                logoUrl = picked[ArtType.Logo],
            )
        }
    }

    private fun storeKey(name: String) = name.lowercase().replace(Regex("[^a-z0-9]"), "")

    /** Pull the top-rated asset of every type for [gameId] and assign it to [pkg]. */
    suspend fun applySgdbGame(pkg: String, gameId: Int, onlyMissing: Boolean = false) {
        val current = meta[pkg] ?: AppMeta(pkg)
        val picked = ArtType.entries.associateWith { type ->
            if (onlyMissing && current.art(type) != null) current.art(type)
            else runCatching { sgdb.assets(gameId, type).firstOrNull()?.url }.getOrNull() ?: current.art(type)
        }
        updateMeta(pkg) {
            it.copy(
                sgdbGameId = gameId,
                autoArtTried = true,
                capsuleUrl = picked[ArtType.Capsule],
                wideUrl = picked[ArtType.Wide],
                heroUrl = picked[ArtType.Hero],
                logoUrl = picked[ArtType.Logo],
            )
        }
    }

    // ---------------------------------------------------------------- avatar

    val avatarFile: File get() = File(context.filesDir, "avatar.img")

    fun saveAvatar(uri: android.net.Uri) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    avatarFile.outputStream().use { input.copyTo(it) }
                }
                settings.update { it.copy(hasAvatar = true, avatarVersion = it.avatarVersion + 1) }
                onLocalChange?.invoke()
            }
        }
    }

    companion object {
        /** Endings stores add to a game's name for their platform ("… for Windows", "… (PC)"). */
        private val CLOUD_TITLE_SUFFIXES = listOf(
            "for windows 10", "for windows", "windows 10 edition", "windows edition", "windows", "pc",
            "xbox series x|s", "xbox one", "standard edition",
        )

        private const val TAG = "GoDeckRepo"

        /** Strip trademark symbols and edition suffixes that hurt SteamGridDB matching. */
        fun cleanName(name: String): String = name
            .replace(Regex("[™®©]"), "")
            .replace(Regex("\\s*[-:]\\s*(Android|Mobile|Lite|Free|HD)\\b.*", RegexOption.IGNORE_CASE), "")
            .trim()
    }
}
