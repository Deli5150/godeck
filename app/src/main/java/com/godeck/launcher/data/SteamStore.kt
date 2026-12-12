package com.godeck.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A game on the Steam Store. */
data class SteamStoreGame(val appId: Long, val name: String, val releaseDate: Long?)

/** One official Steam picture, as a full-size and a thumbnail link. */
data class SteamArt(val id: String, val url: String, val thumb: String)

class SteamStoreException(message: String) : IOException(message)

@Serializable private data class SearchResp(val items: List<SearchItem> = emptyList())
@Serializable private data class SearchItem(val type: String = "", val name: String = "", val id: Long = 0)

@Serializable private data class ItemsResp(val response: ItemsBody = ItemsBody())
@Serializable private data class ItemsBody(val store_items: List<StoreItem> = emptyList())
@Serializable private data class StoreItem(
    val id: Long = 0,
    val success: Int = 0,
    val name: String = "",
    val assets: Map<String, kotlinx.serialization.json.JsonElement>? = null,
    val release: Release? = null,
    val screenshots: Screens? = null,
)
@Serializable private data class Release(val steam_release_date: Long? = null, val original_steam_release_date: Long? = null)
@Serializable private data class Screens(val all_ages_screenshots: List<Shot> = emptyList())
@Serializable private data class Shot(val filename: String = "")

/**
 * Official artwork from the Steam Store: the same library capsules, heroes, logos and headers
 * Steam itself shows. Uses Steam's public store endpoints, so no account or key is needed.
 * Only games sold on Steam have artwork here.
 */
class SteamStore {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun search(term: String): List<SteamStoreGame> {
        if (term.isBlank()) return emptyList()
        val url = SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("term", term)
            .addQueryParameter("l", "english")
            .addQueryParameter("cc", "US")
            .build()
        val found = json.decodeFromString<SearchResp>(get(url.toString())).items
            .filter { it.type == "app" && !it.name.contains("soundtrack", ignoreCase = true) }
        if (found.isEmpty()) return emptyList()
        // Search results carry no dates; one store lookup adds them for the years on the chips.
        val dates = runCatching { items(found.map { it.id }, assets = false).associate { it.id to it.releaseDate() } }
            .getOrDefault(emptyMap())
        return found.map { SteamStoreGame(it.id, it.name, dates[it.id]) }
    }

    /** The store entry for a Steam app id, or null if the store doesn't have it. */
    suspend fun game(appId: Long): SteamStoreGame? =
        items(listOf(appId), assets = false).firstOrNull()?.let { SteamStoreGame(it.id, it.name, it.releaseDate()) }

    /** Every official picture of [type] for [appId], best first. */
    suspend fun art(appId: Long, type: ArtType): List<SteamArt> {
        if (type == ArtType.Logo) return logos(appId)
        val item = items(listOf(appId), assets = true).firstOrNull() ?: return emptyList()
        val a = item.assets.orEmpty().mapValues { (it.value as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty() }
        val format = a["asset_url_format"].orEmpty()
        fun asset(key: String): String? = a[key]?.takeIf { it.isNotBlank() && format.isNotBlank() }
            ?.let { CDN + format.replace("\${FILENAME}", it) }
        fun pick(id: String, big: String, small: String = big) =
            (asset(big) ?: asset(small))?.let { SteamArt(id, it, asset(small) ?: it) }
        val shots = item.screenshots?.all_ages_screenshots.orEmpty().filter { it.filename.isNotBlank() }.map { s ->
            val full = CDN + s.filename
            // Screenshots come in sizes named before the extension, e.g. ss_x.600x338.jpg.
            val thumb = full.replace(Regex("\\.jpg(\\?|$)"), ".600x338.jpg$1")
            SteamArt("shot:${s.filename.substringAfterLast('/').substringBefore('?')}", full, thumb)
        }
        return when (type) {
            ArtType.Capsule -> listOfNotNull(pick("library", "library_capsule_2x", "library_capsule"))
            ArtType.Wide -> listOfNotNull(
                pick("header", "header_2x", "header"),
                pick("main", "main_capsule_2x", "main_capsule"),
                pick("herocap", "hero_capsule_2x", "hero_capsule"),
            ) + shots
            ArtType.Hero -> listOfNotNull(
                pick("hero", "library_hero_2x", "library_hero"),
                pick("bg", "raw_page_background").takeIf { a["raw_page_background"] != null },
            ) + shots
            ArtType.Logo -> emptyList()
        }
    }

    /** The library logo lives at a fixed path; keep the sizes that exist. */
    private suspend fun logos(appId: Long): List<SteamArt> = coroutineScope {
        listOf("logo_2x.png", "logo.png").map { name ->
            async(Dispatchers.IO) {
                val url = "${CDN}steam/apps/$appId/$name"
                val ok = runCatching {
                    http.newCall(Request.Builder().url(url).head().build()).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (ok) SteamArt("logo:$name", url, url) else null
            }
        }.awaitAll().filterNotNull().take(1)
    }

    private fun StoreItem.releaseDate(): Long? = release?.steam_release_date ?: release?.original_steam_release_date

    private suspend fun items(ids: List<Long>, assets: Boolean): List<StoreItem> {
        val req = buildString {
            append("{\"ids\":[")
            append(ids.joinToString(",") { "{\"appid\":$it}" })
            append("],\"context\":{\"language\":\"english\",\"country_code\":\"US\"},\"data_request\":{\"include_release\":true")
            if (assets) append(",\"include_assets\":true,\"include_screenshots\":true")
            append("}}")
        }
        val url = ITEMS.toHttpUrl().newBuilder().addQueryParameter("input_json", req).build()
        return json.decodeFromString<ItemsResp>(get(url.toString())).response.store_items.filter { it.success == 1 }
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", "GoDeck/0.1 (Android launcher)").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw SteamStoreException("Steam Store error ${resp.code}")
            resp.body?.string().orEmpty()
        }
    }

    companion object {
        private const val SEARCH = "https://store.steampowered.com/api/storesearch/"
        private const val ITEMS = "https://api.steampowered.com/IStoreBrowseService/GetItems/v1/"
        private const val CDN = "https://shared.fastly.steamstatic.com/store_item_assets/"
    }
}
