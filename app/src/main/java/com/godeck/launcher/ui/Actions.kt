package com.godeck.launcher.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import com.godeck.launcher.GoDeckApp
import com.godeck.launcher.data.Game
import com.godeck.launcher.system.Power
import com.godeck.launcher.system.PowerResult
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Plays [game], or streams it if it's a cloud game. A cloud game on more than one service asks
 * which to stream from when [choose] (started from the Library's Streaming tab) or when it hasn't
 * been streamed yet; otherwise it streams from the service it was last streamed from.
 */
fun AppState.play(app: GoDeckApp, game: Game, browser: Boolean = false, choose: Boolean = false) {
    if (game.cloud != null) {
        if (game.clouds.size > 1 && (choose || game.meta.lastCloudService == null)) {
            chooseStreamService(app, game, browser)
            return
        }
        stream(app, game, browser, null)
        return
    }
    if (!app.repo.launch(game)) toast = "Couldn't launch ${game.name}"
}

private fun AppState.stream(app: GoDeckApp, game: Game, browser: Boolean, service: String?) {
    val c = game.clouds.firstOrNull { it.service == service } ?: game.lastCloud ?: return
    when (app.repo.stream(game, browser, c.service)) {
        com.godeck.launcher.data.StreamResult.Failed -> toast = "Couldn't stream ${game.name}"
        // The service's app opened but couldn't be sent to the game itself.
        com.godeck.launcher.data.StreamResult.OpenedApp -> toast = "Choose ${game.name} in ${c.serviceName}"
        else -> Unit
    }
}

/** Which service to stream a game on several services from. */
private fun AppState.chooseStreamService(app: GoDeckApp, game: Game, browser: Boolean) {
    val last = game.meta.lastCloudService
    options = OptionsMenu(
        title = "Stream ${game.name} with…",
        items = game.clouds.map { c ->
            OptionItem(c.serviceName + if (c.service == last) "  ·  Last used" else "", primary = c.service == last) {
                closeOverlays(); stream(app, game, browser, c.service)
            }
        } + OptionItem("Cancel", groupStart = true) { closeOverlays() },
    )
}

/** What a cloud service's Android app is called ("GeForce NOW", "the Xbox app"). */
fun appName(svc: com.godeck.launcher.data.CloudService): String =
    if (svc.id == com.godeck.launcher.data.XboxCloud.ID) "Xbox app" else svc.name

/** [fromStreaming]: opened from the Library's Streaming tab (Stream then asks which service). */
fun AppState.openGameOptions(app: GoDeckApp, game: Game, fromStreaming: Boolean = false) {
    val repo = app.repo
    options = OptionsMenu(
        title = game.name,
        items = buildList {
            add(OptionItem(if (game.cloud != null) "Stream" else "Play", primary = true) {
                closeOverlays(); play(app, game, choose = fromStreaming)
            })
            // With a service's app installed, Stream opens the app; the browser is the alternative.
            if (game.clouds.any { repo.cloudService(it.service)?.appPackage() != null }) add(OptionItem("Stream in browser") {
                closeOverlays(); play(app, game, browser = true, choose = fromStreaming)
            })
            add(OptionItem(if (game.favorite) "Remove from Favorites" else "Add to Favorites") {
                closeOverlays(); repo.toggleFavorite(game.packageName)
            })
            // Streaming tab: keep a cloud game at the top of the grid.
            if (game.cloud != null) add(OptionItem(if (game.streamPinned) "Unpin from top of Streaming" else "Pin to top of Streaming") {
                closeOverlays(); repo.toggleStreamPinned(game.packageName)
                toast = if (game.streamPinned) "Unpinned ${game.name}" else "Pinned ${game.name} to the top of Streaming"
            })
            // Pinned is for regular apps; games have Favorites.
            if (!game.isGame || game.pinned) add(OptionItem(if (game.pinned) "Unpin from Home" else "Pin to Home") {
                closeOverlays(); repo.togglePinned(game.packageName)
                toast = if (game.pinned) "Unpinned ${game.name}" else "Pinned ${game.name} to Home"
            })
            add(OptionItem("Add to Collection", submenu = true) { openCollectionPicker(app, game, fromStreaming) })
            add(OptionItem("Manage", submenu = true) { openManage(app, game, fromStreaming) })
            add(OptionItem("Change Artwork…") { push(Screen.Artwork(game.packageName)) })
            add(OptionItem("Properties…", groupStart = true) { push(Screen.Properties(game.packageName)) })
            add(OptionItem("Cancel", groupStart = true) { closeOverlays() })
        },
    )
}

/** Steam-style collection picker: tick/untick collections, or start a new one with this game. */
fun AppState.openCollectionPicker(app: GoDeckApp, game: Game, fromStreaming: Boolean = false) {
    val repo = app.repo
    val collections = repo.collections.value
    options = OptionsMenu(
        title = "Add ${game.name} to…",
        items = buildList {
            collections.forEach { c ->
                val inIt = game.packageName in c.packages
                add(OptionItem((if (inIt) "✓  " else "") + c.name) {
                    repo.toggleInCollection(c.id, game.packageName)
                    toast = if (inIt) "Removed from ${c.name}" else "Added to ${c.name}"
                    closeOverlays()
                })
            }
            add(OptionItem("New Collection…", groupStart = collections.isNotEmpty()) {
                newCollection(app, game.packageName)
            })
            add(OptionItem("Back", groupStart = true) { openGameOptions(app, game, fromStreaming) })
        },
    )
}

fun AppState.newCollection(app: GoDeckApp, firstPackage: String? = null) {
    prompt = TextPrompt(title = "New collection", placeholder = "Collection name", confirm = "Create") { name ->
        val c = app.repo.createCollection(name, firstPackage)
        toast = if (firstPackage != null) "Created ${c.name}" else "Created ${c.name}. Add games with Start › Add to Collection."
    }
}

private fun AppState.openManage(app: GoDeckApp, game: Game, fromStreaming: Boolean = false) {
    val repo = app.repo
    options = OptionsMenu(
        title = game.name,
        items = (if (game.cloud != null) emptyList() else listOf(
            OptionItem(if (game.isGame) "Not a game (move to Apps)" else "Mark as game") {
                closeOverlays(); repo.setGameOverride(game.packageName, !game.isGame)
            },
        )) + listOf(
            OptionItem("Hide from library") {
                closeOverlays(); repo.setHidden(game.packageName, true); toast = "${game.name} hidden. Unhide it in Settings › Library."
            },
            OptionItem("Reset artwork") { closeOverlays(); repo.resetArt(game.packageName) },
        ) + (if (game.cloud != null) game.clouds.mapNotNull { c ->
            // Streamed: there's nothing installed to manage, only the services' apps.
            repo.cloudService(c.service)?.takeIf { it.appPackage() != null }?.let { svc ->
                OptionItem("Open ${appName(svc)}") { closeOverlays(); svc.openApp() }
            }
        } else if (game.host != null) listOf(
            // Lives in another app: manage it there.
            OptionItem("Open ${game.host.label}") {
                closeOverlays()
                val pkg = com.godeck.launcher.data.Integrations.installedPackage(app, game.host)
                pkg?.let { app.packageManager.getLaunchIntentForPackage(it) }
                    ?.let { app.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    ?: run { toast = "${game.host.label} isn't installed" }
            },
        ) else listOf(
            OptionItem("Android app info") {
                closeOverlays()
                app.startActivity(
                    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${game.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            OptionItem("Uninstall") {
                closeOverlays()
                val info = runCatching { app.packageManager.getApplicationInfo(game.packageName, 0) }.getOrNull()
                val system = info != null && info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 &&
                    info.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
                if (system) {
                    // Built-in apps can't be uninstalled, only disabled from their app info page.
                    toast = "${game.name} is built into Android and can't be uninstalled"
                    runCatching {
                        app.startActivity(
                            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${game.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    return@OptionItem
                }
                runCatching {
                    app.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${game.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure { toast = "Couldn't start the uninstaller" }
            },
        )) + listOf(
            OptionItem("Back", groupStart = true) { openGameOptions(app, game, fromStreaming) },
        ),
    )
}

fun AppState.openPowerMenu(ctx: Context) {
    val scope = kotlinx.coroutines.MainScope()
    fun run(action: suspend () -> PowerResult, menuHint: String) {
        closeOverlays()
        scope.launch {
            when (action()) {
                PowerResult.Done -> Unit
                PowerResult.PowerMenuShown -> toast = menuHint
                PowerResult.NeedsSetup -> openPowerSetup(ctx)
            }
        }
    }
    options = OptionsMenu(
        title = "Power",
        items = buildList {
            add(OptionItem("Sleep") { run({ Power.sleep() }, "") })
            add(OptionItem("Restart") { run({ Power.restart() }, "Choose Restart") })
            add(OptionItem("Shut down") { run({ Power.shutDown() }, "Choose Power off") })
            // Only useful when GoDeck has replaced the stock launcher.
            if (Power.isDefaultHome(ctx) && Power.stockHome(ctx) != null) {
                add(OptionItem("Return Home", groupStart = true) {
                    closeOverlays()
                    if (!Power.openStockHome(ctx)) toast = "Couldn't find Android's home app"
                })
            }
            add(OptionItem("Cancel", groupStart = true) { closeOverlays() })
        },
    )
}

/** Shown when Sleep / Restart / Shut down need the accessibility service switched on first. */
fun AppState.openPowerSetup(ctx: Context) {
    options = OptionsMenu(
        title = "Turn on GoDeck power controls",
        items = listOf(
            OptionItem("Open Accessibility settings", primary = false) {
                closeOverlays()
                toast = "Installed apps › GoDeck power controls › On"
                Power.openServiceSettings(ctx)
            },
            OptionItem("Cancel", groupStart = true) { closeOverlays() },
        ),
    )
}

fun openPlayStore(ctx: Context) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=games&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(market) }.onFailure {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/games")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

// ------------------------------------------------------------------ formatting

fun formatPlayTime(ms: Long): String {
    val minutes = ms / 60_000
    return when {
        minutes < 1 -> "0 minutes"
        minutes < 120 -> "$minutes minutes"
        else -> String.format(Locale.US, "%.1f hours", ms / 3_600_000.0)
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> String.format(Locale.US, "%.0f MB", bytes / (1L shl 20).toDouble())
    else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}

fun formatLastPlayed(ts: Long, now: Long = System.currentTimeMillis()): String {
    if (ts <= 0) return "Never"
    val day = 24L * 60 * 60 * 1000
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = now
    cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
    cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
    val today = cal.timeInMillis
    return when {
        ts >= today -> "Today"
        ts >= today - day -> "Yesterday"
        else -> {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = ts }
            val sameYear = c.get(java.util.Calendar.YEAR) == java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            java.text.SimpleDateFormat(if (sameYear) "MMM d" else "MMM d, yyyy", Locale.getDefault()).format(java.util.Date(ts))
        }
    }
}
