package com.godeck.launcher.data

import android.graphics.drawable.Drawable
import kotlinx.serialization.Serializable

/** The four artwork slots, matching the asset types SteamGridDB serves. */
enum class ArtType(val label: String, val sgdbPath: String) {
    /** Vertical 600x900 "capsule" used in grids and shelves. */
    Capsule("Capsule", "grids"),
    /** Horizontal 920x430 capsule used for the focused tile on Home. */
    Wide("Wide Capsule", "grids"),
    /** Full-bleed 1920x620 background used on Home and the game page. */
    Hero("Hero", "heroes"),
    /** Transparent logo drawn over the hero. */
    Logo("Logo", "logos"),
}

/** Everything we remember about an app between launches. Persisted as JSON. */
@Serializable
data class AppMeta(
    val packageName: String,
    val capsuleUrl: String? = null,
    val wideUrl: String? = null,
    val heroUrl: String? = null,
    val logoUrl: String? = null,
    val sgdbGameId: Int? = null,
    /** True once we've attempted an automatic SteamGridDB match, so we don't keep retrying. */
    val autoArtTried: Boolean = false,
    val favorite: Boolean = false,
    /** When the app was pinned to Home's "Pinned" shelf (0 = not pinned). */
    val pinnedAt: Long = 0L,
    /** Cloud games: when the game was pinned to the top of the Library's Streaming tab (0 = not pinned). */
    val streamPinnedAt: Long = 0L,
    /** Cloud games on more than one service: the service it was last streamed from. */
    val lastCloudService: String? = null,
    val hidden: Boolean = false,
    /** null = follow Android's game category; true/false = user override. */
    val isGameOverride: Boolean? = null,
    val customName: String? = null,
    val lastPlayed: Long = 0L,
    val playTimeMs: Long = 0L,
    /** Recent sessions (start epoch ms, duration ms) for "last two weeks". */
    val sessions: List<Session> = emptyList(),
    /** Where the logo sits on the hero: horizontal/vertical bias (-1..1) and size multiplier. */
    val logoX: Float = LogoPlacement.Default.x,
    val logoY: Float = LogoPlacement.Default.y,
    val logoScale: Float = LogoPlacement.Default.scale,
) {
    val logoPlacement: LogoPlacement get() = LogoPlacement(logoX, logoY, logoScale)

    fun art(type: ArtType): String? = when (type) {
        ArtType.Capsule -> capsuleUrl
        ArtType.Wide -> wideUrl
        ArtType.Hero -> heroUrl
        ArtType.Logo -> logoUrl
    }

    fun withArt(type: ArtType, url: String?): AppMeta = when (type) {
        ArtType.Capsule -> copy(capsuleUrl = url)
        ArtType.Wide -> copy(wideUrl = url)
        ArtType.Hero -> copy(heroUrl = url)
        ArtType.Logo -> copy(logoUrl = url)
    }
}

/** Logo position on the hero, as alignment biases (-1 = left/top, 1 = right/bottom) plus size. */
data class LogoPlacement(val x: Float, val y: Float, val scale: Float) {
    companion object {
        val Default = LogoPlacement(0f, 0.15f, 1f)

        /** Steam-style pinned spots, cycled with Y in the editor. */
        val Presets = listOf(
            "Center" to Default,
            "Bottom left" to LogoPlacement(-1f, 1f, 0.8f),
            "Upper left" to LogoPlacement(-1f, -1f, 0.8f),
            "Upper center" to LogoPlacement(0f, -1f, 0.8f),
            "Bottom center" to LogoPlacement(0f, 1f, 0.8f),
        )
    }
}

/** A user-made group of games, shown as its own Library tab (like Steam collections). */
@Serializable
data class GameCollection(
    val id: String,
    val name: String,
    val packages: List<String> = emptyList(),
)

@Serializable
data class Session(val start: Long, val durationMs: Long)

/** An installed, launchable app joined with its metadata. */
data class Game(
    val packageName: String,
    val label: String,
    /** Pre-rendered icon art; null when the app has no loadable icon. */
    val art: IconArt?,
    val isGameByCategory: Boolean,
    val installTime: Long,
    val updateTime: Long,
    val versionName: String?,
    val sizeBytes: Long,
    val meta: AppMeta,
    /** Set for games that live in another app (GameNative, DroidDeck) and launch through it. */
    val host: Integration? = null,
    /** Set for games streamed from a cloud service (GeForce NOW, Xbox); they aren't installed. */
    val cloud: CloudGame? = null,
    /**
     * Every service's copy of a cloud game, when the same game is in more than one signed-in
     * service's library (they're shown as one game). [cloud] is the first of them.
     */
    val clouds: List<CloudGame> = listOfNotNull(cloud),
) {
    /** The copy to stream by default: the service it was last streamed from, else the first. */
    val lastCloud: CloudGame? get() = clouds.firstOrNull { it.service == meta.lastCloudService } ?: cloud

    val name: String get() = meta.customName?.takeIf { it.isNotBlank() } ?: label
    val isGame: Boolean get() = meta.isGameOverride ?: isGameByCategory
    val favorite: Boolean get() = meta.favorite
    val pinned: Boolean get() = meta.pinnedAt > 0
    /** Pinned to the top of the Streaming tab. */
    val streamPinned: Boolean get() = meta.streamPinnedAt > 0
    val lastPlayed: Long get() = meta.lastPlayed
    val playTimeMs: Long get() = meta.playTimeMs

    fun lastTwoWeeksMs(now: Long = System.currentTimeMillis()): Long {
        val cutoff = now - 14L * 24 * 60 * 60 * 1000
        return meta.sessions.filter { it.start >= cutoff }.sumOf { it.durationMs }
    }
}

enum class SortMode(val label: String) {
    Alphabetical("Alphabetical"),
    LastPlayed("Last Played"),
    PlayTime("Hours Played"),
    InstallDate("Date Installed"),
    Size("Size on Disk"),
}
