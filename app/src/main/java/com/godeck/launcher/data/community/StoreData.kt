package com.godeck.launcher.data.community

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Store details for a game imported from GameNative or DroidDeck: the same Steam (or GOG) data
 * those apps show on their own game pages.
 */
@Serializable
data class StoreInfo(
    val title: String = "",
    val summary: String = "",
    val description: String = "",
    val developers: List<String> = emptyList(),
    val publishers: List<String> = emptyList(),
    val released: String? = null,
    val genres: List<String> = emptyList(),
    /** Single-player, Controller support, Cloud saves… */
    val features: List<String> = emptyList(),
    val metacritic: Int? = null,
    val achievementsTotal: Int? = null,
    val storeUrl: String? = null,
    val website: String? = null,
    /** "Steam" or "GOG". */
    val source: String = "Steam",
    val steamAppId: String? = null,
    val fetchedAt: Long = 0,
)

/** One achievement, with the icons Steam (and GameNative / DroidDeck) show for it. */
@Serializable
data class StoreAchievement(
    val name: String,
    val description: String = "",
    val icon: String? = null,
    val iconGray: String? = null,
    val hidden: Boolean = false,
    /** Share of all players who have it, 0–100. */
    val percent: Float? = null,
)

object StoreData {
    private fun JsonObject.str(k: String) = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    private fun JsonObject.obj(k: String) = this[k]?.let { runCatching { it.jsonObject }.getOrNull() }
    private fun JsonObject.arr(k: String) = this[k]?.let { runCatching { it.jsonArray }.getOrNull() }

    /** Store HTML → readable text without the inline images Steam puts in descriptions. */
    private fun clean(html: String): String =
        htmlToText(html.replace(Regex("<img[^>]*>"), "").replace("\r", ""))
            .replace("￼", "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    fun steamInfo(appId: String): StoreInfo? {
        val body = Net.get("https://store.steampowered.com/api/appdetails?appids=$appId&l=english")
        val root = Net.json.parseToJsonElement(body).jsonObject.obj(appId) ?: return null
        if (root["success"]?.jsonPrimitive?.contentOrNull != "true") return null
        val d = root.obj("data") ?: return null
        return StoreInfo(
            title = d.str("name").orEmpty(),
            summary = clean(d.str("short_description").orEmpty()),
            description = clean(d.str("about_the_game") ?: d.str("detailed_description").orEmpty()),
            developers = d.arr("developers")?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            publishers = d.arr("publishers")?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            released = d.obj("release_date")?.str("date")?.ifBlank { null },
            genres = d.arr("genres")?.mapNotNull { it.jsonObject.str("description") }.orEmpty(),
            features = d.arr("categories")?.mapNotNull { it.jsonObject.str("description") }.orEmpty(),
            metacritic = d.obj("metacritic")?.get("score")?.jsonPrimitive?.intOrNull,
            achievementsTotal = d.obj("achievements")?.get("total")?.jsonPrimitive?.intOrNull,
            storeUrl = "https://store.steampowered.com/app/$appId",
            website = d.str("website")?.ifBlank { null },
            source = "Steam",
            steamAppId = appId,
            fetchedAt = System.currentTimeMillis(),
        )
    }

    fun gogInfo(productId: String): StoreInfo? {
        val body = Net.get("https://api.gog.com/v2/games/$productId?locale=en-US")
        val d = Net.json.parseToJsonElement(body).jsonObject
        val e = d.obj("_embedded") ?: return null
        val product = e.obj("product") ?: return null
        return StoreInfo(
            title = product.str("title").orEmpty(),
            description = clean(d.str("description").orEmpty()),
            developers = e.arr("developers")?.mapNotNull { it.jsonObject.str("name") }.orEmpty(),
            publishers = listOfNotNull(e.obj("publisher")?.str("name")),
            released = product.str("globalReleaseDate")?.take(10),
            genres = e.arr("tags")?.mapNotNull { it.jsonObject.str("name") }?.take(4).orEmpty(),
            features = e.arr("features")?.mapNotNull { it.jsonObject.str("name") }.orEmpty(),
            storeUrl = d.obj("_links")?.obj("store")?.str("href"),
            source = "GOG",
            fetchedAt = System.currentTimeMillis(),
        )
    }

    private val editions = listOf(
        "remastered", "remaster", "gameoftheyearedition", "gameoftheyear", "goty", "gotyedition", "definitiveedition",
        "completeedition", "enhancededition", "directorscut", "edition", "deluxeedition", "ultimateedition", "anniversaryedition",
    )

    /**
     * The same game on Steam, for stores with no public catalogue of their own. The names must
     * match, apart from an edition suffix ("— Remastered", "GOTY Edition"…): never a soundtrack
     * or DLC.
     */
    fun findSteamMatch(vararg names: String): String? {
        for (name in names.filter { it.isNotBlank() }.distinct()) {
            val want = normalize(name)
            if (want.isEmpty()) continue
            val body = runCatching { Net.get("https://store.steampowered.com/api/storesearch/?term=${Net.enc(name)}&cc=us&l=en") }.getOrNull() ?: continue
            val items = runCatching { Net.json.parseToJsonElement(body).jsonObject.arr("items") }.getOrNull() ?: continue
            val found = items.map { it.jsonObject }.map { (it.str("id") ?: "") to normalize(it.str("name").orEmpty()) }
            found.firstOrNull { it.second == want }?.let { return it.first }
            found.firstOrNull { (_, n) ->
                val extra = when {
                    n.startsWith(want) -> n.removePrefix(want)
                    want.startsWith(n) -> want.removePrefix(n)
                    else -> return@firstOrNull false
                }
                extra in editions
            }?.let { return it.first }
        }
        return null
    }

    /** Every achievement in a Steam game, with its icons and how many players have it. */
    fun steamAchievements(appId: String): List<StoreAchievement> {
        val body = Net.get("https://api.steampowered.com/IPlayerService/GetGameAchievements/v1/?appid=$appId&language=english")
        val list = Net.json.parseToJsonElement(body).jsonObject.obj("response")?.arr("achievements") ?: return emptyList()
        val cdn = "https://cdn.fastly.steamstatic.com/steamcommunity/public/images/apps/$appId/"
        return list.mapNotNull { el ->
            val a = el.jsonObject
            if (a.str("archived") == "true") return@mapNotNull null
            StoreAchievement(
                name = a.str("localized_name")?.ifBlank { null } ?: a.str("internal_name") ?: return@mapNotNull null,
                description = a.str("localized_desc").orEmpty(),
                icon = a.str("icon")?.ifBlank { null }?.let { cdn + it },
                iconGray = a.str("icon_gray")?.ifBlank { null }?.let { cdn + it },
                hidden = a.str("hidden") == "true",
                percent = a.str("player_percent_unlocked")?.toFloatOrNull(),
            )
        }
    }
}
