package com.godeck.launcher.data.community

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Everything GoDeck knows about a game beyond the APK, cached per package on disk. */
@Serializable
data class GameExtras(
    val play: PlayInfo? = null,
    /** Every "What's new" seen, newest first. */
    val updates: List<UpdateNote> = emptyList(),
    /** null until detected; afterwards the user's own list (may be edited or emptied). */
    val sources: List<ArtSource>? = null,
    val steamAppId: String? = null,
    val subreddit: String? = null,
    val playMissing: Boolean = false,
    /** Games from GameNative / DroidDeck: their Steam or GOG store details… */
    val store: StoreInfo? = null,
    /** …and every achievement (null until fetched). */
    val achievements: List<StoreAchievement>? = null,
    val storeMissing: Boolean = false,
    /** SteamDB plugin: the Steam game picked by hand when the detected one was wrong. */
    val steamDbAppId: String? = null,
)

class GameExtrasRepository(context: Context, redditClientId: () -> String) {
    private val dir = File(context.filesDir, "extras").apply { mkdirs() }
    private val flows = ConcurrentHashMap<String, MutableStateFlow<GameExtras>>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    val reddit = Reddit(redditClientId)

    private fun file(pkg: String) = File(dir, "$pkg.json")

    /** Called when the user changes a game's artwork sources (used by cloud sync). */
    var onLocalChange: (() -> Unit)? = null

    fun flow(pkg: String): StateFlow<GameExtras> = flows.getOrPut(pkg) {
        val loaded = runCatching { Net.json.decodeFromString<GameExtras>(file(pkg).readText()) }.getOrNull()
        MutableStateFlow(loaded ?: GameExtras())
    }.asStateFlow()

    private fun save(pkg: String, e: GameExtras) {
        flows.getOrPut(pkg) { MutableStateFlow(e) }.value = e
        runCatching {
            val tmp = File(dir, "$pkg.json.tmp")
            tmp.writeText(Net.json.encodeToString(e))
            tmp.renameTo(file(pkg))
        }
    }

    private fun update(pkg: String, block: (GameExtras) -> GameExtras) = save(pkg, block(flow(pkg).value))

    /**
     * Refreshes store details (at most every few hours unless [force]) and, the first time,
     * works out the game's Steam app and subreddit to use as artwork sources.
     */
    suspend fun refresh(pkg: String, name: String, force: Boolean = false) = withContext(Dispatchers.IO) {
        locks.getOrPut(pkg) { Mutex() }.withLock {
            // Games from GameNative / DroidDeck / cloud services aren't on Google Play: use their store instead.
            if (com.godeck.launcher.data.ExternalGame.parse(pkg) != null || com.godeck.launcher.data.CloudGame.idOf(pkg) != null) {
                refreshStore(pkg, name, force)
                if (flow(pkg).value.sources == null) detectSources(pkg, flow(pkg).value.store?.title?.ifBlank { null } ?: name)
                return@withLock
            }
            val cur = flow(pkg).value
            val stale = System.currentTimeMillis() - (cur.play?.fetchedAt ?: 0) > PLAY_TTL_MS
            if ((force || stale) && !(cur.playMissing && !force)) {
                runCatching { PlayStore.fetch(pkg) }
                    .onSuccess { info ->
                        update(pkg) { e ->
                            if (info == null) return@update e.copy(playMissing = true)
                            val note = info.version?.let { v ->
                                info.whatsNew?.takeIf { it.isNotBlank() }?.let { UpdateNote(v, it, info.updatedEpochSec) }
                            }
                            val updates = if (note != null && e.updates.none { it.version == note.version }) listOf(note) + e.updates
                            else e.updates
                            e.copy(play = info, updates = updates.take(50), playMissing = false)
                        }
                    }
                    .onFailure { Log.w(TAG, "play fetch failed for $pkg", it) }
            }
            if (flow(pkg).value.sources == null) detectSources(pkg, flow(pkg).value.play?.title?.ifBlank { null } ?: name)
        }
    }

    private fun refreshStore(pkg: String, name: String, force: Boolean) {
        val cur = flow(pkg).value
        val fresh = System.currentTimeMillis() - (cur.store?.fetchedAt ?: 0) < STORE_TTL_MS
        // Done for today, unless no Steam match was found yet (then the next visit tries again).
        if (!force && fresh && cur.achievements != null && (cur.achievements.isNotEmpty() || cur.steamAppId != null)) return
        // Cloud games have no store id GoDeck can use: they're matched by name, like Epic's.
        val (_, source, id) = com.godeck.launcher.data.ExternalGame.parse(pkg)
            ?: com.godeck.launcher.data.CloudGame.idOf(pkg)?.let { Triple(null, "CLOUD", it) }
            ?: return
        val steamId = id.takeIf { source == "STEAM" && it.all(Char::isDigit) }
        runCatching {
            var info = when {
                steamId != null -> StoreData.steamInfo(steamId)
                source == "GOG" && id.all(Char::isDigit) -> runCatching { StoreData.gogInfo(id) }.getOrNull()
                else -> null
            }
            // Other stores (Epic, Amazon…) have no public catalogue: the same game on Steam has
            // the same details and achievements.
            val matched = steamId ?: info?.steamAppId ?: StoreData.findSteamMatch(name, info?.title.orEmpty())
            if (info == null && matched != null) info = StoreData.steamInfo(matched)
            val achievements = matched?.let { runCatching { StoreData.steamAchievements(it) }.getOrNull() }
            update(pkg) { e ->
                e.copy(
                    store = info ?: e.store,
                    achievements = achievements ?: e.achievements ?: emptyList(),
                    storeMissing = info == null && e.store == null,
                    steamAppId = e.steamAppId ?: matched,
                )
            }
        }.onFailure { Log.w(TAG, "store fetch failed for $pkg", it) }
    }

