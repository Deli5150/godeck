package com.godeck.launcher.data

import android.net.Uri

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.util.concurrent.TimeUnit

/** Everything that follows the user between devices. */
@Serializable
private data class SyncBundle(
    val version: Int = 1,
    val updatedAt: Long,
    val settings: SettingsState,
    val library: List<AppMeta>,
    val collections: List<GameCollection> = emptyList(),
    val hasAvatar: Boolean = false,
    /** Community artwork sources per game (subreddits, Steam Community, web pages). */
    val sources: Map<String, List<com.godeck.launcher.data.community.ArtSource>> = emptyMap(),
    /** Pictures imported as game artwork, uploaded alongside the bundle. */
    val customArt: List<SyncedArt> = emptyList(),
    /** Streaming service logins (and sign-outs), newest per service. */
    val logins: List<CloudLogin> = emptyList(),
)

/** One imported picture: which game and slot it's for, and its file in the sync folder. */
@Serializable
private data class SyncedArt(val pkg: String, val type: ArtType, val file: String)

sealed interface SyncState {
    data object SignedOut : SyncState
    data class SignedIn(
        val email: String,
        val lastSync: Long,
        val busy: Boolean = false,
        val error: String? = null,
        /** Google needs the user to approve access again (e.g. the 7-day test-mode grant expired). */
        val needsReauth: Boolean = false,
    ) : SyncState
}

/**
 * Google sign-in + sync to the app's private Drive folder ("appDataFolder"): invisible in the
 * user's Drive, readable only by GoDeck. Conflicts are resolved last-writer-wins on the whole
 * bundle, except play statistics, which are merged (see [GameRepository.importMeta]).
 */
