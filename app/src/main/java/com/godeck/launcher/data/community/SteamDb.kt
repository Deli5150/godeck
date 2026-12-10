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

/**
 * Reads SteamDB's own charts page (players now, 24-hour and all-time peaks, monthly peaks) in an
 * invisible WebView. SteamDB has no API and turns plain requests away with a browser check, which
 * a real browser engine passes. Used when the public history has no numbers for a game.
 */
object SteamDbPage {
    private const val TIMEOUT_MS = 25_000L
    private val cache = ConcurrentHashMap<String, Pair<Long, PlayerStats>>()

    private const val EXTRACT_JS = """
        (function(){
          var ul = document.querySelector('ul.app-chart-numbers-big');
          if (!ul) return null;
          var nums = {};
          ul.querySelectorAll('li').forEach(function(li){
            var s = li.querySelector('strong'); if (!s) return;
            var n = parseInt(s.textContent.replace(/[^0-9]/g,''), 10);
            var t = li.textContent.toLowerCase();
            if (t.indexOf('right now') >= 0) nums.now = n;
            else if (t.indexOf('24-hour') >= 0) nums.peak24 = n;
            else if (t.indexOf('all-time') >= 0) nums.allTime = n;
          });
          var months = [];
          document.querySelectorAll('#chart-month-table tbody tr').forEach(function(tr){
            var td = tr.querySelectorAll('td'); if (td.length < 4) return;
            var name = td[0].childNodes[0] ? td[0].childNodes[0].textContent.trim() : td[0].textContent.trim();
            months.push({ month: name, peak: parseInt(td[1].getAttribute('data-sort') || '0', 10), gain: td[3].textContent.trim() });
          });
          var h1 = document.querySelector('h1');
          return JSON.stringify({ name: h1 ? h1.textContent.trim() : null, now: nums.now, peak24: nums.peak24, allTime: nums.allTime, months: months });
        })()
    """

    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    suspend fun fetch(context: android.content.Context, appId: String): PlayerStats? {
        cache[appId]?.takeIf { System.currentTimeMillis() - it.first < 10 * 60 * 1000 }?.let { return it.second }
        val raw = kotlinx.coroutines.withTimeoutOrNull(TIMEOUT_MS) {
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                    val web = android.webkit.WebView(context.applicationContext)
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    var done = false
                    fun finish(v: String?) {
                        if (done) return
                        done = true
                        handler.removeCallbacksAndMessages(null)
                        web.stopLoading(); web.destroy()
                        if (cont.isActive) cont.resumeWith(Result.success(v))
                    }
                    web.settings.javaScriptEnabled = true
                    web.settings.domStorageEnabled = true
                    web.settings.userAgentString = web.settings.userAgentString.replace("; wv", "")
                    web.webViewClient = android.webkit.WebViewClient()
                    // Poll until the numbers are on the page (the browser check may come first).
                    // Once the numbers show, give the monthly table a few more seconds to appear.
                    var waitedForMonths = 0
                    val poll = object : Runnable {
                        override fun run() {
                            if (done) return
                            web.evaluateJavascript(EXTRACT_JS) { r ->
                                val ok = r != null && r != "null"
                                val hasMonths = ok && !r.contains("\\\"months\\\":[]")
                                when {
                                    ok && (hasMonths || waitedForMonths >= 8) -> finish(r)
                                    ok -> { waitedForMonths++; web.scrollBy(0, 2000); handler.postDelayed(this, 700) }
                                    else -> handler.postDelayed(this, 700)
                                }
                            }
                        }
                    }
                    // Never attached to the screen: give it a real, tall viewport so SteamDB lays the
                    // page out and loads the sections (like the monthly table) that wait to be in view.
                    web.measure(
                        android.view.View.MeasureSpec.makeMeasureSpec(1280, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(6000, android.view.View.MeasureSpec.EXACTLY),
                    )
                    web.layout(0, 0, 1280, 6000)
                    web.loadUrl(SteamDb.steamDbUrl(appId))
                    handler.postDelayed(poll, 1500)
                    cont.invokeOnCancellation { handler.post { finish(null) } }
                }
            }
        } ?: return null
        return runCatching {
            // evaluateJavascript returns the string JSON-encoded.
            val json = Net.json.parseToJsonElement(Net.json.parseToJsonElement(raw).jsonPrimitive.content).jsonObject
            fun int(k: String) = json[k]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            PlayerStats(
                appId = appId,
                name = json["name"]?.jsonPrimitive?.contentOrNull,
                header = null,
                now = int("now"),
                peak24h = int("peak24"),
                allTimePeak = int("allTime"),
                months = json["months"]?.jsonArray.orEmpty().map { m ->
                    val o = m.jsonObject
                    MonthStat(
                        month = o["month"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        avg = 0f,
                        peak = o["peak"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                        gain = o["gain"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "-" },
                    )
                },
            )
        }.getOrNull()?.also { cache[appId] = System.currentTimeMillis() to it }
    }
}
