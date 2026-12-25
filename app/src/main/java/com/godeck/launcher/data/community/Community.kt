package com.godeck.launcher.data.community

import android.text.Html
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

// ====================================================================== models

/** Store-page details for an installed game, scraped from Google Play. */
@Serializable
data class PlayInfo(
    val title: String = "",
    val summary: String = "",
    val description: String = "",
    val developer: String = "",
    val email: String? = null,
    val website: String? = null,
    val privacyPolicy: String? = null,
    val released: String? = null,
    val updatedEpochSec: Long = 0,
    val version: String? = null,
    val whatsNew: String? = null,
    val installs: String? = null,
    val score: Double? = null,
    val genre: String? = null,
    val contentRating: String? = null,
    val inAppPurchases: String? = null,
    val containsAds: Boolean = false,
    val fetchedAt: Long = 0,
)

/** One "What's new" entry; GoDeck keeps every version it has seen, building an update history. */
@Serializable
data class UpdateNote(val version: String, val notes: String, val dateEpochSec: Long)

enum class SourceType(val label: String, val hint: String) {
    Subreddit("Subreddit", "Subreddit name, e.g. ZenlessZoneZero"),
    Steam("Steam Community", "Steam app ID, e.g. 4162040"),
    Web("Web page or RSS feed", "Full URL of a page or feed with images"),
}

/** Where community artwork for a game comes from. Editable per game. */
@Serializable
data class ArtSource(
    val type: SourceType,
    val value: String,
    val enabled: Boolean = true,
    /** Subreddits: comma-separated flair keywords to keep (blank = every image post). */
    val flair: String = DEFAULT_FLAIRS,
) {
    val label: String get() = when (type) {
        SourceType.Subreddit -> "r/$value"
        SourceType.Steam -> "Steam Community ($value)"
        SourceType.Web -> value.removePrefix("https://").removePrefix("http://").take(48)
    }
}

/** Flairs subreddits commonly use for artwork posts. */
const val DEFAULT_FLAIRS = "art, fan art, fanart, artwork, oc, non-oc, official art, official media"

/** True when a post's flair matches any keyword (whole words / phrases, case-insensitive). */
internal fun flairMatches(flairText: String?, keywords: String): Boolean {
    // "art" was the old default; treat it as the fuller default list.
    val kw = (if (keywords.trim().equals("art", true)) DEFAULT_FLAIRS else keywords)
        .split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    if (kw.isEmpty()) return true
    val f = flairText.orEmpty().lowercase().trim()
    if (f.isEmpty()) return false
    val tokens = f.split(Regex("[^a-z0-9-]+")).filter { it.isNotEmpty() }.toSet()
    return kw.any { k -> f == k || k in tokens || (' ' in k && k in f) }
}

enum class ArtKind { Image, Gif, Video }

data class ArtItem(
    val id: String,
    val url: String,
    val thumbUrl: String,
    val kind: ArtKind,
    val title: String,
    val author: String?,
    /** Page to open for the original post. */
    val permalink: String?,
    val source: String,
)

/** A page of results plus the cursor for the next one (null when exhausted). */
data class ArtPage(val items: List<ArtItem>, val next: String?)

// ====================================================================== networking

/** Browser user agent for image downloads (some CDNs refuse unknown clients). */
const val BROWSER_UA_PUBLIC = Net.BROWSER_UA

