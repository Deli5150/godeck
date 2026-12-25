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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable private data class MsDeviceResp(
    val user_code: String = "",
    val device_code: String = "",
    val verification_uri: String = "",
    val expires_in: Int = 900,
    val interval: Int = 5,
)
@Serializable private data class MsTokenResp(
    val access_token: String = "",
    val refresh_token: String? = null,
    val id_token: String? = null,
    val expires_in: Long? = null,
    val error: String? = null,
    val error_description: String? = null,
)
@Serializable private data class MsClaims(val name: String? = null)
@Serializable private data class XblResp(val Token: String = "", val DisplayClaims: XblClaims? = null)
@Serializable private data class XblClaims(val xui: List<XblUser> = emptyList())
@Serializable private data class XblUser(val gtg: String? = null, val uhs: String? = null, val xid: String? = null)
@Serializable private data class XblAchievements(val achievements: List<XblAchievement> = emptyList())
@Serializable private data class XblAchievement(
    val name: String? = null,
    val description: String? = null,
    val lockedDescription: String? = null,
    val progression: XblProgression? = null,
    val titleAssociations: List<XblNamed> = emptyList(),
    val mediaAssets: List<XblMedia> = emptyList(),
    val rewards: List<XblReward> = emptyList(),
)
@Serializable private data class XblProgression(val timeUnlocked: String? = null)
@Serializable private data class XblNamed(val name: String? = null)
@Serializable private data class XblMedia(val url: String? = null)
@Serializable private data class XblReward(val type: String? = null, val value: String? = null)
@Serializable private data class XblError(val XErr: Long? = null)
@Serializable private data class GssvLogin(val gsToken: String = "", val market: String? = null, val offeringSettings: GssvOffering? = null)
@Serializable private data class GssvOffering(val regions: List<GssvRegion> = emptyList())
@Serializable private data class GssvRegion(val name: String? = null, val baseUri: String? = null, val isDefault: Boolean = false)
@Serializable private data class GssvTitles(val results: List<GssvTitle> = emptyList())
@Serializable private data class GssvTitle(val titleId: String? = null, val details: GssvDetails? = null)
@Serializable private data class GssvDetails(val productId: String? = null, val hasEntitlement: Boolean = false, val isFreeInStore: Boolean = false)
@Serializable private data class CatalogResp(val Products: Map<String, CatalogProduct> = emptyMap())
@Serializable private data class CatalogProduct(
    val ProductTitle: String? = null,
    val StoreId: String? = null,
    val Image_Poster: CatalogImage? = null,
    val Image_Tile: CatalogImage? = null,
    val Image_Hero: CatalogImage? = null,
    val Image_TitledHero: CatalogImage? = null,
)
@Serializable private data class CatalogImage(val URL: String? = null)

/**
 * Microsoft Xbox Cloud Gaming: sign-in, the games the account can stream, and starting a stream.
 *
 * Xbox Cloud Gaming has no public API either; this follows the open-source Greenlight client:
 * - Sign-in is Microsoft's device-code flow: GoDeck shows a code, you enter it at
 *   microsoft.com/link from any phone or computer. No password passes through GoDeck.
 * - The Microsoft token is exchanged for Xbox Live tokens, then for an Xbox Cloud Gaming token,
 *   which lists the titles the account can stream ("entitled": Game Pass Ultimate, free-to-play,
 *   and owned games that support cloud play). Names and pictures come from the Game Pass catalogue.
 * - Streaming opens the game on xbox.com/play (or the Xbox app, if it takes the link).
 */
class XboxCloud(private val context: Context) : CloudService {
    override val id = ID
    override val name = "Xbox Cloud Gaming"
    override val maker = "Microsoft"
    override val accountKind = "Microsoft account"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("xboxcloud", Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, "xcloud_library.json")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val tokenLock = Mutex()

    private val _account = MutableStateFlow(loadAccount())
    override val account: StateFlow<CloudAccount?> = _account.asStateFlow()

    private val _library = MutableStateFlow(loadCache())
    override val library: StateFlow<List<CloudGame>> = _library.asStateFlow()

    private val _signIn = MutableStateFlow<CloudSignIn>(CloudSignIn.Idle)
    override val signIn: StateFlow<CloudSignIn> = _signIn.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    override val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    override val error: StateFlow<String?> = _error.asStateFlow()

    private var signInJob: Job? = null

    private val lastSync: Long get() = prefs.getLong("synced", 0L)

    init {
        if (_account.value != null) refreshIfStale()
    }

    // ------------------------------------------------------------------ sign-in

