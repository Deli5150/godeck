package com.godeck.launcher.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.util.Log
import com.godeck.launcher.BuildConfig
import com.godeck.launcher.GoDeckApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** A GoDeck release published on GitHub that carries an installable APK. */
data class ReleaseInfo(
    val tag: String,
    val version: String,
    val title: String,
    val notes: String,
    val prerelease: Boolean,
    val apkUrl: String,
    val apkSize: Long,
    val pageUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    /** Android must allow GoDeck to install apps before the update can continue. */
    data class NeedsPermission(val release: ReleaseInfo) : UpdateState
    data class Installing(val release: ReleaseInfo) : UpdateState
    data class Failed(val message: String, val release: ReleaseInfo? = null) : UpdateState
}

class Updater(private val context: Context, private val settings: Settings) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val dir = File(context.cacheDir, "updates")

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Fires once per newly found version so the UI can show a toast. */
    private val _announce = MutableStateFlow<ReleaseInfo?>(null)
    val announce: StateFlow<ReleaseInfo?> = _announce.asStateFlow()
    fun announced() { _announce.value = null }

    val currentVersion: String = BuildConfig.VERSION_NAME
    private var job: Job? = null

    /** Called on launch / resume: checks at most every few hours, and only if enabled. */
    fun autoCheck() {
        if (!settings.value.autoCheckUpdates) return
        val last = prefs.getLong("last_check", 0L)
        if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) return
        check(manual = false)
    }

    fun check(manual: Boolean = true) {
        if (job?.isActive == true) return
        job = scope.launch { runCheck(manual) }
    }

    /** One check against GitHub; also used by the background worker. */
    suspend fun runCheck(manual: Boolean) {
        if (manual) _state.value = UpdateState.Checking
        runCatching { latestRelease() }
            .onSuccess { latest ->
                prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
                if (latest != null && compareVersions(latest.version, currentVersion) > 0) {
                    // Don't drop an install that's already in progress.
                    val cur = _state.value
                    if (cur !is UpdateState.Downloading && cur !is UpdateState.Installing) _state.value = UpdateState.Available(latest)
                    if (prefs.getString("announced", null) != latest.tag) {
                        prefs.edit().putString("announced", latest.tag).apply()
                        _announce.value = latest
                        // A system notification, so it's seen even while you're in a game.
                        UpdateNotifier.post(context, latest)
                    }
                } else {
                    _state.value = UpdateState.UpToDate(System.currentTimeMillis())
                    UpdateNotifier.cancel(context)
                }
            }
            .onFailure {
                Log.w(TAG, "update check failed", it)
                if (manual) _state.value = UpdateState.Failed("Couldn't reach GitHub. Check your connection and try again.")
            }
    }

    private fun latestRelease(): ReleaseInfo? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=20")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "GoDeck-Updater")
            .build()
        val body = http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("GitHub returned ${r.code}")
            r.body?.string().orEmpty()
        }
        val betas = settings.value.betaUpdates
        return json.decodeFromString<List<GhRelease>>(body)
            .asSequence()
            .filter { !it.draft && (betas || !it.prerelease) }
            .mapNotNull { r ->
                val apk = r.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: return@mapNotNull null
                ReleaseInfo(
                    tag = r.tag,
                    version = r.tag.removePrefix("v"),
                    title = r.name?.takeIf { it.isNotBlank() } ?: r.tag,
                    notes = r.body.orEmpty(),
                    prerelease = r.prerelease,
                    apkUrl = apk.url,
                    apkSize = apk.size,
                    pageUrl = r.htmlUrl,
                )
            }
            .maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
    }

    /** Downloads the release (if needed) and hands it to Android's package installer. */
    fun install(release: ReleaseInfo) {
        if (job?.isActive == true && _state.value is UpdateState.Downloading) return
        job = scope.launch {
            if (!context.packageManager.canRequestPackageInstalls()) {
                _state.value = UpdateState.NeedsPermission(release)
                openInstallPermission()
                return@launch
            }
            try {
                val apk = download(release)
                _state.value = UpdateState.Installing(release)
                commit(apk)
            } catch (e: Exception) {
                Log.w(TAG, "update failed", e)
                _state.value = UpdateState.Failed("Download failed: ${e.message ?: "unknown error"}", release)
            }
        }
    }

    fun openInstallPermission() {
        runCatching {
            context.startActivity(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** After the user returns from the "install unknown apps" screen. */
    fun onResumed() {
        val s = _state.value
        if (s is UpdateState.NeedsPermission && context.packageManager.canRequestPackageInstalls()) install(s.release)
        else autoCheck()
    }

    private suspend fun download(release: ReleaseInfo): File {
        dir.mkdirs()
        val target = File(dir, "GoDeck-${release.tag}.apk")
        dir.listFiles()?.filter { it != target }?.forEach { it.delete() }
        if (target.exists() && release.apkSize > 0 && target.length() == release.apkSize) return target

        _state.value = UpdateState.Downloading(release, 0f)
        val req = Request.Builder().url(release.apkUrl).header("User-Agent", "GoDeck-Updater").build()
        val part = File(dir, target.name + ".part")
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("server returned ${r.code}")
            val body = r.body ?: error("empty response")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastEmit = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0 && done - lastEmit > 128 * 1024) {
                            lastEmit = done
                            _state.value = UpdateState.Downloading(release, (done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }
        if (!part.renameTo(target)) error("couldn't save the update")
        return target
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("godeck.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val pending = PendingIntent.getBroadcast(
                context, id,
                Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    internal fun onInstallResult(status: Int, message: String?) {
        val release = (_state.value as? UpdateState.Installing)?.release
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> Unit // Android restarts GoDeck with the new version.
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                _state.value = release?.let { UpdateState.Available(it) } ?: UpdateState.Idle
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                _state.value = UpdateState.Failed(
                    "This update was signed differently from the installed GoDeck. Uninstall GoDeck, then install the new version from GitHub.",
                    release,
                )
            else -> _state.value = UpdateState.Failed("Install failed: ${message ?: "error $status"}", release)
        }
    }

    @Serializable
    private data class GhRelease(
        @SerialName("tag_name") val tag: String,
        val name: String? = null,
        val body: String? = null,
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        @SerialName("html_url") val htmlUrl: String = "",
        val assets: List<GhAsset> = emptyList(),
    )

    @Serializable
    private data class GhAsset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val size: Long = 0,
    )

    companion object {
        private const val TAG = "GoDeckUpdater"
        private const val CHECK_INTERVAL_MS = 60L * 60 * 1000

        /**
         * Semantic-version comparison: "0.2.0" > "0.2.0-beta.3" > "0.2.0-beta.2" > "0.1.9".
         * Returns a positive number when [a] is newer than [b].
         */
        fun compareVersions(a: String, b: String): Int {
            fun split(v: String): Pair<List<Int>, List<String>> {
                val clean = v.trim().removePrefix("v").substringBefore('+')
                val core = clean.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
                val pre = if ('-' in clean) clean.substringAfter('-').split('.') else emptyList()
                return core to pre
            }
            val (ca, pa) = split(a)
            val (cb, pb) = split(b)
            for (i in 0 until maxOf(ca.size, cb.size)) {
                val d = ca.getOrElse(i) { 0 }.compareTo(cb.getOrElse(i) { 0 })
                if (d != 0) return d
            }
            if (pa.isEmpty() || pb.isEmpty()) return pb.size.compareTo(0) - pa.size.compareTo(0)
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val x = pa.getOrNull(i) ?: return -1
                val y = pb.getOrNull(i) ?: return 1
                val xi = x.toIntOrNull(); val yi = y.toIntOrNull()
                val d = if (xi != null && yi != null) xi.compareTo(yi) else x.compareTo(y)
                if (d != 0) return d
            }
            return 0
        }
    }
}

/** Receives PackageInstaller results for self-updates. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val app = context.applicationContext as? GoDeckApp ?: return
        app.updater.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