internal object Net {
    const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun get(url: String, ua: String = BROWSER_UA, headers: Map<String, String> = emptyMap()): String {
        val b = Request.Builder().url(url).header("User-Agent", ua)
        headers.forEach { (k, v) -> b.header(k, v) }
        return http.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw HttpError(r.code)
            r.body?.string().orEmpty()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

class HttpError(val code: Int) : Exception("HTTP $code")

internal fun htmlToText(s: String): String =
    Html.fromHtml(s.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY).toString().trim()

private fun JsonElement?.at(vararg path: Int): JsonElement? {
    var x: JsonElement? = this
    for (p in path) {
        val arr = x as? JsonArray ?: return null
        x = arr.getOrNull(p) ?: return null
        if (x is JsonNull) return null
    }
    return x
}

private fun JsonElement?.str(vararg path: Int): String? = (at(*path) as? JsonPrimitive)?.contentOrNull

// ====================================================================== Google Play

object PlayStore {
    fun pageUrl(pkg: String) = "https://play.google.com/store/apps/details?id=$pkg"

    /** Details from the public store page (the same data block the page renders from). */
    fun fetch(pkg: String): PlayInfo? {
        val html = try {
            Net.get("${pageUrl(pkg)}&hl=en_US&gl=US")
        } catch (e: HttpError) {
            if (e.code == 404) return null else throw e
        }
        val m = Regex(
            """AF_initDataCallback\(\{key: 'ds:5', hash: '[^']*', data:(.*?), sideChannel: \{\}\}\);</script>""",
            RegexOption.DOT_MATCHES_ALL,
        ).find(html) ?: return null
        val a = Net.json.parseToJsonElement(m.groupValues[1]).at(1, 2) ?: return null
        return PlayInfo(
            title = a.str(0, 0).orEmpty(),
            summary = a.str(73, 0, 1)?.let(::htmlToText).orEmpty(),
            description = a.str(72, 0, 1)?.let(::htmlToText).orEmpty(),
            developer = a.str(68, 0).orEmpty(),
            email = a.str(69, 1, 0),
            website = a.str(69, 0, 5, 2),
            privacyPolicy = a.str(99, 0, 5, 2),
            released = a.str(10, 0),
            updatedEpochSec = (a.at(145, 0, 1, 0) as? JsonPrimitive)?.longOrNull ?: 0,
            version = a.str(140, 0, 0, 0),
            whatsNew = a.str(144, 1, 1)?.let(::htmlToText),
            installs = a.str(13, 0),
            score = a.str(51, 0, 1)?.toDoubleOrNull(),
            genre = a.str(79, 0, 0, 0),
            contentRating = a.str(9, 0),
            inAppPurchases = a.str(19, 0),
            containsAds = a.at(48) != null,
            fetchedAt = System.currentTimeMillis(),
        )
    }
}

// ====================================================================== Steam

object SteamCommunity {
    fun hubUrl(appId: String) = "https://steamcommunity.com/app/$appId"

    /** Best Steam match for a game name, or null if it isn't on Steam. */
    fun findAppId(name: String): String? {
        val body = Net.get("https://store.steampowered.com/api/storesearch/?term=${Net.enc(name)}&cc=us&l=en")
        val items = Net.json.parseToJsonElement(body).jsonObject["items"]?.jsonArray ?: return null
        val want = normalize(name)
        return items.map { it.jsonObject }
            .firstOrNull { normalize(it["name"]?.jsonPrimitive?.contentOrNull.orEmpty()) == want }
            ?.get("id")?.jsonPrimitive?.contentOrNull
    }

    private val idRx = Regex("""filedetails/\?id=(\d+)""")
    private val imgRx = Regex("""class="apphub_CardContentPreviewImage" src="(https://images\.steamusercontent\.com/ugc/[^"?]+)""")
    private val authorRx = Regex("""apphub_CardContentAuthorName[^>]*><a[^>]*>([^<]*)</a>""")

    /** Top-rated community artwork, 20 per page. [cursor] is the page number. */
    fun artwork(appId: String, cursor: String?): ArtPage {
        val page = cursor?.toIntOrNull() ?: 1
        val html = Net.get(
            "https://steamcommunity.com/app/$appId/homecontent/?l=english&appHubSubSection=4" +
                "&browsefilter=toprated&p=$page&numperpage=20",
        )
        // One chunk per artwork card.
        val items = html.split("class=\"apphub_Card modalContentLink").drop(1).mapNotNull { c ->
            val id = idRx.find(c)?.groupValues?.get(1) ?: return@mapNotNull null
            val img = imgRx.find(c)?.groupValues?.get(1) ?: return@mapNotNull null
            val author = authorRx.find(c)?.groupValues?.get(1)
            ArtItem(
                id = "steam:$id",
                url = "$img?imw=1920&ima=fit&impolicy=Letterbox&letterbox=false",
                thumbUrl = "$img?imw=640&ima=fit&impolicy=Letterbox&letterbox=false",
                kind = ArtKind.Image,
                title = "Steam Community artwork",
                author = author?.trim()?.ifBlank { null },
                permalink = "https://steamcommunity.com/sharedfiles/filedetails/?id=$id",
                source = "Steam Community",
            )
        }.distinctBy { it.id }.toList()
        return ArtPage(items, if (items.size >= 20) (page + 1).toString() else null)
    }
}

internal fun normalize(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

// ====================================================================== Reddit

/**
 * Subreddit art. Tries Reddit's public JSON first (works from most home connections), then the
 * official API with an optional user-supplied "installed app" client ID, then the RSS feed.
 */
class Reddit(private val clientId: () -> String) {
    private var token: String? = null
    private var tokenExpires = 0L
    private val deviceId = java.util.UUID.randomUUID().toString()

    private fun oauthToken(): String? {
        val id = clientId().trim().ifBlank { return null }
        if (token != null && System.currentTimeMillis() < tokenExpires) return token
        val req = Request.Builder()
            .url("https://www.reddit.com/api/v1/access_token")
            .header("User-Agent", UA)
            .header("Authorization", okhttp3.Credentials.basic(id, ""))
            .post(
                FormBody.Builder()
                    .add("grant_type", "https://oauth.reddit.com/grants/installed_client")
                    .add("device_id", deviceId)
                    .build(),
            ).build()
        val body = Net.http.newCall(req).execute().use { r -> if (!r.isSuccessful) throw HttpError(r.code); r.body?.string().orEmpty() }
        val o = Net.json.parseToJsonElement(body).jsonObject
        token = o["access_token"]?.jsonPrimitive?.contentOrNull
        tokenExpires = System.currentTimeMillis() + ((o["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600) - 60) * 1000
        return token
    }

    /** GET a Reddit JSON path (e.g. "/r/foo/top"), via the API when a client ID is set. */
    private fun api(path: String): JsonObject {
        val sep = if ('?' in path) '&' else '?'
        val t = runCatching { oauthToken() }.getOrNull()
        val body = if (t != null) {
            Net.get("https://oauth.reddit.com$path${sep}raw_json=1", UA, mapOf("Authorization" to "Bearer $t"))
        } else {
            val (p, q) = path.split('?', limit = 2).let { it[0] to it.getOrNull(1) }
            Net.get("https://www.reddit.com$p.json" + (q?.let { "?$it&raw_json=1" } ?: "?raw_json=1"), UA)
        }
        return Net.json.parseToJsonElement(body).jsonObject
    }

    /** The most-subscribed subreddit matching a game name, or a guess from the name. */
    fun findSubreddit(name: String): String {
        val guess = name.replace(Regex("[^A-Za-z0-9]"), "")
        // Reddit's own search first (works with an app ID or on unblocked networks)…
        runCatching {
            val res = api("/subreddits/search?q=${Net.enc(name)}&limit=10&include_over_18=false")
            res["data"]!!.jsonObject["children"]!!.jsonArray
                .map { it.jsonObject["data"]!!.jsonObject }
                .filter { it["over18"]?.jsonPrimitive?.booleanOrNull != true }
                .maxByOrNull { it["subscribers"]?.jsonPrimitive?.longOrNull ?: 0 }
                ?.get("display_name")?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.let { return it }
        // …then the Arctic Shift archive, which isn't blocked. Adult subreddits are skipped.
        return listOf(guess, name.substringBefore(' ').replace(Regex("[^A-Za-z0-9]"), ""))
            .filter { it.length >= 3 }.distinct()
            .firstNotNullOfOrNull { prefix -> runCatching { ArcticShift.bestSubreddit(prefix) }.getOrNull() }
            ?: guess
    }

    /**
     * Without an app ID, artwork comes from the Arctic Shift archive (a public mirror of Reddit
     * posts, updated within minutes) because Reddit blocks anonymous requests on many networks.
     * Reddit's own JSON and RSS are fallbacks. Cursors are prefixed with the source that issued them.
     */
    fun artwork(sub: String, flair: String, cursor: String?): ArtPage {
        val viaApi = clientId().isNotBlank()
        when {
            cursor?.startsWith("rd:") == true -> return listing(sub, flair, cursor.removePrefix("rd:"))
            cursor?.startsWith("as:") == true -> return ArcticShift.posts(sub, cursor.removePrefix("as:")) { postItems(it, sub, flair) }
            cursor?.startsWith("wb:") == true || cursor?.startsWith("rl:") == true -> return website(sub, flair, cursor)
        }
        if (viaApi) runCatching { return listing(sub, flair, null) }
        runCatching { return ArcticShift.posts(sub, null) { postItems(it, sub, flair) } }
            .onFailure { Log.w(TAG, "archive failed for r/$sub: $it") }
        // The archive is down or busy: read Reddit's website itself.
        var captcha: RedditCaptchaException? = null
        try {
            return website(sub, flair, null)
        } catch (e: RedditCaptchaException) {
            captcha = e
        } catch (e: Exception) {
            Log.w(TAG, "website failed for r/$sub: $e")
        }
        return try {
            listing(sub, flair, null)
        } catch (e: Exception) {
            runCatching { rss(sub, flair) }.getOrElse { throw captcha ?: e }
        }
    }

    /** Reads the subreddit from Reddit's website (see [RedditWeb]). */
    private fun website(sub: String, flair: String, cursor: String?): ArtPage {
        val (posts, more) = RedditWeb.page(sub, cursor)
        return ArtPage(posts.flatMap { RedditWeb.items(it, sub, flair) }, more)
    }

    private fun listing(sub: String, flair: String, cursor: String?): ArtPage {
        val after = cursor?.let { "&after=$it" }.orEmpty()
        val res = api("/r/$sub/top?t=year&limit=100$after")
        val data = res["data"]!!.jsonObject
        val posts = data["children"]!!.jsonArray.map { it.jsonObject["data"]!!.jsonObject }
        val items = posts.flatMap { postItems(it, sub, flair) }
        return ArtPage(items, data["after"]?.jsonPrimitive?.contentOrNull?.let { "rd:$it" })
    }

    internal fun postItems(p: JsonObject, sub: String, flair: String): List<ArtItem> {
        fun s(k: String) = (p[k] as? JsonPrimitive)?.contentOrNull
        fun o(e: JsonElement?, k: String) = (e as? JsonObject)?.get(k) as? JsonObject
        fun a(e: JsonElement?, k: String) = (e as? JsonObject)?.get(k) as? JsonArray
        fun str(e: JsonElement?, k: String) = ((e as? JsonObject)?.get(k) as? JsonPrimitive)?.contentOrNull?.replace("&amp;", "&")
        fun num(e: JsonElement?, k: String) = ((e as? JsonObject)?.get(k) as? JsonPrimitive)?.longOrNull ?: 0
        fun flag(k: String) = (p[k] as? JsonPrimitive)?.booleanOrNull == true

        if (!flairMatches(s("link_flair_text"), flair)) return emptyList()
        if (flag("over_18")) return emptyList()
        val id = s("id") ?: return emptyList()
        val title = s("title").orEmpty()
        val author = s("author")?.let { "u/$it" }
        val link = s("permalink")?.let { "https://www.reddit.com$it" }
        fun item(suffix: String, url: String, thumb: String, kind: ArtKind) =
            ArtItem("reddit:$id$suffix", url, thumb, kind, title, author, link, "r/$sub")

        val preview = a(p["preview"], "images")?.firstOrNull() as? JsonObject
        fun thumbOf(img: JsonObject?): String? {
            val res = a(img, "resolutions")?.mapNotNull { it as? JsonObject }.orEmpty()
            return (res.firstOrNull { num(it, "width") >= 600 } ?: res.lastOrNull())?.let { str(it, "url") }
                ?: str(o(img, "source"), "url")
        }
        val thumb = thumbOf(preview)

        // Video post.
        val video = str(o(o(p, "secure_media") ?: o(p, "media"), "reddit_video"), "fallback_url")
        if (flag("is_video") && video != null) {
            return listOf(item("", video, thumb ?: return emptyList(), ArtKind.Video))
        }
        // Gallery: every image.
        val meta = p["media_metadata"] as? JsonObject
        if (flag("is_gallery") && meta != null) {
            return meta.entries.mapNotNull { (key, v) ->
                val src = o(v, "s")
                val full = str(src, "u") ?: str(src, "gif") ?: return@mapNotNull null
                val previews = a(v, "p")?.mapNotNull { it as? JsonObject }.orEmpty()
                val small = (previews.firstOrNull { num(it, "x") >= 600 } ?: previews.lastOrNull())?.let { str(it, "u") } ?: full
                val kind = if (str(v, "e") == "AnimatedImage") ArtKind.Gif else ArtKind.Image
                item(":$key", full, small, kind)
            }
        }
        // Single image or GIF.
        val url = (s("url_overridden_by_dest") ?: s("url"))?.replace("&amp;", "&") ?: return emptyList()
        val lower = url.lowercase().substringBefore('?')
        return when {
            lower.endsWith(".gif") -> {
                // Reddit serves GIFs much lighter as MP4; prefer that for playback.
                val mp4 = str(o(o(o(preview, "variants"), "mp4"), "source"), "url")
                listOf(item("", mp4 ?: url, thumb ?: url, if (mp4 != null) ArtKind.Video else ArtKind.Gif))
            }
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ||
                s("post_hint") == "image" -> listOf(item("", url, thumb ?: url, ArtKind.Image))
            else -> emptyList()
        }
    }

    /** Last resort: the subreddit's top posts feed (feeds carry no flair, so it isn't filtered). */
    private fun rss(sub: String, @Suppress("UNUSED_PARAMETER") flair: String): ArtPage {
        val xml = Net.get("https://www.reddit.com/r/$sub/top/.rss?t=month&limit=100", UA)
        return ArtPage(WebArt.parseFeed(xml, "r/$sub"), null)
    }

    companion object {
        private const val TAG = "GoDeckReddit"
        const val UA = "android:com.godeck.launcher:v0.1 (community artwork browser)"
        fun subredditUrl(sub: String) = "https://www.reddit.com/r/$sub"
    }
}

// ====================================================================== Arctic Shift

/**
 * Arctic Shift (arctic-shift.photon-reddit.com): a free public archive of Reddit posts that
 * mirrors new posts within minutes and needs no sign-in. Used when Reddit blocks GoDeck.
 */
object ArcticShift {
    private const val BASE = "https://arctic-shift.photon-reddit.com/api"
    private const val UA = "GoDeck/0.1 (Android launcher; community artwork browser)"

    /** Newest posts first; [before] is the creation time (epoch seconds) of the last post seen. */
    fun posts(sub: String, before: String?, toItems: (JsonObject) -> List<ArtItem>): ArtPage {
        val url = "$BASE/posts/search?subreddit=${Net.enc(sub)}&limit=100" + (before?.let { "&before=$it" }.orEmpty())
        // A short wait: when the archive is struggling, Reddit's website is the quicker route.
        val body = Net.http.newBuilder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
            .newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute()
            .use { r -> if (!r.isSuccessful) throw HttpError(r.code); r.body?.string().orEmpty() }
        val root = Net.json.parseToJsonElement(body).jsonObject
        val posts = (root["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?: throw HttpError(503) // {"data":null,"error":"Timeout…"} when the archive is busy
        val items = posts.flatMap(toItems)
        val oldest = posts.mapNotNull { (it["created_utc"] as? JsonPrimitive)?.longOrNull }.minOrNull()
        return ArtPage(items, if (posts.size >= 100 && oldest != null) "as:$oldest" else null)
    }

    /** The most-subscribed non-adult subreddit whose name starts with [prefix]. */
    fun bestSubreddit(prefix: String): String? {
        val root = Net.json.parseToJsonElement(
            Net.get("$BASE/subreddits/search?subreddit_prefix=${Net.enc(prefix)}&limit=10", UA),
        ).jsonObject
        return (root["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }
            ?.filter { (it["over18"] as? JsonPrimitive)?.booleanOrNull != true }
            ?.maxByOrNull { (it["subscribers"] as? JsonPrimitive)?.longOrNull ?: 0 }
            ?.let { (it["display_name"] as? JsonPrimitive)?.contentOrNull }
    }
}

// ====================================================================== source search

/** One result when searching for a source to add (a Steam game or a subreddit). */
data class SourceMatch(val value: String, val title: String, val subtitle: String, val image: String?)

object SourceSearch {
    /** Steam store matches for a game name (up to 10), with their app IDs. */
    fun steam(query: String): List<SourceMatch> {
        if (query.isBlank()) return emptyList()
        val body = Net.get("https://store.steampowered.com/api/storesearch/?term=${Net.enc(query.trim())}&cc=us&l=en")
        val items = (Net.json.parseToJsonElement(body).jsonObject["items"] as? JsonArray).orEmpty()
        return items.mapNotNull { it as? JsonObject }.mapNotNull { o ->
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val name = (o["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            SourceMatch(id, name, "Steam app $id", (o["tiny_image"] as? JsonPrimitive)?.contentOrNull)
        }
    }

    /** Subreddits whose name starts with the query (spaces ignored), largest first, adult ones excluded. */
    fun subreddits(query: String): List<SourceMatch> {
        val prefix = query.trim().removePrefix("r/").replace(Regex("[^A-Za-z0-9_]"), "")
        if (prefix.length < 2) return emptyList()
        // The archive allows at most ~15 results and occasionally asks to "slow down": retry once.
        val url = "https://arctic-shift.photon-reddit.com/api/subreddits/search?subreddit_prefix=${Net.enc(prefix)}&limit=15"
        val ua = "GoDeck/0.1 (Android launcher; community artwork browser)"
        val body = runCatching { Net.get(url, ua) }.getOrElse { Thread.sleep(1000); Net.get(url, ua) }
        val subs = (Net.json.parseToJsonElement(body).jsonObject["data"] as? JsonArray).orEmpty()
        return subs.mapNotNull { it as? JsonObject }
            .filter { (it["over18"] as? JsonPrimitive)?.booleanOrNull != true }
            .mapNotNull { o ->
                val name = (o["display_name"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val members = (o["subscribers"] as? JsonPrimitive)?.longOrNull ?: 0
                val desc = (o["public_description"] as? JsonPrimitive)?.contentOrNull.orEmpty().replace('\n', ' ').trim()
                val icon = ((o["community_icon"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null }
                    ?: (o["icon_img"] as? JsonPrimitive)?.contentOrNull?.ifBlank { null })?.replace("&amp;", "&")
                SourceMatch(name, "r/$name", listOf(compactCount(members) + " members", desc).filter { it.isNotBlank() }.joinToString(" · "), icon)
            }
    }

    private fun compactCount(n: Long) = when {
        n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
        n >= 1_000 -> "${n / 1_000}K"
        else -> n.toString()
    }
}

// ====================================================================== Web pages / feeds

object WebArt {
    private val imgUrl = Regex("""https?://[^\s"'<>()]+?\.(?:jpe?g|png|gif|webp)(?:\?[^\s"'<>()]*)?""", RegexOption.IGNORE_CASE)

    fun fetch(url: String): ArtPage {
        val body = Net.get(url)
        val label = url.removePrefix("https://").removePrefix("http://").substringBefore('/')
        val items = if (body.trimStart().startsWith("<?xml") || "<rss" in body || "<feed" in body) parseFeed(body, label)
        else imageUrls(body).map { item(it, label, null, null) }
        return ArtPage(items, null)
    }

    /** RSS / Atom: one item per entry image, keeping the entry's title, author and link. */
    fun parseFeed(xml: String, label: String): List<ArtItem> {
        val entries = Regex("<(entry|item)\\b.*?</\\1>", RegexOption.DOT_MATCHES_ALL).findAll(xml).map { it.value }.toList()
        return entries.flatMap { e ->
            val title = Regex("<title[^>]*>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(e)?.groupValues?.get(1)?.let(::htmlToText).orEmpty()
            val author = Regex("<(?:name|author|dc:creator)[^>]*>(.*?)</", RegexOption.DOT_MATCHES_ALL).find(e)?.groupValues?.get(1)?.let(::htmlToText)
            val link = Regex("<link[^>]*href=\"([^\"]+)\"").find(e)?.groupValues?.get(1)
                ?: Regex("<link>(.*?)</link>").find(e)?.groupValues?.get(1)
            imageUrls(htmlToText(e).let { e + " " + it }).take(4).map { item(it, label, title, author, link) }
        }.distinctBy { it.url }
    }

    private fun imageUrls(text: String): List<String> =
        imgUrl.findAll(text.replace("&amp;", "&")).map { it.value }
            .filterNot { it.contains("icon", true) || it.contains("logo", true) || it.contains("avatar", true) || it.contains("emoji", true) }
            .distinct().toList()

    private fun item(url: String, label: String, title: String?, author: String?, link: String? = null) = ArtItem(
        id = "web:${url.hashCode()}",
        url = url,
        thumbUrl = url,
        kind = if (url.lowercase().substringBefore('?').endsWith(".gif")) ArtKind.Gif else ArtKind.Image,
        title = title?.ifBlank { null } ?: label,
        author = author,
        permalink = link ?: url,
        source = label,
    )
}