    override fun startSignIn() {
        signInJob?.cancel()
        _signIn.value = CloudSignIn.Starting
        signInJob = scope.launch {
            try {
                val d = requestDevice()
                val expiresAt = System.currentTimeMillis() + d.expires_in * 1000L
                val url = d.verification_uri.ifBlank { "https://www.microsoft.com/link" }
                _signIn.value = CloudSignIn.Code(
                    code = d.user_code,
                    url = url,
                    // microsoft.com/link fills the code in from `otc`.
                    qrUrl = "$url?otc=${d.user_code}",
                    expiresAt = expiresAt,
                )
                var interval = d.interval.coerceAtLeast(3) * 1000L
                while (System.currentTimeMillis() < expiresAt) {
                    delay(interval)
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
                            onLoginChange?.invoke()
                            _signIn.value = CloudSignIn.Idle
                            refreshLibrary()
                            return@launch
                        }
                        t.error == "authorization_pending" -> Unit
                        t.error == "slow_down" -> interval += 5000
                        t.error == "authorization_declined" -> { _signIn.value = CloudSignIn.Failed("Sign-in was cancelled on Microsoft's site."); return@launch }
                        t.error == "expired_token" || t.error == "code_expired" -> break
                        else -> { _signIn.value = CloudSignIn.Failed(t.error_description?.substringBefore(" Trace ID") ?: t.error ?: "Sign-in failed."); return@launch }
                    }
                }
                _signIn.value = CloudSignIn.Failed("The code expired. Try again to get a new one.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "sign-in failed", e)
                _signIn.value = CloudSignIn.Failed("Couldn't reach Microsoft. Check your connection and try again.")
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

    private fun requestDevice(): MsDeviceResp {
        val body = FormBody.Builder().add("client_id", CLIENT_ID).add("scope", SCOPES).build()
        val req = Request.Builder().url(DEVICE_URL).post(body).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw CloudException("Sign-in request failed (HTTP ${r.code})")
            return json.decodeFromString(MsDeviceResp.serializer(), text)
        }
    }

    private fun pollDevice(deviceCode: String): MsTokenResp {
        val body = FormBody.Builder()
            .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
            .add("client_id", CLIENT_ID)
            .add("device_code", deviceCode)
            .build()
        val req = Request.Builder().url(TOKEN_URL).post(body).header("Accept", "application/json").build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            return runCatching { json.decodeFromString(MsTokenResp.serializer(), text) }
                .getOrElse { MsTokenResp(error = "http_${r.code}") }
        }
    }

