package com.godeck.launcher.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.IOException

/** One store copy of a cloud game (the same game can be owned on Steam, Epic, Xbox…). */
@Serializable
data class CloudVariant(val id: String, val store: String, val owned: Boolean = false, val selected: Boolean = false)

/** A game in the library of a cloud streaming service (GeForce NOW, Xbox Cloud Gaming). */
@Serializable
data class CloudGame(
    /** The service's id for the game: a UUID on GeForce NOW, the Microsoft Store product id on Xbox. */
    val id: String,
    val title: String,
    val boxArt: String? = null,
    val banner: String? = null,
    val hero: String? = null,
    val variants: List<CloudVariant> = emptyList(),
    /** Which [CloudService] the game streams from. */
    val service: String = GeForceNow.ID,
) {
    /** Library key: stable across store changes, so artwork, favourites and play time stick. */
    val key: String get() = "$service:$id"

    /** The copy GeForce NOW launches: the one picked in GFN, else an owned one, else the first. */
    val launchVariant: CloudVariant?
        get() = variants.firstOrNull { it.selected } ?: variants.firstOrNull { it.owned } ?: variants.firstOrNull()

    /** "Steam", "Epic Games Store"… for the copy that streams. */
    val storeLabel: String? get() = launchVariant?.store?.let(::storeName)

    /** "GeForce NOW", "Xbox Cloud Gaming". */
    val serviceName: String get() = serviceName(service)

    companion object {

        private val PREFIXES = listOf(GeForceNow.ID, XboxCloud.ID).map { "$it:" }

        /** The service's game id in a cloud game's library key, or null for other keys. */
        fun idOf(key: String): String? = PREFIXES.firstOrNull { key.startsWith(it) }?.let { key.removePrefix(it) }

        fun serviceName(service: String) = when (service) {
            XboxCloud.ID -> "Xbox Cloud Gaming"
            else -> "GeForce NOW"
        }

        fun storeName(store: String): String = when (store.uppercase()) {
            "STEAM" -> "Steam"
            "EPIC" -> "Epic Games Store"
            "XBOX" -> "Xbox"
            "UBISOFT", "UPLAY" -> "Ubisoft Connect"
            "EA", "EA_APP", "ORIGIN" -> "EA app"
            "GOG" -> "GOG"
            "BATTLENET", "BATTLE_NET" -> "Battle.net"
            "NONE" -> "Free to play"
            else -> store.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
    }
}

/** What the sign-in panel shows. */
sealed interface CloudSignIn {
    data object Idle : CloudSignIn
    data object Starting : CloudSignIn
    /** Waiting for the user to enter [code] at [url] (or open [qrUrl], which has the code in it). */
    data class Code(val code: String, val url: String, val qrUrl: String, val expiresAt: Long) : CloudSignIn
    data class Failed(val message: String) : CloudSignIn
}

/** The signed-in account. */
data class CloudAccount(val name: String)

/**
 * A service login as synced between devices: the newest sign-in (or sign-out, when [refresh] is
 * null) at [at] wins. [extra] holds anything else the service needs to reuse it (a device id).
 */
@Serializable
data class CloudLogin(
    val service: String,
    val at: Long,
    val name: String? = null,
    val refresh: String? = null,
    val extra: Map<String, String> = emptyMap(),
    /** The current token and when it expires: all there is for services without refresh tokens. */
    val access: String? = null,
    val expires: Long = 0L,
    /** When the tokens were last renewed: a renewal on one device reaches the others. */
    val tokensAt: Long = 0L,
) {
    val signedIn: Boolean get() = refresh != null || !access.isNullOrBlank()
}

class CloudException(message: String) : IOException(message)

enum class StreamResult { Opened, OpenedApp, Browser, Failed }

/** A cloud gaming service: sign-in, the user's library there, and starting a stream. */
interface CloudService {
    /** Short id, also the prefix of its games' library keys. */
    val id: String
    /** "GeForce NOW". */
    val name: String
    /** "NVIDIA". */
    val maker: String
    /** "NVIDIA account": what the sign-in page asks for. */
    val accountKind: String

    /** Null when signed out. */
    val account: StateFlow<CloudAccount?>
    val library: StateFlow<List<CloudGame>>
    val signIn: StateFlow<CloudSignIn>
    val syncing: StateFlow<Boolean>
    /** Why the last library refresh failed, or null. */
    val error: StateFlow<String?>

    /** Called when the user signs in or out, so the login is synced to their other devices. */
    var onLoginChange: (() -> Unit)?
    /** This device's login (or sign-out) for syncing; null if there's nothing to share. */
    fun exportLogin(): CloudLogin?
    /** Applies a login synced from another device if it's newer than this device's. */
    fun importLogin(login: CloudLogin)

    fun startSignIn()
    fun cancelSignIn()
    fun signOut()
    fun refreshLibrary()
    /** Refreshes when the library is more than [maxAgeMs] old. */
    fun refreshIfStale(maxAgeMs: Long = 60L * 60 * 1000)

    /** The service's installed Android app, if any. */
    fun appPackage(): String?
    /** Starts streaming [g]; [browser] skips the service's app. */
    fun stream(g: CloudGame, browser: Boolean = false): StreamResult
    fun openApp(): Boolean
    /** The game's page on the service's website. */
    fun webLink(g: CloudGame): String

    companion object {
        fun installed(ctx: Context, packages: List<String>): String? =
            packages.firstOrNull { runCatching { ctx.packageManager.getPackageInfo(it, 0) }.isSuccess }

        fun start(ctx: Context, i: Intent): Boolean =
            runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

        /** Opens [url] in Chrome (the browser cloud gaming sites support best), else the default browser. */
        fun openInBrowser(ctx: Context, url: String): StreamResult {
            val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            val chrome = installed(ctx, listOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev"))
            if (chrome != null && start(ctx, Intent(view).setPackage(chrome))) return StreamResult.Browser
            return if (start(ctx, view)) StreamResult.Browser else StreamResult.Failed
        }

        /** Opens [app]'s launcher entry. */
        fun launchApp(ctx: Context, app: String): Boolean {
            val pm = ctx.packageManager
            val launch = pm.getLaunchIntentForPackage(app) ?: pm.getLeanbackLaunchIntentForPackage(app) ?: return false
            return start(ctx, launch)
        }
    }
}

/** Login storage shared by the services, which keep it in their prefs under the same keys. */
internal object CloudLogins {
    /** The login in [prefs] (or when the user signed out), for syncing. */
    internal fun exportLogin(id: String, prefs: android.content.SharedPreferences, extraKeys: List<String>): CloudLogin? {
        val refresh = prefs.getString("refresh", null)
        val logoutAt = prefs.getLong("logout_at", 0L)
        val access = prefs.getString("access", null)
        // GeForce NOW's device sign-in comes without a refresh token: its tokens are the login.
        if (access != null && (refresh != null || access.isNotBlank())) {
            // Signed in before logins were synced: treat it as older than any new sign-in.
            val loginAt = prefs.getLong("login_at", 0L).takeIf { it > 0 }
                ?: 1L.also { prefs.edit().putLong("login_at", it).apply() }
            return CloudLogin(
                id, loginAt, prefs.getString("name", null), refresh,
                extraKeys.mapNotNull { k -> prefs.getString(k, null)?.let { k to it } }.toMap(),
                access = access.ifBlank { null }, expires = prefs.getLong("expires", 0L),
                tokensAt = prefs.getLong("tokens_at", 0L),
            )
        }
        return if (logoutAt > 0) CloudLogin(id, logoutAt) else null
    }

    /** Whether [l] is newer than this device's own sign-in or sign-out. */
    internal fun newerLogin(prefs: android.content.SharedPreferences, l: CloudLogin): Boolean {
        val loginAt = prefs.getLong("login_at", 0L)
        if (l.at > maxOf(loginAt, prefs.getLong("logout_at", 0L))) return true
        // The same sign-in with tokens another device renewed since (services may retire the old
        // ones once they're used, which would leave this device signed out).
        return l.signedIn && loginAt > 0 && l.at == loginAt && l.tokensAt > prefs.getLong("tokens_at", 0L)
    }

    /** Replaces the login in [prefs] with the synced [l]. */
    internal fun storeLogin(prefs: android.content.SharedPreferences, l: CloudLogin) {
        prefs.edit().clear().apply {
            // No token (or an expired one): the first use refreshes it from the synced refresh token.
            putString("access", l.access.orEmpty())
            l.refresh?.let { putString("refresh", it) }
            putLong("expires", if (l.access.isNullOrBlank()) 0L else l.expires)
            l.name?.let { putString("name", it) }
            for ((k, v) in l.extra) putString(k, v)
            putLong("login_at", l.at)
            putLong("tokens_at", l.tokensAt)
        }.apply()
    }
}
