package com.godeck.launcher.data.community

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/** One month of player history. */
data class MonthStat(val month: String, val avg: Float, val peak: Int, val gain: String?)

/** Player numbers for a Steam game, as SteamDB charts them. */
data class PlayerStats(
    val appId: String,
    val name: String?,
    /** Steam's header picture (newer games keep it at a hashed path, so it comes from the store). */
    val header: String?,
    val now: Int?,
    val peak24h: Int?,
    val allTimePeak: Int?,
    /** Newest first; the first entry is "Last 30 Days". */
    val months: List<MonthStat>,
)

/** A Steam store search result (for picking the right game). */
data class SteamHit(val id: String, val name: String, val image: String?)

/**
 * The SteamDB plugin's data. SteamDB itself has no public API, so the numbers come from the same
 * places it reads them: Steam's own live player count, plus the long-running public history.
 */
object SteamDb {
    private const val LIVE_TTL_MS = 5L * 60 * 1000
    private val live = ConcurrentHashMap<String, Pair<Long, Int>>()
    private val stats = ConcurrentHashMap<String, Pair<Long, PlayerStats>>()

    fun steamDbUrl(appId: String) = "https://steamdb.info/app/$appId/charts/"
    fun headerImage(appId: String) = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/$appId/header.jpg"

    /** Cached live count, if one was fetched in the last few minutes. */
    fun cachedPlayers(appId: String): Int? =
        live[appId]?.takeIf { System.currentTimeMillis() - it.first < LIVE_TTL_MS }?.second

    /** Players in game right now, straight from Steam. */
    suspend fun currentPlayers(appId: String): Int? = withContext(Dispatchers.IO) {
        cachedPlayers(appId)?.let { return@withContext it }
        runCatching {
            val body = Net.get("https://api.steampowered.com/ISteamUserStats/GetNumberOfCurrentPlayers/v1/?appid=$appId")
            val r = Net.json.parseToJsonElement(body).jsonObject["response"]?.jsonObject
            if (r?.get("result")?.jsonPrimitive?.contentOrNull != "1") null
            else r["player_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
        }.getOrNull()?.also { live[appId] = System.currentTimeMillis() to it }
    }

    private val numRx = Regex("""<span class="num">(\d+)</span>\s*<br>\s*([a-z0-9\- ]+)""")
    private val titleRx = Regex("""<h1 id="app-title"><a[^>]*>([^<]*)</a>""")
    private val rowRx = Regex(
        """<td class="month-cell[^"]*">\s*([^<]+?)\s*</td>\s*<td class="right num-f[^"]*">([\d.]+)</td>\s*""" +
            """<td class="right num-p[^"]*">[^<]*</td>\s*<td class="right gainorloss[^"]*">([^<]*)</td>\s*<td class="right num[^"]*">(\d+)</td>""",
    )

    /** Live count, 24-hour and all-time peaks, and the monthly history. */
    suspend fun stats(appId: String, force: Boolean = false): PlayerStats = withContext(Dispatchers.IO) {
        if (!force) stats[appId]?.takeIf { System.currentTimeMillis() - it.first < LIVE_TTL_MS }?.let { return@withContext it.second }
        val now = currentPlayers(appId)
        val html = runCatching { Net.get("https://steamcharts.com/app/$appId") }.getOrNull().orEmpty()
        val nums = numRx.findAll(html).associate { it.groupValues[2].trim() to it.groupValues[1].toIntOrNull() }
        val months = rowRx.findAll(html).map {
            MonthStat(
                month = it.groupValues[1].trim(),
                avg = it.groupValues[2].toFloatOrNull() ?: 0f,
                peak = it.groupValues[4].toIntOrNull() ?: 0,
                gain = it.groupValues[3].trim().ifBlank { null }?.takeIf { g -> g != "-" },
            )
        }.toList()
        val basic = runCatching {
            val body = Net.get("https://store.steampowered.com/api/appdetails?appids=$appId&filters=basic&l=english")
            Net.json.parseToJsonElement(body).jsonObject[appId]?.jsonObject?.get("data")?.jsonObject
        }.getOrNull()
        val name = basic?.get("name")?.jsonPrimitive?.contentOrNull?.ifBlank { null }
            ?: titleRx.find(html)?.groupValues?.get(1)?.let { htmlToText(it) }?.ifBlank { null }
        PlayerStats(
            appId = appId,
            name = name,
            header = basic?.get("header_image")?.jsonPrimitive?.contentOrNull ?: headerImage(appId),
            now = now ?: nums.entries.firstOrNull { it.key.startsWith("playing") }?.value,
            peak24h = nums["24-hour peak"],
            allTimePeak = nums["all-time peak"],
            months = months,
        ).also { stats[appId] = System.currentTimeMillis() to it }
    }

    /** Steam games matching [term], for "Change game". */
    suspend fun search(term: String): List<SteamHit> = withContext(Dispatchers.IO) {
        if (term.isBlank()) return@withContext emptyList()
        val body = Net.get("https://store.steampowered.com/api/storesearch/?term=${Net.enc(term)}&cc=us&l=en")
        Net.json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            val id = o["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            SteamHit(id, o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(), o["tiny_image"]?.jsonPrimitive?.contentOrNull)
        }
    }
}