    private fun saveTokens(t: MsTokenResp) {
        val claimed = t.id_token?.let { jwt ->
            runCatching {
                val payload = jwt.split(".")[1]
                json.decodeFromString(MsClaims.serializer(), String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)))
            }.getOrNull()?.name?.ifBlank { null }
        }
        // The gamertag (saved on the first library refresh) beats the account's real name.
        val name = prefs.getString("name", null) ?: claimed ?: "Microsoft account"
        prefs.edit()
            .putString("access", t.access_token)
            .putString("refresh", t.refresh_token ?: prefs.getString("refresh", null))
            .putLong("expires", System.currentTimeMillis() + (t.expires_in ?: 3600L) * 1000L)
            .putString("name", name)
            .putLong("tokens_at", System.currentTimeMillis())
            .apply()
        _account.value = CloudAccount(name)
    }

    private fun loadAccount(): CloudAccount? =
        prefs.getString("access", null)?.let { CloudAccount(prefs.getString("name", null) ?: "Microsoft account") }

    /** A Microsoft token for Xbox Live, refreshed first when it has expired. */
    private suspend fun token(forceRefresh: Boolean = false): String = tokenLock.withLock {
        if (forceRefresh || System.currentTimeMillis() > prefs.getLong("expires", 0L) - 60_000) {
            val refresh = prefs.getString("refresh", null) ?: throw CloudException(SIGNED_OUT)
            val body = FormBody.Builder()
                .add("client_id", CLIENT_ID)
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .add("scope", SCOPES)
                .build()
            val req = Request.Builder().url(TOKEN_URL).post(body).header("Accept", "application/json").build()
            val t = http.newCall(req).execute().use { r ->
                // A 400 means Microsoft no longer accepts the sign-in; other failures are passing.
                if (r.code == 400 || r.code == 401) throw CloudException(SIGNED_OUT)
                if (!r.isSuccessful) throw CloudException("Microsoft didn't answer (HTTP ${r.code}). Try again later.")
                json.decodeFromString(MsTokenResp.serializer(), r.body?.string().orEmpty())
            }
            if (t.access_token.isBlank()) throw CloudException(SIGNED_OUT)
            saveTokens(t)
        }
        prefs.getString("access", null) ?: throw CloudException(SIGNED_OUT)
    }

    // ------------------------------------------------------------------ library

    override fun refreshLibrary() {
        if (_account.value == null || _syncing.value) return
        scope.launch {
            _syncing.value = true
            try {
                val games = fetchLibrary()
                _library.value = games
                _error.value = null
                prefs.edit().putLong("synced", System.currentTimeMillis()).apply()
                runCatching { cacheFile.writeText(json.encodeToString(ListSerializer(CloudGame.serializer()), games)) }
            } catch (e: CloudException) {
                Log.w(TAG, "library refresh failed", e)
                if (e.message == SIGNED_OUT) {
                    clearLogin(logoutAt = null); _error.value = "Your Xbox sign-in expired. Sign in again."
                } else _error.value = e.message
            } catch (e: Exception) {
                Log.w(TAG, "library refresh failed", e)
                _error.value = "Couldn't load your Xbox Cloud Gaming games. Check your connection and try again."
            } finally {
                _syncing.value = false
            }
        }
    }

    override fun refreshIfStale(maxAgeMs: Long) {
        if (System.currentTimeMillis() - lastSync > maxAgeMs) refreshLibrary()
    }

    private suspend fun fetchLibrary(): List<CloudGame> = withContext(Dispatchers.IO) {
        val user = try {
            userToken(token())
        } catch (e: CloudException) {
            if (e.message != UNAUTHORIZED) throw e
            userToken(token(forceRefresh = true))
        }
        val gssv = xsts(user, GSSV_RELYING_PARTY)
        // The gamertag, for "Signed in as".
        val gamertag = gssv.DisplayClaims?.xui?.firstOrNull()?.gtg
            ?: runCatching { xsts(user, XBL_RELYING_PARTY).DisplayClaims?.xui?.firstOrNull()?.gtg }.getOrNull()
        if (!gamertag.isNullOrBlank()) {
            prefs.edit().putString("name", gamertag).apply()
            _account.value = CloudAccount(gamertag)
        }
        val login = streamLogin(gssv.Token)
        val market = login.market?.ifBlank { null } ?: Locale.getDefault().country.ifBlank { "US" }
        catalog(titles(login), market)
    }

    // ------------------------------------------------------------------ achievements

    /**
     * Your newest unlocked achievements, through the Xbox Cloud Gaming sign-in (the same
     * Xbox Live service xbox.com reads them from). Null when you're not signed in.
     */
    suspend fun recentAchievements(max: Int = 25): List<RecentAchievement>? = withContext(Dispatchers.IO) {
        if (_account.value == null) return@withContext null
        val user = try {
            userToken(token())
        } catch (e: CloudException) {
            if (e.message == SIGNED_OUT) return@withContext null
            throw ProfileException(e.message ?: "Xbox Live didn't answer.")
        }
        val xbl = try { xsts(user, XBL_RELYING_PARTY) } catch (e: CloudException) { throw ProfileException(e.message ?: "Xbox Live didn't answer.") }
        val claim = xbl.DisplayClaims?.xui?.firstOrNull()
        val xid = claim?.xid ?: throw ProfileException("Xbox Live didn't say who you are. Try again later.")
        val req = Request.Builder()
            .url("https://achievements.xboxlive.com/users/xuid($xid)/achievements?unlockedOnly=true&orderBy=UnlockTime&maxItems=$max")
            .header("Authorization", "XBL3.0 x=${claim.uhs};${xbl.Token}")
            .header("x-xbl-contract-version", "2")
            .header("Accept", "application/json")
            .header("Accept-Language", Locale.getDefault().toLanguageTag())
            .build()
        val body = http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ProfileException("Xbox Live didn't answer (HTTP ${r.code}). Try again later.")
            r.body?.string().orEmpty()
        }
        json.decodeFromString(XblAchievements.serializer(), body).achievements.mapNotNull { a ->
            val unlocked = a.progression?.timeUnlocked?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }
                ?: return@mapNotNull null
            RecentAchievement(
                name = a.name ?: "Achievement",
                description = a.description?.ifBlank { null } ?: a.lockedDescription.orEmpty(),
                game = a.titleAssociations.firstOrNull()?.name.orEmpty(),
                icon = a.mediaAssets.firstOrNull()?.url,
                unlockedAt = unlocked,
                source = "Xbox",
                points = a.rewards.firstOrNull { it.type == "Gamerscore" }?.value?.toIntOrNull(),
            )
        }
    }

    /** Microsoft token → Xbox Live user token. */
    private fun userToken(msToken: String): String {
        val body = buildJsonObject {
            putJsonObject("Properties") {
                put("AuthMethod", "RPS")
                put("SiteName", "user.auth.xboxlive.com")
                put("RpsTicket", "d=$msToken")
            }
            put("RelyingParty", "http://auth.xboxlive.com")
            put("TokenType", "JWT")
        }.toString().toRequestBody(JSON)
        val req = xblHeaders(Request.Builder().url(USER_AUTH_URL).post(body)).build()
        http.newCall(req).execute().use { r ->
            if (r.code == 400 || r.code == 401) throw CloudException(UNAUTHORIZED)
            if (!r.isSuccessful) throw CloudException("Xbox Live didn't answer (HTTP ${r.code}). Try again later.")
            return json.decodeFromString(XblResp.serializer(), r.body?.string().orEmpty()).Token
                .ifBlank { throw CloudException("Xbox Live didn't sign you in. Try again later.") }
        }
    }

    /** Xbox Live user token → an XSTS token for [relyingParty]. */
    private fun xsts(userToken: String, relyingParty: String): XblResp {
        val body = buildJsonObject {
            putJsonObject("Properties") {
                put("SandboxId", "RETAIL")
                putJsonArray("UserTokens") { add(userToken) }
            }
            put("RelyingParty", relyingParty)
            put("TokenType", "JWT")
        }.toString().toRequestBody(JSON)
        val req = xblHeaders(Request.Builder().url(XSTS_URL).post(body)).build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (r.code == 401) {
                val err = runCatching { json.decodeFromString(XblError.serializer(), text).XErr }.getOrNull()
                throw CloudException(
                    when (err) {
                        2148916233L -> "This Microsoft account has no Xbox profile yet. Sign in once at xbox.com to create one, then refresh."
                        2148916235L, 2148916236L, 2148916237L -> "Xbox Live isn't available in your country or region."
                        2148916238L -> "This is a child account. An adult in the Microsoft family needs to allow Xbox Live first."
                        else -> "Xbox Live didn't let this account in. Check it at xbox.com, then refresh."
                    },
                )
            }
            if (!r.isSuccessful) throw CloudException("Xbox Live didn't answer (HTTP ${r.code}). Try again later.")
            return json.decodeFromString(XblResp.serializer(), text)
        }
    }

    private fun xblHeaders(b: Request.Builder) = b
        .header("x-xbl-contract-version", "1")
        .header("Accept", "application/json")
        .header("Cache-Control", "no-cache")
        .header("Origin", "https://www.xbox.com")
        .header("Referer", "https://www.xbox.com/")

    /** XSTS token → an Xbox Cloud Gaming session token (Game Pass, else free-to-play only). */
    private fun streamLogin(xsts: String): GssvLogin {
        for (offering in listOf("xgpuweb", "xgpuwebf2p")) {
            val body = buildJsonObject { put("token", xsts); put("offeringId", offering) }.toString().toRequestBody(JSON)
            val req = Request.Builder().url("https://$offering.gssv-play-prod.xboxlive.com/v2/login/user").post(body)
                .header("x-gssv-client", "XboxComBrowser")
                .header("Cache-Control", "no-store, must-revalidate, no-cache")
                .build()
            val login = http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) null else runCatching { json.decodeFromString(GssvLogin.serializer(), r.body?.string().orEmpty()) }.getOrNull()
            }
            if (login != null && login.gsToken.isNotBlank()) return login
        }
        throw CloudException("Xbox Cloud Gaming isn't available to this account. It needs Game Pass Ultimate (or a free-to-play game) in a supported country.")
    }

    /** Product ids of the titles the account can stream. */
    private suspend fun titles(login: GssvLogin): List<String> {
        val regions = login.offeringSettings?.regions.orEmpty()
        val base = (regions.firstOrNull { it.isDefault } ?: regions.firstOrNull())?.baseUri?.trimEnd('/')
            ?: throw CloudException("Xbox Cloud Gaming returned no servers. Try again later.")
        val req = Request.Builder().url("$base/v2/titles")
            .header("Authorization", "Bearer ${login.gsToken}")
            .header("Accept", "application/json")
            .header("x-gssv-client", "XboxComBrowser")
            .build()
        repeat(3) {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw CloudException("Xbox Cloud Gaming didn't answer (HTTP ${r.code}). Try again later.")
                // 204: the list isn't ready yet.
                if (r.code != 204) {
                    val titles = json.decodeFromString(GssvTitles.serializer(), r.body?.string().orEmpty()).results
                    return titles.mapNotNull { t ->
                        val d = t.details ?: return@mapNotNull null
                        d.productId?.takeIf { d.hasEntitlement || d.isFreeInStore }
                    }.distinct()
                }
            }
            delay(1500)
        }
        throw CloudException("Xbox Cloud Gaming is still preparing your games. Try again in a moment.")
    }

    /** Names and pictures for [productIds], from the Game Pass catalogue. */
    private fun catalog(productIds: List<String>, market: String): List<CloudGame> {
        val language = Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
        val out = ArrayList<CloudGame>()
        productIds.chunked(100).forEach { batch ->
            val body = buildJsonObject { putJsonArray("Products") { batch.forEach { add(it) } } }.toString().toRequestBody(JSON)
            val req = Request.Builder()
                .url("$CATALOG_URL/v3/products?market=$market&language=$language&hydration=RemoteHighSapphire0")
                .post(body)
                .header("ms-cv", "0")
                .header("calling-app-name", "Xbox Cloud Gaming Web")
                .header("calling-app-version", "21.0.0")
                .build()
            val products = http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw CloudException("The Game Pass catalogue didn't answer (HTTP ${r.code}). Try again later.")
                json.decodeFromString(CatalogResp.serializer(), r.body?.string().orEmpty()).Products
            }
            batch.forEach { pid ->
                val p = products[pid] ?: return@forEach
                val title = p.ProductTitle?.ifBlank { null } ?: return@forEach
                out += CloudGame(
                    id = pid,
                    title = title,
                    boxArt = image(p.Image_Poster, 600),
                    banner = image(p.Image_TitledHero ?: p.Image_Hero, 1920),
                    hero = image(p.Image_Hero ?: p.Image_TitledHero, 1920),
                    service = ID,
                )
            }
        }
        return out.sortedBy { it.title.lowercase() }
    }

    private fun loadCache(): List<CloudGame> = runCatching {
        if (!cacheFile.exists() || prefs.getString("access", null) == null) emptyList()
        else json.decodeFromString(ListSerializer(CloudGame.serializer()), cacheFile.readText())
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------ streaming

    override fun appPackage(): String? = installedApp(context)

    /**
     * Starts streaming [g] on xbox.com/play, which starts the game straight away. The Xbox app is
     * used only when it takes the link (opening it without the game would be a step backwards).
     */
    override fun stream(g: CloudGame, browser: Boolean): StreamResult {
        val link = launchLink(g)
        val app = appPackage()
        if (app != null && !browser) {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(app)
            if (context.packageManager.queryIntentActivities(i, 0).isNotEmpty() && CloudService.start(context, i)) return StreamResult.Opened
        }
        return CloudService.openInBrowser(context, link)
    }

    override fun openApp(): Boolean = appPackage()?.let { CloudService.launchApp(context, it) } ?: false

    override fun webLink(g: CloudGame) = launchLink(g)

    companion object {
        private val EXTRA_LOGIN_KEYS = emptyList<String>()
        const val ID = "xcloud"
        private const val TAG = "GoDeckXcloud"
        private const val SIGNED_OUT = "signed-out"
        private const val UNAUTHORIZED = "unauthorized"

        /** Microsoft's client id for Xbox Cloud Gaming on the web (as used by Greenlight). */
        private const val CLIENT_ID = "1f907974-e22b-4810-a9de-d9647380c97e"
        private const val SCOPES = "xboxlive.signin openid profile offline_access"
        private const val DEVICE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
        private const val TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
        private const val USER_AUTH_URL = "https://user.auth.xboxlive.com/user/authenticate"
        private const val XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize"
        private const val GSSV_RELYING_PARTY = "http://gssv.xboxlive.com/"
        private const val XBL_RELYING_PARTY = "http://xboxlive.com"
        private const val CATALOG_URL = "https://catalog.gamepass.com"
        private val JSON = "application/json".toMediaType()

        /** The Xbox app (which streams cloud games too). */
        val APP_PACKAGES = listOf("com.microsoft.xboxone.smartglass", "com.microsoft.xboxone.smartglass.beta")

        fun installedApp(ctx: Context): String? = CloudService.installed(ctx, APP_PACKAGES)

        /** xbox.com's link that starts streaming a game. */
        fun launchLink(g: CloudGame): String {
            val slug = g.title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "game" }
            return "https://www.xbox.com/play/launch/$slug/${g.id}"
        }

        /** Microsoft's image server resizes on request. */
        private fun image(img: CatalogImage?, width: Int): String? {
            val url = img?.URL?.ifBlank { null } ?: return null
            val full = if (url.startsWith("//")) "https:$url" else url
            return if ('?' in full) full else "$full?w=$width&q=90"
        }
    }
}
