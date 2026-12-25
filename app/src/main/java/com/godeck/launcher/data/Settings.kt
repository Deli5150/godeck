package com.godeck.launcher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How GoDeck lays itself out: a landscape handheld (the default) or a phone. */
@kotlinx.serialization.Serializable
enum class DeviceStyle(val label: String) { Handheld("Handheld"), Phone("Phone") }

/** Which controller's button symbols GoDeck shows. */
@kotlinx.serialization.Serializable
enum class GlyphStyle(val label: String, val description: String) {
    Xbox("Xbox", "A  B  X  Y, LB / RB"),
    PlayStation("PlayStation", "Cross, Circle, Square, Triangle, L1 / R1"),
    Nintendo("Nintendo", "B  A  Y  X, L / R, + and −. Labels as printed on a Nintendo controller"),
    Universal("Universal", "Shows which of the four face buttons to press, like Steam"),
}

/** How the Home screen is laid out. */
@kotlinx.serialization.Serializable
enum class HomeStyle(val label: String, val description: String) {
    Classic("Steam Deck", "Recent games row with shelves below. GoDeck's own layout"),
    Ps5("PS5", "Row of game tiles across the top, big art with Play underneath"),
    XboxSeries("Xbox Series", "Large recent tiles with rows of pins below"),
    Blades("Xbox 360 Blades", "Coloured blades you flip through with left and right"),
    Psp("PSP", "Category bar with a list running up and down, over moving waves"),
    Vita("PS Vita", "Pages of round bubbles over your game's art"),
    Switch("Switch", "One row of large square tiles with round shortcuts underneath"),
    WiiU("Wii U", "Pages of rounded tiles on a light grid, with round shortcuts along the bottom"),
}

@kotlinx.serialization.Serializable
data class SettingsState(
    val sgdbApiKey: String = "",
    /** Steam profile (link, custom name or SteamID64) and Xbox gamertag, for the profile page. */
    val steamProfile: String = "",
    val xboxGamertag: String = "",
    val autoFetchArt: Boolean = true,
    val use24hClock: Boolean = false,
    val libraryShowsAllApps: Boolean = false,
    val homeShowsAllApps: Boolean = false,
    val sortMode: SortMode = SortMode.Alphabetical,
    val profileName: String = "Player",
    val hasAvatar: Boolean = false,
    val avatarVersion: Int = 0,
    /** Physical Back button opens quick access instead of going back. */
    val backOpensMenus: Boolean = true,
    val autoCheckUpdates: Boolean = true,
    val betaUpdates: Boolean = true,
    /** Optional Reddit "installed app" client ID, used when Reddit blocks anonymous requests. */
    val redditClientId: String = "",
    /** Per device (never synced): landscape handheld layout, or phone layout with rotation and a dock. */
    val deviceStyle: DeviceStyle = DeviceStyle.Handheld,
    /** Phone style only: switch to the controller UI (button hints, no dock) while a controller is used. */
    val controllerUi: Boolean = true,
    /** Per device: which album the Media screen shows ("" = default for the device style). */
    val mediaAlbum: String = "",
    /** Per device: the gallery app "Open gallery" launches ("" = ask when there's more than one). */
    val galleryApp: String = "",
    /** Quick access › Plugins › SteamDB: live player counts on game pages. */
    val steamDbPlugin: Boolean = false,
    /** Controller button symbols shown throughout GoDeck. */
    val glyphStyle: GlyphStyle = GlyphStyle.Xbox,
    /** Home screen layout. */
    val homeStyle: HomeStyle = HomeStyle.Classic,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsState> = _state.asStateFlow()
    val value: SettingsState get() = _state.value

    private fun load() = SettingsState(
        sgdbApiKey = prefs.getString("sgdb_key", "").orEmpty(),
        xboxGamertag = prefs.getString("xbox_gamertag", "").orEmpty(),
        steamProfile = prefs.getString("steam_profile", "").orEmpty(),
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
        redditClientId = prefs.getString("reddit_client", "").orEmpty(),
        deviceStyle = runCatching { DeviceStyle.valueOf(prefs.getString("device_style", null)!!) }.getOrDefault(DeviceStyle.Handheld),
        controllerUi = prefs.getBoolean("controller_ui", true),
        mediaAlbum = prefs.getString("media_album", "").orEmpty(),
        galleryApp = prefs.getString("gallery_app", "").orEmpty(),
        steamDbPlugin = prefs.getBoolean("plugin_steamdb", false),
        glyphStyle = runCatching { GlyphStyle.valueOf(prefs.getString("glyph_style", null)!!) }.getOrDefault(GlyphStyle.Xbox),
        homeStyle = runCatching { HomeStyle.valueOf(prefs.getString("home_style", null)!!) }.getOrDefault(HomeStyle.Classic),
    )

    /** Called after a user change is saved (used by cloud sync). */
    var onChange: (() -> Unit)? = null

    fun update(block: (SettingsState) -> SettingsState) = write(block(_state.value), notify = true)

    /** Replaces everything with settings from another device without echoing the change back. */
    fun importFrom(s: SettingsState) =
        // Device style belongs to this device, not the account: keep the local choice.
        write(
            s.copy(
                deviceStyle = value.deviceStyle, controllerUi = value.controllerUi,
                mediaAlbum = value.mediaAlbum, galleryApp = value.galleryApp,
            ),
            notify = false,
        )

    private fun write(s: SettingsState, notify: Boolean) {
        prefs.edit()
            .putString("sgdb_key", s.sgdbApiKey)
            .putString("xbox_gamertag", s.xboxGamertag)
            .putString("steam_profile", s.steamProfile)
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
            .putString("reddit_client", s.redditClientId)
            .putString("device_style", s.deviceStyle.name)
            .putBoolean("controller_ui", s.controllerUi)
            .putString("media_album", s.mediaAlbum)
            .putString("gallery_app", s.galleryApp)
            .putBoolean("plugin_steamdb", s.steamDbPlugin)
            .putString("glyph_style", s.glyphStyle.name)
            .putString("home_style", s.homeStyle.name)
            .apply()
        val changed = s != _state.value
        _state.value = s
        if (notify && changed) onChange?.invoke()
    }
}