class CloudSync(
    private val context: Context,
    private val settings: Settings,
    private val repo: GameRepository,
    private val extras: com.godeck.launcher.data.community.GameExtrasRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("cloud_sync", Context.MODE_PRIVATE)
    // coerceInputValues: an option added in a newer version (an unknown enum value) falls back to its default.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val lock = Mutex()

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<SyncState> = _state.asStateFlow()

    private var pushJob: Job? = null

    init {
        settings.onChange = { markDirty() }
        extras.onLocalChange = { markDirty() }
        repo.onLocalChange = { markDirty() }
        for (svc in repo.cloud) svc.onLoginChange = { markDirty() }
    }

    /**
     * The newest login per streaming service: this device's, or one synced from another device.
     * Kept so a push never drops another device's login this device doesn't use.
     */
    /** This device's own logins, to notice when one changed since the last push. */
    private fun loginsSignature(): String = json.encodeToString(repo.cloud.mapNotNull { it.exportLogin() })

    private fun mergedLogins(remote: List<CloudLogin> = emptyList()): List<CloudLogin> {
        val known = runCatching {
            json.decodeFromString<List<CloudLogin>>(prefs.getString("logins", null) ?: "[]")
        }.getOrDefault(emptyList())
        val all = known + remote + repo.cloud.mapNotNull { it.exportLogin() }
        val newest = all.groupBy { it.service }.values.map { l -> l.maxWith(compareBy({ it.at }, { it.tokensAt })) }
        prefs.edit().putString("logins", json.encodeToString(newest)).apply()
        return newest
    }

    private fun initialState(): SyncState {
        val email = prefs.getString("email", null) ?: return SyncState.SignedOut
        return SyncState.SignedIn(email, prefs.getLong("last_sync", 0L))
    }

    private val signedIn get() = _state.value is SyncState.SignedIn

    private fun update(block: (SyncState.SignedIn) -> SyncState.SignedIn) {
        (_state.value as? SyncState.SignedIn)?.let { _state.value = block(it) }
    }

    // ---------------------------------------------------------------- sign-in

    private val request: AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(SCOPE_APPDATA), Scope("email")))
        .build()

    /**
     * Step one of signing in. Returns a PendingIntent for Google's account picker / consent
     * screen when the user has to choose, or null when access was granted without UI (then
     * sign-in already finished).
     */
    suspend fun beginSignIn(): PendingIntent? {
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        if (result.hasResolution()) return result.pendingIntent
        finishSignIn(result)
        return null
    }

    /** Step two: the result Intent from Google's consent screen. */
    suspend fun completeSignIn(data: Intent?) {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        finishSignIn(result)
    }

    private suspend fun finishSignIn(result: AuthorizationResult) = withContext(Dispatchers.IO) {
        // Called from the UI; the network calls below must not run on the main thread.
        val token = result.accessToken ?: error("Google didn't return an access token")
        val email = fetchEmail(token)
        val firstTimeHere = prefs.getString("email", null) != email
        prefs.edit().putString("email", email).apply()
        _state.value = SyncState.SignedIn(email, prefs.getLong("last_sync", 0L))
        // A fresh sign-in on this device restores from the cloud if a copy exists.
        sync(preferRemote = firstTimeHere)
    }

    fun signOut() {
        pushJob?.cancel()
        prefs.edit().clear().apply()
        _state.value = SyncState.SignedOut
    }

    /** A token without UI, or null if Google needs the user to approve again. */
    private suspend fun token(): String? {
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        if (result.hasResolution()) {
            update { it.copy(needsReauth = true) }
            return null
        }
        update { it.copy(needsReauth = false) }
        return result.accessToken
    }

    private fun fetchEmail(token: String): String {
        val req = Request.Builder().url("https://www.googleapis.com/oauth2/v3/userinfo").bearer(token).build()
        return http.newCall(req).execute().use { r ->
            val body = r.checkOk().body?.string().orEmpty()
            json.parseToJsonElement(body).jsonObject["email"]?.jsonPrimitive?.content ?: "Google account"
        }
    }

    // ---------------------------------------------------------------- triggers

    /** Something changed locally: push a few seconds later (changes are batched). */
    private fun markDirty() {
        prefs.edit().putLong("dirty_at", System.currentTimeMillis()).apply()
        if (!signedIn) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(PUSH_DELAY_MS)
            sync()
        }
    }

    /** On launch / resume: pick up changes from other devices, at most every few minutes. */
    fun onResumed() {
        if (!signedIn) return
        if (System.currentTimeMillis() - prefs.getLong("last_check", 0L) < RESUME_INTERVAL_MS) return
        scope.launch { sync() }
    }

    fun syncNow() {
        scope.launch { sync() }
    }

    // ---------------------------------------------------------------- sync

    private suspend fun sync(preferRemote: Boolean = false) = lock.withLock {
        if (!signedIn) return@withLock
        update { it.copy(busy = true, error = null) }
        try {
            var token = token() ?: return@withLock
            val remote = try {
                findFile(token, BUNDLE_NAME)
            } catch (e: AuthExpired) {
                // Play services handed back a cached token that has expired: drop it, get a new one.
                runCatching { GoogleAuthUtil.clearToken(context, token) }
                token = token() ?: return@withLock
                findFile(token, BUNDLE_NAME)
            }
            val lastSync = prefs.getLong("last_sync", 0L)
            val dirtyAt = prefs.getLong("dirty_at", 0L)
            val remoteAt = remote?.updatedAt ?: 0L
            // A login signed in, out or renewed here since the last push (including logins from
            // before they were synced) counts as a local change.
            val localChanged = dirtyAt > lastSync || loginsSignature() != prefs.getString("pushed_logins", null)
            val remoteChanged = remote != null && remoteAt > lastSync

            when {
                remote == null -> push(token, null)
                preferRemote -> pull(token, remote)
                localChanged && remoteChanged -> if (dirtyAt >= remoteAt) push(token, remote) else pull(token, remote)
                localChanged -> push(token, remote)
                remoteChanged -> pull(token, remote)
            }
            prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
            update { it.copy(lastSync = prefs.getLong("last_sync", 0L)) }
        } catch (e: Exception) {
            Log.w(TAG, "sync failed", e)
            update { it.copy(error = "Sync failed: ${describe(e)}") }
        } finally {
            update { it.copy(busy = false) }
        }
    }

    private suspend fun push(token: String, existing: DriveFile?) {
        // Another device synced since this one last did: keep its streaming logins (the rest of
        // its bundle loses to this device's newer changes).
        if (existing != null && existing.updatedAt > prefs.getLong("last_sync", 0L)) {
            runCatching { json.decodeFromString<SyncBundle>(String(download(token, existing.id))).logins }
                .getOrNull()?.let { remote ->
                    val logins = mergedLogins(remote)
                    for (svc in repo.cloud) logins.firstOrNull { it.service == svc.id }?.let(svc::importLogin)
                }
        }
        val now = System.currentTimeMillis()
        val avatar = repo.avatarFile
        val library = repo.exportMeta()
        // Imported pictures: upload each one that's new or changed since the last sync.
        val customArt = ArrayList<SyncedArt>()
        for (m in library) for (t in ArtType.entries) {
            val url = m.art(t)?.takeIf { it.startsWith("file:") } ?: continue
            val file = File(Uri.parse(url).path ?: continue)
            if (!file.exists()) continue
            val name = "art-${m.packageName}-${t.name}.${file.extension.ifBlank { "jpg" }}"
            val sig = "${file.length()}:${file.lastModified()}"
            if (prefs.getString("up:$name", null) != sig) {
                val existingArt = findFile(token, name)
                upload(token, existingArt?.id, name, "application/octet-stream", file.readBytes(), now)
                prefs.edit().putString("up:$name", sig).apply()
            }
            customArt += SyncedArt(m.packageName, t, name)
        }
        val bundle = SyncBundle(
            updatedAt = now,
            settings = settings.value,
            library = library,
            collections = repo.collections.value,
            hasAvatar = settings.value.hasAvatar && avatar.exists(),
            sources = extras.exportSources(),
            customArt = customArt,
            logins = mergedLogins(),
        )
        upload(token, existing?.id, BUNDLE_NAME, "application/json", json.encodeToString(bundle).toByteArray(), now)
        prefs.edit().putString("pushed_logins", loginsSignature()).apply()
        if (bundle.hasAvatar) {
            val avatarRemote = findFile(token, AVATAR_NAME)
            upload(token, avatarRemote?.id, AVATAR_NAME, "application/octet-stream", avatar.readBytes(), now)
        }
        prefs.edit().putLong("last_sync", now).apply()
    }

    private suspend fun pull(token: String, remote: DriveFile) {
        val bundle = json.decodeFromString<SyncBundle>(String(download(token, remote.id)))
        if (bundle.hasAvatar) {
            findFile(token, AVATAR_NAME)?.let { f ->
                repo.avatarFile.writeBytes(download(token, f.id))
            }
        }
        val local = settings.value
        settings.importFrom(
            bundle.settings.copy(
                hasAvatar = bundle.hasAvatar,
                // Bump so the UI reloads the avatar image from disk.
                avatarVersion = local.avatarVersion + 1,
            ),
        )
        repo.importMeta(bundle.library)
        repo.importCollections(bundle.collections)
        if (bundle.sources.isNotEmpty()) extras.importSources(bundle.sources)
        // Imported pictures from the other device: download any that are new or changed.
        val applied = ArrayList<Triple<String, ArtType, String>>()
        for (a in bundle.customArt) {
            val remoteFile = findFile(token, a.file) ?: continue
            val local = File(repo.customArtDir, "${a.pkg}-${a.type.name}-sync.${a.file.substringAfterLast('.', "jpg")}")
            if (!local.exists() || prefs.getLong("down:${a.file}", 0L) != remoteFile.updatedAt) {
                // Replace any other picture this device had for the same slot.
                repo.customArtDir.listFiles { f -> f.name.startsWith("${a.pkg}-${a.type.name}-") && f != local }?.forEach { it.delete() }
                local.writeBytes(download(token, remoteFile.id))
                prefs.edit().putLong("down:${a.file}", remoteFile.updatedAt).apply()
            }
            applied += Triple(a.pkg, a.type, Uri.fromFile(local).toString())
        }
        repo.applySyncedArt(applied)
        // Streaming logins: sign in (or out) where another device did so more recently.
        val logins = mergedLogins(bundle.logins)
        for (svc in repo.cloud) logins.firstOrNull { it.service == svc.id }?.let(svc::importLogin)
        prefs.edit().putLong("last_sync", bundle.updatedAt).putLong("dirty_at", 0L).apply()
    }

    // ---------------------------------------------------------------- Drive REST (v3)

    private data class DriveFile(val id: String, val updatedAt: Long)

    private fun findFile(token: String, name: String): DriveFile? {
        val url = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder" +
            "&fields=files(id,name,appProperties,modifiedTime)&q=" +
            java.net.URLEncoder.encode("name='$name' and trashed=false", "UTF-8")
        val req = Request.Builder().url(url).bearer(token).build()
        val body = http.newCall(req).execute().use { it.checkOk().body?.string().orEmpty() }
        val f = json.parseToJsonElement(body).jsonObject["files"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
        val at = (f["appProperties"] as? JsonObject)?.get("updatedAt")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        return DriveFile(f["id"]!!.jsonPrimitive.content, at)
    }

    private fun upload(token: String, id: String?, name: String, mime: String, bytes: ByteArray, updatedAt: Long) {
        val meta = buildJsonObject {
            put("name", name)
            if (id == null) putJsonArray("parents") { add(JsonPrimitive("appDataFolder")) }
            putJsonObject("appProperties") { put("updatedAt", updatedAt.toString()) }
        }.toString()
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(meta.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .addPart(bytes.toRequestBody(mime.toMediaType()))
            .build()
        val base = "https://www.googleapis.com/upload/drive/v3/files"
        val req = Request.Builder()
            .url(if (id == null) "$base?uploadType=multipart" else "$base/$id?uploadType=multipart")
            .bearer(token)
            .method(if (id == null) "POST" else "PATCH", body as RequestBody)
            .build()
        http.newCall(req).execute().use { it.checkOk() }
    }

    private fun download(token: String, id: String): ByteArray {
        val req = Request.Builder().url("https://www.googleapis.com/drive/v3/files/$id?alt=media").bearer(token).build()
        return http.newCall(req).execute().use { it.checkOk().body?.bytes() ?: ByteArray(0) }
    }

    private fun Request.Builder.bearer(token: String) = header("Authorization", "Bearer $token")

    private class AuthExpired : Exception("Google sign-in expired")

    private fun Response.checkOk(): Response {
        if (code == 401) throw AuthExpired()
        if (!isSuccessful) error("Google returned $code")
        return this
    }

    companion object {
        /** A readable reason for a sign-in failure. */
        fun describe(e: Throwable): String = when {
            e is com.google.android.gms.common.api.ApiException && e.statusCode == 10 ->
                "this GoDeck build isn't registered with Google (signing key mismatch)"
            e is com.google.android.gms.common.api.ApiException && e.statusCode == 16 -> "cancelled"
            e is com.google.android.gms.common.api.ApiException && e.statusCode == 7 -> "no internet connection"
            e is com.google.android.gms.common.api.ApiException -> "Google error ${e.statusCode}"
            !e.message.isNullOrBlank() -> e.message!!
            else -> e.javaClass.simpleName
        }

        private const val TAG = "GoDeckSync"
        private const val SCOPE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        private const val BUNDLE_NAME = "godeck-sync.json"
        private const val AVATAR_NAME = "godeck-avatar.img"
        private const val PUSH_DELAY_MS = 5_000L
        private const val RESUME_INTERVAL_MS = 3L * 60 * 1000
    }
}
