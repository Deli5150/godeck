package com.godeck.launcher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsState(
    val sgdbApiKey: String = "",
    val autoFetchArt: Boolean = true,
    val use24hClock: Boolean = false,
    val libraryShowsAllApps: Boolean = false,
    val homeShowsAllApps: Boolean = false,
    val sortMode: SortMode = SortMode.Alphabetical,
    val profileName: String = "Player",
    val hasAvatar: Boolean = false,
    val avatarVersion: Int = 0,
    /** Physical Back button: press opens the main menu, double-press opens quick access. */
    val backOpensMenus: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val betaUpdates: Boolean = true,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsState> = _state.asStateFlow()
    val value: SettingsState get() = _state.value

    private fun load() = SettingsState(
        sgdbApiKey = prefs.getString("sgdb_key", "").orEmpty(),
        autoFetchArt = prefs.getBoolean("auto_art", true),
        use24hClock = prefs.getBoolean("clock24", false),
        libraryShowsAllApps = prefs.getBoolean("lib_all", false),
        homeShowsAllApps = prefs.getBoolean("home_all", false),
        sortMode = runCatching { SortMode.valueOf(prefs.getString("sort", null)!!) }.getOrDefault(SortMode.Alphabetical),
        profileName = prefs.getString("profile_name", "Player").orEmpty(),
        hasAvatar = prefs.getBoolean("has_avatar", false),
        avatarVersion = prefs.getInt("avatar_v", 0),
        backOpensMenus = prefs.getBoolean("back_menus", true),
        autoCheckUpdates = prefs.getBoolean("auto_update", true),
        betaUpdates = prefs.getBoolean("beta_updates", true),
    )

    fun update(block: (SettingsState) -> SettingsState) {
        val s = block(_state.value)
        prefs.edit()
            .putString("sgdb_key", s.sgdbApiKey)
            .putBoolean("auto_art", s.autoFetchArt)
            .putBoolean("clock24", s.use24hClock)
            .putBoolean("lib_all", s.libraryShowsAllApps)
            .putBoolean("home_all", s.homeShowsAllApps)
            .putString("sort", s.sortMode.name)
            .putString("profile_name", s.profileName)
            .putBoolean("has_avatar", s.hasAvatar)
            .putInt("avatar_v", s.avatarVersion)
            .putBoolean("back_menus", s.backOpensMenus)
            .putBoolean("auto_update", s.autoCheckUpdates)
            .putBoolean("beta_updates", s.betaUpdates)
            .apply()
        _state.value = s
    }
}
