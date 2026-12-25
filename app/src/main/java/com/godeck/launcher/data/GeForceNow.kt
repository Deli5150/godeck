package com.godeck.launcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

@Serializable private data class DeviceResp(
    val user_code: String = "",
    val device_code: String = "",
    val verification_uri: String = "",
    val verification_uri_complete: String = "",
    val expires_in: Int = 600,
    val interval: Int = 5,
)
@Serializable private data class TokenResp(
    val access_token: String = "",
    val refresh_token: String? = null,
    val id_token: String? = null,
    val expires_in: Long? = null,
    val client_token: String? = null,
    val client_token_expires_in: Long? = null,
    val error: String? = null,
    val error_description: String? = null,
)
@Serializable private data class Jwt(val preferred_username: String? = null, val email: String? = null, val name: String? = null, val sub: String? = null, val exp: Long? = null)
@Serializable private data class ClientTokenResp(val client_token: String = "", val expires_in: Long? = null)
@Serializable private data class ServerInfo(val requestStatus: ServerStatus? = null)
@Serializable private data class ServerStatus(val serverId: String? = null)
@Serializable private data class BrowseResp(val data: BrowseData? = null, val errors: List<GqlError>? = null)
@Serializable private data class GqlError(val message: String = "")
@Serializable private data class BrowseData(val apps: Apps? = null)
@Serializable private data class Apps(val pageInfo: PageInfo? = null, val items: List<AppItem> = emptyList())
@Serializable private data class PageInfo(val hasNextPage: Boolean = false, val endCursor: String? = null)
@Serializable private data class AppItem(
    val id: String = "",
    val title: String? = null,
    val images: Images? = null,
    val variants: List<VariantItem> = emptyList(),
)
@Serializable private data class Images(val GAME_BOX_ART: String? = null, val TV_BANNER: String? = null, val HERO_IMAGE: String? = null)
@Serializable private data class VariantItem(val id: String = "", val appStore: String? = null, val gfn: VariantGfn? = null)
@Serializable private data class VariantGfn(val library: LibraryState? = null)
@Serializable private data class LibraryState(val status: String? = null, val selected: Boolean? = null)

/**
 * NVIDIA GeForce NOW: sign-in, the user's game library, and starting a stream.
 *
 * GeForce NOW has no public API, so this uses the same endpoints as NVIDIA's own clients (as
 * documented by open-source clients such as CloudNow and OpenNOW):
 * - Sign-in is NVIDIA's device flow: GoDeck shows a code, you enter it on NVIDIA's site from any
 *   phone or computer, and GoDeck receives the tokens. No password ever passes through GoDeck.
 * - The library is the `apps` GraphQL query on games.geforce.com, filtered to owned games.
 * - Streaming hands off to the GeForce NOW app when it's installed, else to the browser.
 */
