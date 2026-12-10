package com.godeck.launcher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class SgdbGame(
    val id: Int,
    val name: String,
    val release_date: Long? = null,
    val verified: Boolean = false,
)

@Serializable
data class SgdbAsset(
    val id: Int,
    val url: String,
    val thumb: String,
    val width: Int = 0,
    val height: Int = 0,
    val style: String? = null,
    val score: Int = 0,
    val nsfw: Boolean = false,
    val humor: Boolean = false,
    val author: SgdbAuthor? = null,
)

@Serializable
data class SgdbAuthor(val name: String? = null)

@Serializable
private data class Envelope<T>(val success: Boolean = false, val data: T? = null, val errors: List<String>? = null)

class SgdbException(message: String) : IOException(message)

/**
 * Minimal client for the SteamGridDB v2 API (https://www.steamgriddb.com/api/v2).
 * Requires a personal API key from https://www.steamgriddb.com/profile/preferences/api
 */
class SteamGridDb(private val apiKey: () -> String) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    val hasKey: Boolean get() = apiKey().isNotBlank()

    suspend fun search(term: String): List<SgdbGame> {
        val url = BASE.toHttpUrl().newBuilder()
            .addPathSegments("search/autocomplete")
            .addPathSegment(term)
            .build()
        return get(url.toString())
    }

    suspend fun assets(gameId: Int, type: ArtType, page: Int = 0): List<SgdbAsset> {
        val b = BASE.toHttpUrl().newBuilder()
            .addPathSegment(type.sgdbPath)
            .addPathSegment("game")
            .addPathSegment(gameId.toString())
            .addQueryParameter("nsfw", "false")
            .addQueryParameter("humor", "any")
            // SteamGridDB only returns static, non-flashing images unless asked: include
            // animated artwork and everything tagged for flashing too, like the website shows.
            .addQueryParameter("types", "static,animated")
            .addQueryParameter("epilepsy", "any")
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .addQueryParameter("page", page.toString())
        when (type) {
            ArtType.Capsule -> b.addQueryParameter("dimensions", "600x900,342x482,660x930")
            ArtType.Wide -> b.addQueryParameter("dimensions", "920x430,460x215")
            else -> Unit
        }
        return get(b.build().toString())
    }

    /** The exact SteamGridDB game for a Steam app, or null if it has none. */
    suspend fun gameForSteamApp(appId: String): SgdbGame? {
        val url = BASE.toHttpUrl().newBuilder().addPathSegments("games/steam").addPathSegment(appId).build()
        return getOne<SgdbGame>(url.toString())
    }

    private suspend inline fun <reified T> getOne(url: String): T? = withContext(Dispatchers.IO) {
        val key = apiKey().trim()
        if (key.isEmpty()) throw SgdbException("Add a SteamGridDB API key in Settings › Artwork")
        val req = Request.Builder().url(url)
            .header("Authorization", "Bearer $key")
            .header("User-Agent", "GoDeck/0.1 (Android launcher)")
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            when {
                resp.code == 401 -> throw SgdbException("SteamGridDB rejected the API key")
                resp.code == 404 || resp.code == 400 -> return@withContext null
                !resp.isSuccessful -> throw SgdbException("SteamGridDB error ${resp.code}")
            }
            json.decodeFromString<Envelope<T>>(body).takeIf { it.success }?.data
        }
    }

    private suspend inline fun <reified T> get(url: String): List<T> = withContext(Dispatchers.IO) {
        val key = apiKey().trim()
        if (key.isEmpty()) throw SgdbException("Add a SteamGridDB API key in Settings › Artwork")
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("User-Agent", "GoDeck/0.1 (Android launcher)")
            .build()
        http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            when {
                resp.code == 401 -> throw SgdbException("SteamGridDB rejected the API key")
                resp.code == 404 -> return@withContext emptyList()
                !resp.isSuccessful -> throw SgdbException("SteamGridDB error ${resp.code}")
            }
            val env = json.decodeFromString<Envelope<List<T>>>(body)
            if (!env.success) throw SgdbException(env.errors?.joinToString() ?: "SteamGridDB request failed")
            env.data.orEmpty()
        }
    }

    companion object {
        private const val BASE = "https://www.steamgriddb.com/api/v2"
        /** Results per page (SteamGridDB's maximum). */
        const val PAGE_SIZE = 50
    }
}
