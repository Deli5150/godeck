package com.godeck.launcher.data.community

import android.text.Html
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
    /** Subreddits: only posts whose flair contains this (blank = every image post). */
    val flair: String = "art",
) {
    val label: String get() = when (type) {
        SourceType.Subreddit -> "r/$value"
        SourceType.Steam -> "Steam Community ($value)"
        SourceType.Web -> value.removePrefix("https://").removePrefix("http://").take(48)
    }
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
        return runCatching {
            val res = api("/subreddits/search?q=${Net.enc(name)}&limit=5")
            res["data"]!!.jsonObject["children"]!!.jsonArray
                .map { it.jsonObject["data"]!!.jsonObject }
                .maxByOrNull { it["subscribers"]?.jsonPrimitive?.longOrNull ?: 0 }
                ?.get("display_name")?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: guess
    }

    fun artwork(sub: String, flair: String, cursor: String?): ArtPage = try {
        listing(sub, flair, cursor)
    } catch (e: HttpError) {
        // Blocked or rate-limited: the RSS feed is served separately and often still works.
        if (cursor == null) rss(sub, flair) else throw e
    }

    private fun listing(sub: String, flair: String, cursor: String?): ArtPage {
        val after = cursor?.let { "&after=$it" }.orEmpty()
        val res = api("/r/$sub/top?t=year&limit=100$after")
        val data = res["data"]!!.jsonObject
        val posts = data["children"]!!.jsonArray.map { it.jsonObject["data"]!!.jsonObject }
        val wanted = flair.trim().lowercase()
        val items = posts.filter { p ->
            wanted.isEmpty() || p["link_flair_text"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase().contains(wanted)
        }.flatMap { postItems(it, sub) }
        return ArtPage(items, data["after"]?.jsonPrimitive?.contentOrNull)
    }

    private fun postItems(p: JsonObject, sub: String): List<ArtItem> {
        fun s(k: String) = p[k]?.jsonPrimitive?.contentOrNull
        val id = s("id") ?: return emptyList()
        val title = s("title").orEmpty()
        val author = s("author")?.let { "u/$it" }
        val link = s("permalink")?.let { "https://www.reddit.com$it" }
        fun item(suffix: String, url: String, thumb: String, kind: ArtKind) =
            ArtItem("reddit:$id$suffix", url, thumb, kind, title, author, link, "r/$sub")

        val preview = p["preview"]?.jsonObject?.get("images")?.jsonArray?.firstOrNull()?.jsonObject
        fun thumbOf(img: JsonObject?): String? {
            val res = img?.get("resolutions")?.jsonArray?.map { it.jsonObject }.orEmpty()
            return (res.firstOrNull { (it["width"]?.jsonPrimitive?.longOrNull ?: 0) >= 600 } ?: res.lastOrNull())
                ?.get("url")?.jsonPrimitive?.contentOrNull
                ?: img?.get("source")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
        }
        val thumb = thumbOf(preview)

        // Video post.
        val video = p["secure_media"]?.jsonObject?.get("reddit_video")?.jsonObject
            ?.get("fallback_url")?.jsonPrimitive?.contentOrNull
        if (p["is_video"]?.jsonPrimitive?.booleanOrNull == true && video != null) {
            return listOf(item("", video, thumb ?: return emptyList(), ArtKind.Video))
        }
        // Gallery: every image.
        val meta = p["media_metadata"] as? JsonObject
        if (p["is_gallery"]?.jsonPrimitive?.booleanOrNull == true && meta != null) {
            return meta.entries.mapNotNull { (key, v) ->
                val o = v.jsonObject
                val full = o["s"]?.jsonObject?.let { it["u"] ?: it["gif"] }?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val small = o["p"]?.jsonArray?.map { it.jsonObject }
                    ?.let { list -> list.firstOrNull { (it["x"]?.jsonPrimitive?.longOrNull ?: 0) >= 600 } ?: list.lastOrNull() }
                    ?.get("u")?.jsonPrimitive?.contentOrNull ?: full
                val kind = if (o["e"]?.jsonPrimitive?.contentOrNull == "AnimatedImage") ArtKind.Gif else ArtKind.Image
                item(":$key", full, small, kind)
            }
        }
        // Single image or GIF.
        val url = s("url_overridden_by_dest") ?: s("url") ?: return emptyList()
        val lower = url.lowercase().substringBefore('?')
        return when {
            lower.endsWith(".gif") -> {
                // Reddit serves GIFs much lighter as MP4; prefer that for playback.
                val mp4 = preview?.get("variants")?.jsonObject?.get("mp4")?.jsonObject
                    ?.get("source")?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                listOf(item("", mp4 ?: url, thumb ?: url, if (mp4 != null) ArtKind.Video else ArtKind.Gif))
            }
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ||
                s("post_hint") == "image" -> listOf(item("", url, thumb ?: url, ArtKind.Image))
            else -> emptyList()
        }
    }

    private fun rss(sub: String, flair: String): ArtPage {
        val q = if (flair.isBlank()) "" else "search.rss?q=${Net.enc("flair:\"$flair\"")}&restrict_sr=on&sort=top&t=year&"
        val xml = Net.get("https://www.reddit.com/r/$sub/${q.ifEmpty { "top/.rss?t=year&" }}limit=100", UA)
        return ArtPage(WebArt.parseFeed(xml, "r/$sub"), null)
    }

    companion object {
        const val UA = "android:com.godeck.launcher:v0.1 (community artwork browser)"
        fun subredditUrl(sub: String) = "https://www.reddit.com/r/$sub"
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