    private fun detectSources(pkg: String, name: String) {
        // Steam games from GameNative / DroidDeck already carry their Steam app id.
        val known = com.godeck.launcher.data.ExternalGame.parse(pkg)?.takeIf { it.second == "STEAM" }?.third
        val steam = known ?: runCatching { SteamCommunity.findAppId(name) }.getOrNull()
        val sub = runCatching { reddit.findSubreddit(name) }.getOrNull()
        val sources = listOfNotNull(
            sub?.let { ArtSource(SourceType.Subreddit, it) },
            steam?.let { ArtSource(SourceType.Steam, it) },
        )
        update(pkg) { it.copy(sources = sources, steamAppId = steam, subreddit = sub) }
    }

    /** SteamDB plugin: use this Steam game for the player count (null = the detected one). */
    fun setSteamDbApp(pkg: String, appId: String?) = update(pkg) { it.copy(steamDbAppId = appId) }

    fun setSources(pkg: String, sources: List<ArtSource>) {
        applySources(pkg, sources)
        onLocalChange?.invoke()
    }

    private fun applySources(pkg: String, sources: List<ArtSource>) = update(pkg) { e ->
        e.copy(
            sources = sources,
            steamAppId = sources.firstOrNull { it.type == SourceType.Steam }?.value ?: e.steamAppId,
            subreddit = sources.firstOrNull { it.type == SourceType.Subreddit }?.value ?: e.subreddit,
        )
    }

    /** Every game's artwork sources (subreddits, Steam Community, web pages), for cloud sync. */
    fun exportSources(): Map<String, List<ArtSource>> =
        dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { f -> val pkg = f.name.removeSuffix(".json"); flow(pkg).value.sources?.let { pkg to it } }
            .toMap()

    /** Sources from another device (without echoing the change back). */
    fun importSources(all: Map<String, List<ArtSource>>) = all.forEach { (pkg, list) -> applySources(pkg, list) }

    /** Re-run automatic source detection (Sources › Reset). */
    suspend fun redetect(pkg: String, name: String) = withContext(Dispatchers.IO) {
        update(pkg) { it.copy(sources = null) }
        detectSources(pkg, flow(pkg).value.play?.title?.ifBlank { null } ?: name)
    }

    /** First pages per source, so revisiting a game (or its tab) shows artwork instantly. */
    private val firstPages = ConcurrentHashMap<ArtSource, Pair<Long, ArtPage>>()

    suspend fun loadArt(source: ArtSource, cursor: String?): ArtPage = withContext(Dispatchers.IO) {
        if (cursor == null) {
            firstPages[source]?.let { (at, page) -> if (System.currentTimeMillis() - at < ART_TTL_MS) return@withContext page }
        }
        // Sources are sometimes busy: try a couple more times before giving up (not when Reddit
        // asks for a human check, which retrying won't pass).
        var attempt = 0
        while (true) {
            try {
                return@withContext fetchArt(source, cursor).also { if (cursor == null) firstPages[source] = System.currentTimeMillis() to it }
            } catch (e: Exception) {
                if (e is RedditCaptchaException || ++attempt >= 3) throw e
                kotlinx.coroutines.delay(700L * attempt)
            }
        }
        @Suppress("UNREACHABLE_CODE") error("unreachable")
    }

    private fun fetchArt(source: ArtSource, cursor: String?): ArtPage =
        when (source.type) {
            SourceType.Subreddit -> reddit.artwork(source.value.removePrefix("r/").trim(), source.flair, cursor)
            SourceType.Steam -> SteamCommunity.artwork(source.value.trim(), cursor)
            SourceType.Web -> if (cursor == null) WebArt.fetch(source.value.trim()) else ArtPage(emptyList(), null)
        }

    companion object {
        private const val TAG = "GoDeckExtras"
        private const val PLAY_TTL_MS = 6L * 60 * 60 * 1000
        private const val STORE_TTL_MS = 24L * 60 * 60 * 1000
        private const val ART_TTL_MS = 30L * 60 * 1000
    }
}