class GeForceNow(private val context: Context) : CloudService {
    override val id = ID
    override val name = "GeForce NOW"
    override val maker = "NVIDIA"
    override val accountKind = "NVIDIA account"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("geforcenow", Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, "gfn_library.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val tokenLock = Mutex()

    private val _account = MutableStateFlow(loadAccount())
    /** Null when signed out. */
    override val account: StateFlow<CloudAccount?> = _account.asStateFlow()

    private val _library = MutableStateFlow(loadCache())
    override val library: StateFlow<List<CloudGame>> = _library.asStateFlow()

    private val _signIn = MutableStateFlow<CloudSignIn>(CloudSignIn.Idle)
    override val signIn: StateFlow<CloudSignIn> = _signIn.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    override val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    /** Why the last library refresh failed, or null. */
    override val error: StateFlow<String?> = _error.asStateFlow()

    private var signInJob: Job? = null

    val lastSync: Long get() = prefs.getLong("synced", 0L)

    init {
        // Keep the library current (it also refreshes when the Streaming tab opens).
        if (_account.value != null) refreshIfStale()
    }

    // ------------------------------------------------------------------ sign-in

    /** Starts NVIDIA's device sign-in: shows a code and waits for the user to enter it. */
    override fun startSignIn() {
        signInJob?.cancel()
        _signIn.value = CloudSignIn.Starting
        signInJob = scope.launch {
            try {
                val d = requestDevice()
                val expiresAt = System.currentTimeMillis() + d.expires_in * 1000L
                _signIn.value = CloudSignIn.Code(
                    code = d.user_code,
                    url = d.verification_uri.ifBlank { "https://static-login.nvidia.com/service/gfn/pin" },
                    qrUrl = d.verification_uri_complete.ifBlank { d.verification_uri },
                    expiresAt = expiresAt,
                )
                var interval = d.interval.coerceAtLeast(3) * 1000L
                while (System.currentTimeMillis() < expiresAt) {
                    delay(interval)
                    // A dropped connection (switching to the browser, Wi-Fi blips) just means try again.
                    val t = try {
                        pollDevice(d.device_code)
                    } catch (e: IOException) {
                        Log.w(TAG, "sign-in check failed, retrying: $e")
                        continue
                    }
                    when {
                        t.access_token.isNotBlank() -> {
                            prefs.edit().remove("logout_at").putLong("login_at", System.currentTimeMillis()).apply()
                            saveTokens(t)
                            // The long-lived token that keeps the sign-in alive (the code sign-in
                            // has no refresh token, and its access token lasts about an hour).
                            runCatching { fetchClientToken(t.access_token) }.onFailure { Log.w(TAG, "client token failed: $it") }
                            onLoginChange?.invoke()
                            _signIn.value = CloudSignIn.Idle
                            refreshLibrary()
                            return@launch
                        }
                        t.error == "authorization_pending" -> Unit
                        t.error == "slow_down" -> interval += 5000
                        t.error == "access_denied" -> { _signIn.value = CloudSignIn.Failed("Sign-in was cancelled on NVIDIA's site."); return@launch }
                        t.error == "expired_token" -> break
                        else -> { _signIn.value = CloudSignIn.Failed(t.error_description ?: t.error ?: "Sign-in failed."); return@launch }
                    }
                }
                _signIn.value = CloudSignIn.Failed("The code expired. Try again to get a new one.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "sign-in failed", e)
                _signIn.value = CloudSignIn.Failed("Couldn't reach NVIDIA. Check your connection and try again.")
            }
        }
    }

    override fun cancelSignIn() {
        signInJob?.cancel()
        _signIn.value = CloudSignIn.Idle
    }

    override var onLoginChange: (() -> Unit)? = null

    /** Signing out here signs out the user's other devices too (through sync). */
    override fun signOut() {
        clearLogin(logoutAt = System.currentTimeMillis())
        onLoginChange?.invoke()
    }

    /**
     * Forgets the login. [logoutAt]: when the user signed out (synced to their other devices); null
     * when the sign-in expired, which only affects this device and keeps the same login from
     * being synced back in.
     */
    private fun clearLogin(logoutAt: Long?) {
        cancelSignIn()
        val loginAt = prefs.getLong("login_at", 0L)
        val tokensAt = prefs.getLong("tokens_at", 0L)
        prefs.edit().clear().apply {
            if (logoutAt != null) putLong("logout_at", logoutAt)
            else putLong("login_at", loginAt).putLong("tokens_at", tokensAt)
        }.apply()
        cacheFile.delete()
        _account.value = null
        _library.value = emptyList()
        _error.value = null
    }

    override fun exportLogin(): CloudLogin? = CloudLogins.exportLogin(ID, prefs, EXTRA_LOGIN_KEYS)

    override fun importLogin(login: CloudLogin) {
        if (login.service != ID || !CloudLogins.newerLogin(prefs, login)) return
        if (!login.signedIn) {
            if (_account.value != null) clearLogin(logoutAt = login.at)
            else prefs.edit().putLong("logout_at", login.at).apply()
            return
        }
        val sameLogin = _account.value != null && login.at == prefs.getLong("login_at", 0L)
        cancelSignIn()
        CloudLogins.storeLogin(prefs, login)
        _error.value = null
        _account.value = loadAccount()
        // Only renewed tokens for the login already in use: nothing else changes.
        if (!sameLogin) refreshLibrary()
    }

    private fun requestDevice(): DeviceResp {
        val body = FormBody.Builder()
            .add("client_id", DEVICE_CLIENT_ID)
            .add("scope", SCOPES)
            .add("device_id", deviceId())
            .add("display_name", "GoDeck")
            .build()
        val req = Request.Builder().url(DEVICE_URL).post(body).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw CloudException("Sign-in request failed (HTTP ${r.code})")
            return json.decodeFromString(DeviceResp.serializer(), text)
        }
    }

    private fun pollDevice(deviceCode: String): TokenResp {
        val body = FormBody.Builder()
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            .add("device_code", deviceCode)
            .add("client_id", DEVICE_CLIENT_ID)
            .build()
        val req = Request.Builder().url(TOKEN_URL).post(body).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            return runCatching { json.decodeFromString(TokenResp.serializer(), text) }
                .getOrElse { TokenResp(error = "http_${r.code}") }
        }
    }

