package com.godeck.launcher.data

import com.godeck.launcher.data.community.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** One achievement you unlocked, from Steam or Xbox, for the profile's "Recent achievements". */
data class RecentAchievement(
    val name: String,
    val description: String,
    val game: String,
    val icon: String?,
    /** Epoch ms. */
    val unlockedAt: Long,
    /** "Steam" or "Xbox". */
    val source: String,
    /** Gamerscore, for Xbox. */
    val points: Int? = null,
)

/** A game you played recently on a platform. */
data class PlatformGame(
    val name: String,
    val image: String?,
    val recentMinutes: Int? = null,
    val totalMinutes: Int? = null,
    val achieved: Int? = null,
    val achievementsTotal: Int? = null,
    /** A line of extra detail, like "Last played 2 days ago · 585 / 1185 G". */
    val detail: String? = null,
)

/** What a linked platform account shows on the profile. */
data class PlatformCard(
    val source: String,
    val name: String,
    val avatar: String?,
    /** Headline numbers: label to value. */
    val stats: List<Pair<String, String>>,
    val games: List<PlatformGame>,
    val achievements: List<RecentAchievement>,
    /** A line to show under the account, like why something is missing. */
    val note: String? = null,
)

class ProfileException(message: String) : Exception(message)

/**
 * Your Steam account, read from your public Steam Community pages the way a browser sees them.
 * No Web API key and no sign-in: only your profile link or name. Your profile and its game
 * details need to be public on Steam.
 */
object SteamProfile {
    private const val COMMUNITY = "https://steamcommunity.com"

    private fun page(url: String): String = try {
        get(url)
    } catch (e: Exception) {
        val code = (e as? com.godeck.launcher.data.community.HttpError)?.code
        throw ProfileException(
            when (code) {
                429 -> "Steam is busy right now. Try again in a minute."
                null -> "Couldn't reach Steam. Check your connection."
                else -> "Steam didn't answer (HTTP $code). Try again later."
            },
        )
    }

    /** Steam asks for a breather when pages come quickly: wait and ask again, twice at most. */
    /** Steam turns away requests without an Accept header (HTTP 429), so send what browsers do. */
    private val HEADERS = mapOf(
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
    )

    private fun get(url: String): String {
        var wait = 1500L
        repeat(2) {
            try { return Net.get(url, headers = HEADERS) }
            catch (e: com.godeck.launcher.data.community.HttpError) { if (e.code != 429) throw e }
            Thread.sleep(wait); wait *= 2
        }
        return Net.get(url, headers = HEADERS)
    }

    /** The profile's address: ".../profiles/<SteamID64>" or ".../id/<custom name>". */
    fun profileUrl(input: String): String {
        val t = input.trim().trimEnd('/')
        if (t.isBlank()) throw ProfileException("Enter your Steam profile link or name.")
        Regex("""/profiles/(\d{17})""").find(t)?.let { return "$COMMUNITY/profiles/${it.groupValues[1]}" }
        if (t.length == 17 && t.all { it.isDigit() }) return "$COMMUNITY/profiles/$t"
        val name = t.substringAfter("/id/", t).substringBefore('/').substringBefore('?')
        return "$COMMUNITY/id/${Net.enc(name)}"
    }

    private fun xmlTag(x: String, tag: String): String? =
        Regex("<$tag>(?:<!\\[CDATA\\[)?(.*?)(?:]]>)?</$tag>", RegexOption.DOT_MATCHES_ALL).find(x)?.groupValues?.get(1)?.trim()

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim()

    private fun hoursToMinutes(s: String?): Int? = s?.replace(",", "")?.trim()?.toDoubleOrNull()?.let { (it * 60).toInt() }

