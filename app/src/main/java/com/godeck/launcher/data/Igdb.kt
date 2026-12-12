package com.godeck.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class IgdbImage(
    val id: Long = 0,
    val image_id: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val alpha_channel: Boolean = false,
    val animated: Boolean = false,
    val image_type: IgdbNamed? = null,
)

@Serializable
data class IgdbNamed(val id: Long = 0, val name: String? = null)

@Serializable
data class IgdbGame(
    val id: Long,
    val name: String = "",
    val first_release_date: Long? = null,
    val cover: IgdbImage? = null,
)

@Serializable
private data class IgdbExternal(val game: IgdbGame? = null)

@Serializable
private data class TwitchToken(val access_token: String = "", val expires_in: Long = 0)

/** One picture from IGDB, already turned into full-size and thumbnail links. */
data class IgdbArt(val id: String, val url: String, val thumb: String)

class IgdbException(message: String) : IOException(message)

/**
 * Minimal client for IGDB (https://api-docs.igdb.com), the game database run by Twitch.
 * Needs a free Twitch developer app: its Client ID and Client Secret get an app access token.
 *
 * Artwork maps onto GoDeck's types like this: covers are capsules, IGDB "artworks" and
 * screenshots fill wide capsules and heroes, and artworks IGDB marks as logos are logos.
 */
class Igdb(private val clientId: () -> String, private val clientSecret: () -> String) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val tokenLock = Mutex()
    private var token: String? = null
    private var tokenFor: String? = null
    private var tokenExpires = 0L

    val hasKey: Boolean get() = clientId().isNotBlank() && clientSecret().isNotBlank()

    suspend fun search(term: String): List<IgdbGame> {
        val q = term.replace("\\", " ").replace("\"", " ").trim()
        if (q.isEmpty()) return emptyList()
        return query("games", "search \"$q\"; fields name,first_release_date,cover.image_id; limit 30;")
    }

    /** The IGDB game linked to a Steam app, or null if it has none. */
    suspend fun gameForSteamApp(appId: String): IgdbGame? {
        val fields = "fields game.name,game.first_release_date,game.cover.image_id;"
        // Steam is source 1 in both the old "category" field and the newer "external_game_source".
        val found = runCatching {
            query<IgdbExternal>("external_games", "$fields where uid = \"$appId\" & external_game_source = 1; limit 1;")
        }.getOrNull().orEmpty().ifEmpty {
            runCatching {
                query<IgdbExternal>("external_games", "$fields where uid = \"$appId\" & category = 1; limit 1;")
            }.getOrNull().orEmpty()
        }
        return found.firstNotNullOfOrNull { it.game }
    }

    /** Every picture IGDB has for [gameId] that suits [type], best first. */
    suspend fun art(gameId: Long, type: ArtType): List<IgdbArt> = when (type) {
        ArtType.Capsule -> query<IgdbImage>("covers", "fields image_id,width,height; where game = $gameId; limit 50;")
            .filter { it.image_id.isNotBlank() }
            .map { IgdbArt("cover:${it.image_id}", image(it.image_id, "t_1080p"), image(it.image_id, "t_cover_big")) }

        ArtType.Logo -> artworks(gameId).filter { it.isLogo() }
            .map { IgdbArt("logo:${it.image_id}", image(it.image_id, "t_1080p", png = true), image(it.image_id, "t_logo_med", png = true)) }

        ArtType.Wide, ArtType.Hero -> {
            // Key art first (the logo-free kind before art with the title on it), then screenshots.
            val arts = artworks(gameId).filterNot { it.isLogo() }
                .sortedBy { if (it.typeName().contains("embedded")) 1 else 0 }
            val shots = runCatching {
                query<IgdbImage>("screenshots", "fields image_id,width,height; where game = $gameId; limit 50;")
            }.getOrNull().orEmpty()
            (arts + shots).filter { it.image_id.isNotBlank() }.distinctBy { it.image_id }
                .map { IgdbArt("art:${it.image_id}", image(it.image_id, "t_1080p"), image(it.image_id, "t_screenshot_med")) }
        }
    }

    private suspend fun artworks(gameId: Long): List<IgdbImage> {
        val base = "where game = $gameId; limit 100;"
        // "image_type" is IGDB's newer artwork category; older servers only know the plain fields.
        return runCatching { query<IgdbImage>("artworks", "fields image_id,width,height,alpha_channel,animated,image_type.name; $base") }
            .recoverCatching { query<IgdbImage>("artworks", "fields image_id,width,height,alpha_channel,animated; $base") }
            .getOrThrow()
    }

    private fun IgdbImage.typeName() = image_type?.name.orEmpty().lowercase()

    private fun IgdbImage.isLogo(): Boolean {
        val t = typeName()
        return if (t.isNotEmpty()) t.contains("logo") && !t.contains("embedded") && !t.contains("key art")
        else alpha_channel && width > 0 && height > 0 && width >= height * 1.4
    }

    private suspend inline fun <reified T> query(endpoint: String, body: String): List<T> = withContext(Dispatchers.IO) {
        val id = clientId().trim()
        if (id.isEmpty() || clientSecret().isBlank()) throw IgdbException("Add your IGDB Client ID and Secret in Settings › Artwork")
        val req = Request.Builder()
            .url("$BASE/$endpoint")
            .post(body.toRequestBody("text/plain".toMediaType()))
            .header("Client-ID", id)
            .header("Authorization", "Bearer ${accessToken()}")
            .header("Accept", "application/json")
            .header("User-Agent", "GoDeck/0.1 (Android launcher)")
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            when {
                resp.code == 401 || resp.code == 403 -> {
                    tokenLock.withLock { token = null }
                    throw IgdbException("IGDB rejected the Client ID or token")
                }
                resp.code == 429 -> throw IgdbException("IGDB is busy, try again in a moment")
                !resp.isSuccessful -> throw IgdbException("IGDB error ${resp.code}")
            }
            json.decodeFromString<List<T>>(text)
        }
    }

    /** A cached Twitch app access token, renewed shortly before it expires. */
    private suspend fun accessToken(): String = tokenLock.withLock {
        val id = clientId().trim()
        val secret = clientSecret().trim()
        val creds = "$id:$secret"
        val now = System.currentTimeMillis()
        token?.takeIf { tokenFor == creds && now < tokenExpires }?.let { return it }
        val url = TOKEN_URL.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", id)
            .addQueryParameter("client_secret", secret)
            .addQueryParameter("grant_type", "client_credentials")
            .build()
        val req = Request.Builder().url(url).post(ByteArray(0).toRequestBody(null)).build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (resp.code == 400 || resp.code == 401 || resp.code == 403) throw IgdbException("Twitch rejected the IGDB Client ID or Secret")
            if (!resp.isSuccessful) throw IgdbException("Couldn't sign in to IGDB (${resp.code})")
            val t = json.decodeFromString<TwitchToken>(text)
            if (t.access_token.isBlank()) throw IgdbException("Couldn't sign in to IGDB")
            token = t.access_token
            tokenFor = creds
            tokenExpires = now + (t.expires_in - 600).coerceAtLeast(60) * 1000
            t.access_token
        }
    }

    companion object {
        private const val BASE = "https://api.igdb.com/v4"
        private const val TOKEN_URL = "https://id.twitch.tv/oauth2/token"

        fun image(imageId: String, size: String, png: Boolean = false) =
            "https://images.igdb.com/igdb/image/upload/$size/$imageId.${if (png) "png" else "jpg"}"
    }
}