    private fun claimsOf(jwt: String?): Jwt? = runCatching {
        val payload = jwt!!.split(".")[1]
        json.decodeFromString(Jwt.serializer(), String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)))
    }.getOrNull()

    private fun saveTokens(t: TokenResp) {
        val claims = claimsOf(t.id_token ?: t.access_token)
        val sub = claims?.sub?.ifBlank { null } ?: claimsOf(t.access_token)?.sub?.ifBlank { null }
        val name = claims?.preferred_username?.ifBlank { null }
            ?: claims?.name?.ifBlank { null }
            ?: claims?.email?.substringBefore('@')?.ifBlank { null }
            ?: prefs.getString("name", null)
            ?: "NVIDIA account"
        prefs.edit()
            .putString("access", t.access_token)
            .putString("id", t.id_token ?: prefs.getString("id", null))
            .putString("refresh", t.refresh_token ?: prefs.getString("refresh", null))
            .putLong("expires", System.currentTimeMillis() + (t.expires_in ?: 3600L) * 1000L)
            .putString("name", name)
            .putLong("tokens_at", System.currentTimeMillis())
            .apply {
                sub?.let { putString("sub", it) }
                t.client_token?.ifBlank { null }?.let { saveClientToken(this, it, t.client_token_expires_in) }
            }
            .apply()
        _account.value = CloudAccount(name)
    }

    private fun saveClientToken(e: android.content.SharedPreferences.Editor, token: String, expiresIn: Long?) {
        e.putString("client_token", token)
            .putString("client_expires", (System.currentTimeMillis() + (expiresIn ?: 86_400L) * 1000L).toString())
    }

    /**
     * Gets the long-lived client token NVIDIA's own app keeps its sign-in alive with, using
     * [bearer] (an access or ID token). Throws IOException when NVIDIA can't be reached.
     */
    private fun fetchClientToken(bearer: String): Boolean {
        val req = Request.Builder().url(CLIENT_TOKEN_URL)
            .header("Authorization", "Bearer $bearer")
            .header("Origin", "https://nvfile")
            .header("Accept", "application/json, text/plain, */*")
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) { Log.w(TAG, "client token: HTTP ${r.code}"); return false }
            val ct = runCatching { json.decodeFromString(ClientTokenResp.serializer(), r.body?.string().orEmpty()) }.getOrNull()
            if (ct == null || ct.client_token.isBlank()) return false
            prefs.edit().apply { saveClientToken(this, ct.client_token, ct.expires_in) }.apply()
            return true
        }
    }

    /** New tokens from the client token; null when NVIDIA rejects it. */
    private fun redeemClientToken(clientToken: String): TokenResp? {
        val sub = prefs.getString("sub", null) ?: claimsOf(prefs.getString("id", null))?.sub ?: return null
        for (client in listOf(CLIENT_ID, DEVICE_CLIENT_ID)) {
            val body = FormBody.Builder()
                .add("grant_type", "urn:ietf:params:oauth:grant-type:client_token")
                .add("client_token", clientToken)
                .add("client_id", client)
                .add("sub", sub)
                .build()
            val req = Request.Builder().url(TOKEN_URL).post(body)
                .header("Accept", "application/json, text/plain, */*").header("Origin", "https://nvfile").build()
            http.newCall(req).execute().use { r ->
                if (r.isSuccessful) {
                    val t = runCatching { json.decodeFromString(TokenResp.serializer(), r.body?.string().orEmpty()) }.getOrNull()
                    if (t != null && t.access_token.isNotBlank()) return t
                } else Log.w(TAG, "client token grant ($client): HTTP ${r.code}")
            }
        }
        return null
    }

    /**
     * Renews the tokens: from the client token, else the refresh token, else by getting a new
     * client token with the (longer-lived) ID token. Null when NVIDIA rejects them all; network
     * errors throw IOException instead, so a missing connection never signs the user out.
     */
    private fun renewTokens(): TokenResp? {
        val clientToken = prefs.getString("client_token", null)
        val clientExpires = prefs.getString("client_expires", null)?.toLongOrNull() ?: 0L
        if (clientToken != null && System.currentTimeMillis() < clientExpires) redeemClientToken(clientToken)?.let { return it }
        prefs.getString("refresh", null)?.let { r -> refreshTokens(r)?.let { return it } }
        for (bearer in listOfNotNull(prefs.getString("id", null), prefs.getString("access", null)?.ifBlank { null }).distinct()) {
            if (fetchClientToken(bearer)) {
                prefs.getString("client_token", null)?.let { ct -> redeemClientToken(ct)?.let { return it } }
            }
        }
        return null
    }

    private fun loadAccount(): CloudAccount? =
        prefs.getString("access", null)?.let { CloudAccount(prefs.getString("name", null) ?: "NVIDIA account") }

    private fun deviceId(): String =
        prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }

    /** A token GeForce NOW accepts, refreshing it first when it has expired. */
    private suspend fun token(forceRefresh: Boolean = false): String = tokenLock.withLock {
        val expires = prefs.getLong("expires", 0L)
        if (forceRefresh || System.currentTimeMillis() > expires - 60_000) {
            val t = renewTokens()
            if (t != null) {
                saveTokens(t)
                // A fresh client token too, so the sign-in keeps going (best effort).
                runCatching { fetchClientToken(t.access_token) }
                onLoginChange?.invoke()
            } else {
                // NVIDIA rejected every renewal. The ID token may still be good on its own.
                val id = prefs.getString("id", null)
                val exp = claimsOf(id)?.exp ?: 0L
                if (forceRefresh || id == null || exp * 1000L < System.currentTimeMillis() + 60_000) throw CloudException(SIGNED_OUT)
            }
        } else if (prefs.getString("client_token", null) == null) {
            // Signed in before GoDeck kept a client token: get one now, while the tokens still work.
            prefs.getString("access", null)?.ifBlank { null }?.let { a -> runCatching { fetchClientToken(a) } }
        }
        prefs.getString("id", null) ?: prefs.getString("access", null)?.ifBlank { null } ?: throw CloudException(SIGNED_OUT)
    }

    private fun refreshTokens(refresh: String): TokenResp? {
        // The device-flow client issued the token; NVIDIA's main client id is the fallback.
        for (client in listOf(DEVICE_CLIENT_ID, CLIENT_ID)) {
            val body = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .add("client_id", client)
                .build()
            val req = Request.Builder().url(TOKEN_URL).post(body)
                .header("Accept", "application/json").header("Origin", "https://nvfile").build()
            val t = http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) null
                else runCatching { json.decodeFromString(TokenResp.serializer(), r.body?.string().orEmpty()) }.getOrNull()
            }
            if (t != null && t.access_token.isNotBlank()) return t
        }
        return null
    }

    // ------------------------------------------------------------------ library

    /** Re-downloads the library (in the background). */
    override fun refreshLibrary() {
        if (_account.value == null || _syncing.value) return
        scope.launch {
            _syncing.value = true
            try {
                val games = fetchLibrary()
                _library.value = games
                _error.value = null
                prefs.edit().putLong("synced", System.currentTimeMillis()).apply()
                runCatching { cacheFile.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(CloudGame.serializer()), games)) }
            } catch (e: CloudException) {
                Log.w(TAG, "library refresh failed", e)
                if (e.message == SIGNED_OUT) {
                    clearLogin(logoutAt = null); _error.value = "Your GeForce NOW sign-in expired. Sign in again."
                } else _error.value = e.message
            } catch (e: Exception) {
                Log.w(TAG, "library refresh failed", e)
                _error.value = "Couldn't load your GeForce NOW library. Check your connection and try again."
            } finally {
                _syncing.value = false
            }
        }
    }

    /** Refreshes when the library is more than [maxAgeMs] old. */
    override fun refreshIfStale(maxAgeMs: Long) {
        if (System.currentTimeMillis() - lastSync > maxAgeMs) refreshLibrary()
    }

    private suspend fun fetchLibrary(): List<CloudGame> = withContext(Dispatchers.IO) {
        var tok = token()
        val vpc = vpcId(tok)
        val out = LinkedHashMap<String, CloudGame>()
        var cursor = ""
        repeat(20) {
            val page = try {
                browsePage(tok, vpc, cursor)
            } catch (e: CloudException) {
                if (e.message != UNAUTHORIZED) throw e
                tok = token(forceRefresh = true)
                browsePage(tok, vpc, cursor)
            }
            page.items.forEach { a ->
                if (a.id.isBlank()) return@forEach
                val variants = a.variants.filter { it.id.isNotBlank() }.map { v ->
                    val status = v.gfn?.library?.status
                    CloudVariant(
                        id = v.id,
                        store = v.appStore?.ifBlank { null } ?: "UNKNOWN",
                        owned = status != null && status != "NOT_OWNED",
                        selected = v.gfn?.library?.selected == true,
                    )
                }
                out[a.id] = CloudGame(
                    id = a.id,
                    title = a.title?.ifBlank { null } ?: return@forEach,
                    boxArt = a.images?.GAME_BOX_ART?.let { sized(it, 600) },
                    banner = a.images?.TV_BANNER?.let { sized(it, 1920) },
                    hero = (a.images?.HERO_IMAGE ?: a.images?.TV_BANNER)?.let { sized(it, 1920) },
                    variants = variants,
                    service = ID,
                )
            }
            val next = page.pageInfo?.endCursor
            if (page.pageInfo?.hasNextPage != true || next.isNullOrBlank() || next == cursor) return@withContext out.values.toList()
            cursor = next
        }
        out.values.toList()
    }

    private fun browsePage(token: String, vpc: String, cursor: String): Apps {
        val body = buildJsonObject {
            put("query", BROWSE_QUERY)
            putJsonObject("variables") {
                put("vpcId", vpc)
                put("locale", "en_US")
                put("sortString", "sortName:ASC")
                put("fetchCount", 200)
                put("cursor", cursor)
                put("filters", OWNED_FILTER)
            }
        }.toString().toRequestBody("application/json".toMediaType())
        val req = gfnHeaders(Request.Builder().url(GRAPHQL_URL).post(body), token).build()
        http.newCall(req).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw CloudException(UNAUTHORIZED)
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw CloudException("GeForce NOW didn't answer (HTTP ${r.code}). Try again later.")
            val resp = json.decodeFromString(BrowseResp.serializer(), text)
            return resp.data?.apps ?: throw CloudException(
                resp.errors?.firstOrNull()?.message?.let { "GeForce NOW returned an error: $it" } ?: "GeForce NOW returned no library.",
            )
        }
    }

    /** The GeForce NOW region ("VPC") the account streams from; the catalogue differs by region. */
    private fun vpcId(token: String): String = runCatching {
        val req = Request.Builder().url(SERVER_INFO_URL)
            .header("Authorization", "GFNJWT $token")
            .header("Accept", "application/json")
            .header("nv-client-id", GFN_CLIENT_ID)
            .header("nv-client-type", "BROWSER")
            .header("nv-client-version", GFN_CLIENT_VERSION)
            .header("nv-client-streamer", "WEBRTC")
            .header("nv-device-os", "WINDOWS")
            .header("nv-device-type", "DESKTOP")
            .build()
        http.newCall(req).execute().use { r ->
            json.decodeFromString(ServerInfo.serializer(), r.body?.string().orEmpty()).requestStatus?.serverId
        }
    }.getOrNull()?.ifBlank { null } ?: "GFN-PC"

    private fun gfnHeaders(b: Request.Builder, token: String): Request.Builder = b
        .header("Accept", "application/json, text/plain, */*")
        .header("Origin", "https://play.geforcenow.com")
        .header("Referer", "https://play.geforcenow.com/")
        .header("Authorization", "GFNJWT $token")
        .header("nv-client-id", GFN_CLIENT_ID)
        .header("nv-client-type", "NATIVE")
        .header("nv-client-version", GFN_CLIENT_VERSION)
        .header("nv-client-streamer", "NVIDIA-CLASSIC")
        .header("nv-device-os", "WINDOWS")
        .header("nv-device-type", "DESKTOP")
        .header("nv-device-make", "UNKNOWN")
        .header("nv-device-model", "UNKNOWN")
        .header("nv-browser-type", "CHROME")

    private fun loadCache(): List<CloudGame> = runCatching {
        if (!cacheFile.exists() || prefs.getString("access", null) == null) emptyList()
        else json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(CloudGame.serializer()), cacheFile.readText())
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------ streaming

    /** The installed GeForce NOW app, if any. */
    override fun appPackage(): String? = installedApp(context)

    /**
     * Starts streaming [g]. With the GeForce NOW app installed, its page for the game opens (or the
     * app itself if it can't take links); otherwise the stream starts in the browser.
     * [browser] skips the app. Returns how it was opened.
     */
    override fun stream(g: CloudGame, browser: Boolean): StreamResult {
        val pm = context.packageManager
        val app = appPackage()
        if (app != null && !browser) {
            val link = Intent(Intent.ACTION_VIEW, Uri.parse(gameLink(g))).setPackage(app)
            if (pm.queryIntentActivities(link, 0).isNotEmpty() && CloudService.start(context, link)) return StreamResult.Opened
            if (CloudService.launchApp(context, app)) return StreamResult.OpenedApp
        }
        return CloudService.openInBrowser(context, g.launchVariant?.let { streamLink(it.id) } ?: gameLink(g))
    }

    override fun openApp(): Boolean = appPackage()?.let { CloudService.launchApp(context, it) } ?: false

    override fun webLink(g: CloudGame) = gameLink(g)

    companion object {
        private val EXTRA_LOGIN_KEYS = listOf("device", "id", "sub", "client_token", "client_expires")
        const val ID = "gfn"
        private const val TAG = "GoDeckGfn"
        private const val SIGNED_OUT = "signed-out"
        private const val UNAUTHORIZED = "unauthorized"

        private const val DEVICE_URL = "https://login.nvidia.com/device/authorize"
        private const val TOKEN_URL = "https://login.nvidia.com/token"
        private const val CLIENT_TOKEN_URL = "https://login.nvidia.com/client_token"
        private const val GRAPHQL_URL = "https://games.geforce.com/graphql"
        private const val SERVER_INFO_URL = "https://prod.cloudmatchbeta.nvidiagrid.net/v2/serverInfo"
        private const val DEVICE_CLIENT_ID = "zp4TWyCwtbLiUfcG0_ecveyZEK1OlNiee-8qthakGn8"
        private const val CLIENT_ID = "ZU7sPN-miLujMD95LfOQ453IB0AtjM8sMyvgJ9wCXEQ"
        private const val SCOPES = "openid consent email tk_client age"
        private const val GFN_CLIENT_ID = "ec7e38d4-03af-4b58-b131-cfb0495903ab"
        private const val GFN_CLIENT_VERSION = "2.0.86.124"

        /** Release and beta builds of the GeForce NOW app. */
        val APP_PACKAGES = listOf("com.nvidia.geforcenow", "com.nvidia.geforcenow.beta")

        fun installedApp(ctx: Context): String? = CloudService.installed(ctx, APP_PACKAGES)

        /** NVIDIA's official link to a game's page in GeForce NOW. */
        fun gameLink(g: CloudGame) = "https://play.geforcenow.com/games?game-id=${g.id}&utm_source=godeck&utm_campaign=launcher"

        /** Starts the stream directly in GeForce NOW on the web. */
        fun streamLink(variantId: String) = "https://play.geforcenow.com/mall/#/streamer?launchSource=External&cmsId=$variantId"

        /** NVIDIA's image server resizes on request; ask for what's shown, as WebP. */
        private fun sized(url: String, width: Int) =
            if ("img.nvidiagrid.net" in url && ';' !in url) "$url;f=webp;w=$width" else url

        private val OWNED_FILTER: JsonObject = buildJsonObject {
            putJsonObject("variants") {
                putJsonObject("gfn") {
                    putJsonObject("library") {
                        putJsonObject("status") { put("notEquals", "NOT_OWNED") }
                    }
                }
            }
        }

        private val BROWSE_QUERY = """
            query GetFilterBrowseResults(${'$'}vpcId: String!, ${'$'}locale: String!, ${'$'}sortString: String!, ${'$'}fetchCount: Int!, ${'$'}cursor: String!, ${'$'}filters: AppFilterFields!) {
              apps(vpcId: ${'$'}vpcId, language: ${'$'}locale, orderBy: ${'$'}sortString, first: ${'$'}fetchCount, after: ${'$'}cursor, filters: ${'$'}filters) {
                pageInfo { hasNextPage endCursor }
                items { id title images { GAME_BOX_ART TV_BANNER HERO_IMAGE } variants { id appStore gfn { library { status selected } } } }
              }
            }
        """.trimIndent()
    }
}