    suspend fun load(input: String): PlatformCard = withContext(Dispatchers.IO) {
        val base = profileUrl(input)
        // The profile as XML: name, avatar, privacy and most played games.
        val xml = page("$base/?xml=1")
        if (xml.contains("<error>")) throw ProfileException("Couldn't find that Steam profile. Check the link or name.")
        val id = xmlTag(xml, "steamID64") ?: throw ProfileException("Couldn't find that Steam profile. Check the link or name.")
        val name = xmlTag(xml, "steamID")?.let(::unescape) ?: "Steam"
        val avatar = xmlTag(xml, "avatarFull")
        if (xmlTag(xml, "privacyState") != "public") {
            throw ProfileException("Your Steam profile is private. Make your profile and game details public on Steam to show them here.")
        }
        val profile = "$COMMUNITY/profiles/$id"
        val html = runCatching { page("$profile/") }.onFailure { android.util.Log.w("GoDeckProfile", "Steam profile page: $it") }.getOrDefault("")

        val level = Regex("""friendPlayerLevelNum">(\d+)<""").find(html)?.groupValues?.get(1)
        val counts = Regex("""count_link_label">([^<]*)</span>\s*(?:&nbsp;)?\s*<span class="profile_count_link_total">\s*([^<]*?)\s*</span>""")
            .findAll(html).associate { it.groupValues[1].trim() to it.groupValues[2].trim() }
        val twoWeeks = Regex("""([\d.,]+) hours past 2 weeks""").find(html)?.groupValues?.get(1)

        // Recently played games, as the profile lists them.
        val recent = html.split("<div class=\"recent_game\">").drop(1).mapNotNull { block ->
            val appId = Regex("""steamcommunity\.com/app/(\d+)""").find(block)?.groupValues?.get(1) ?: return@mapNotNull null
            val gameName = Regex("""class="game_name"><a[^>]*>([^<]*)</a>""").find(block)?.groupValues?.get(1)?.let(::unescape) ?: return@mapNotNull null
            val total = Regex("""([\d.,]+) hrs on record""").find(block)?.groupValues?.get(1)
            val ach = Regex("""(\d+) / (\d+) Achievements""").find(block)?.groupValues
            Triple(appId, gameName, block) to PlatformGame(
                name = gameName,
                image = Regex("""class="game_capsule" src="([^"]+)"""").find(block)?.groupValues?.get(1)
                    ?: "https://cdn.fastly.steamstatic.com/steam/apps/$appId/capsule_184x69.jpg",
                totalMinutes = hoursToMinutes(total),
                achieved = ach?.get(1)?.toIntOrNull(),
                achievementsTotal = ach?.get(2)?.toIntOrNull(),
            )
        }
        // Two-week hours per game come from the XML's most played list.
        val twoWeekByName = Regex("<mostPlayedGame>(.*?)</mostPlayedGame>", RegexOption.DOT_MATCHES_ALL).findAll(xml).associate { m ->
            (xmlTag(m.groupValues[1], "gameName")?.let(::unescape) ?: "") to hoursToMinutes(xmlTag(m.groupValues[1], "hoursPlayed"))
        }
        val games = recent.map { (_, g) -> g.copy(recentMinutes = twoWeekByName[g.name]) }
        if (games.isEmpty() && twoWeekByName.isEmpty() && counts["Games"] == null) {
            throw ProfileException("Your Steam game details are private. Make them public on Steam to show your games here.")
        }

        // Newest unlocks from the public achievement pages of the recent games that have them.
        val achievements = coroutineScope {
            recent.filter { (it.second.achieved ?: 0) > 0 }.take(5).map { (info, _) ->
                async { runCatching { gameAchievements(profile, info.first, info.second) }.onFailure { android.util.Log.w("GoDeckProfile", "Steam achievements ${info.first}: $it") }.getOrNull().orEmpty() }
            }.awaitAll().flatten().sortedByDescending { it.unlockedAt }.take(20)
        }

        val stats = buildList {
            if (level != null) add("Steam level" to level)
            counts["Games"]?.let { add("Games owned" to it) }
            twoWeeks?.let { add("Last two weeks" to "$it hrs") }
            Regex("""<div class="value">([^<]*)</div><div class="label">Completed Games""").find(html)?.groupValues?.get(1)?.let { add("Perfect games" to it) }
        }
        PlatformCard(source = "Steam", name = name, avatar = avatar, stats = stats, games = games, achievements = achievements)
    }

    /**
     * Your unlocked achievements in one game, newest first. Steam's achievements page carries
     * its data (the game's achievement list and your unlock times) inside the page itself.
     */
    private fun gameAchievements(profile: String, appId: String, game: String): List<RecentAchievement> {
        val html = page("$profile/achievements/$appId")
        val start = html.indexOf("\"queryData\":\"").takeIf { it >= 0 } ?: return emptyList()
        // queryData is a JSON string holding JSON: read the string, then parse what it holds.
        val quoted = Net.json.parseToJsonElement(readJsonString(html, start + "\"queryData\":".length)).jsonPrimitive.content
        val queries = Net.json.parseToJsonElement(quoted).jsonObject["queries"]?.jsonArray.orEmpty().map { it.jsonObject }
        fun data(kind: String) = queries.firstOrNull { q ->
            q["queryKey"]?.jsonArray?.getOrNull(2)?.jsonPrimitive?.contentOrNull == kind
        }?.get("state")?.jsonObject?.get("data") as? JsonObject
        val unlocks = data("user_achievements")?.get("achievements") as? JsonObject ?: return emptyList()
        val schema = data("schema_v2")?.get("groups")?.jsonArray.orEmpty()
            .flatMap { (it.jsonObject["achievements"] as? kotlinx.serialization.json.JsonArray).orEmpty() }
            .map { it.jsonObject }
            .associateBy { it["internal_key"]?.jsonPrimitive?.contentOrNull }
        return unlocks.values.mapNotNull { u ->
            val o = u.jsonObject
            if (o["unlocked"]?.jsonPrimitive?.contentOrNull != "true") return@mapNotNull null
            val key = o["internal_key"]?.jsonPrimitive?.contentOrNull
            val a = schema[key] ?: return@mapNotNull null
            RecentAchievement(
                name = a["name"]?.jsonPrimitive?.contentOrNull ?: "Achievement",
                description = a["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                game = game,
                icon = a["icon_achieved"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
                    ?.let { "https://shared.fastly.steamstatic.com/community_assets/images/apps/$appId/$it" },
                unlockedAt = (o["unlock_time"]?.jsonPrimitive?.longOrNull ?: 0) * 1000,
                source = "Steam",
            )
        }.sortedByDescending { it.unlockedAt }.take(10)
    }

    /** The JSON string literal starting at [from] (its opening quote), quotes included. */
    private fun readJsonString(s: String, from: Int): String {
        var i = from + 1
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i += 2
                '"' -> return s.substring(from, i + 1)
                else -> i++
            }
        }
        throw ProfileException("Steam's achievements page looked different than expected.")
    }
}

/** "12 hrs", "45 min". */
fun formatHours(minutes: Int): String = when {
    minutes >= 120 -> "${minutes / 60} hrs"
    minutes >= 60 -> "1 hr"
    else -> "$minutes min"
}
