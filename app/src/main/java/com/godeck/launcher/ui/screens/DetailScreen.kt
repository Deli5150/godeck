package com.godeck.launcher.ui.screens

import com.godeck.launcher.ui.theme.skinRing
import com.godeck.launcher.ui.theme.skinBackdrop
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.ArtType
import com.godeck.launcher.data.Game
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.HeroArt
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.LogoArt
import com.godeck.launcher.ui.components.WideArt
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.formatLastPlayed
import com.godeck.launcher.ui.formatPlayTime
import com.godeck.launcher.ui.formatSize
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.play
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.ui.components.ButtonGlyph
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.launch
import com.godeck.launcher.data.community.ArtItem
import com.godeck.launcher.ui.components.ArtViewer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import com.godeck.launcher.data.LogoPlacement
import androidx.compose.ui.BiasAlignment
import com.godeck.launcher.ui.components.pageAnchor
import com.godeck.launcher.ui.components.PageTopScrim
import com.godeck.launcher.ui.components.pageLower
import com.godeck.launcher.ui.components.pageUpper
import com.godeck.launcher.ui.components.rememberPageScroller
import com.godeck.launcher.ui.components.windowHeight
import androidx.compose.foundation.layout.heightIn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DetailTab(val label: String) { Activity("Activity"), Achievements("Achievements"), Artwork("Artwork"), Info("Game Info") }

@Composable
fun DetailScreen(pkg: String, fromStreaming: Boolean = false) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg }
    if (game == null) {
        // Uninstalled while we were looking at it.
        LaunchedEffect(Unit) { state.pop() }
        return
    }
    var tabState by rememberSaveable { mutableStateOf(DetailTab.Activity) }
    // Games from GameNative / DroidDeck show their achievements instead of Play Store activity.
    // Community artwork is only for games; apps get Activity and Info.
    val tabs = when {
        game.host != null || game.cloud != null -> listOf(DetailTab.Achievements, DetailTab.Artwork, DetailTab.Info)
        game.isGame -> listOf(DetailTab.Activity, DetailTab.Artwork, DetailTab.Info)
        else -> listOf(DetailTab.Activity, DetailTab.Info)
    }
    val tab = if (tabState in tabs) tabState else tabs.first()
    fun shiftTab(d: Int) { tabState = tabs[(tabs.indexOf(tab) + d + tabs.size) % tabs.size] }
    // Community artwork viewer (full screen over the page) and the store/community data.
    var viewer by remember(pkg) { mutableStateOf<Pair<List<ArtItem>, Int>?>(null) }
    val memory = rememberFocusMemory("detail:$pkg", "play", enabled = viewer == null)
    val extras by app.extras.flow(pkg).collectAsState()
    var loadingExtras by remember(pkg) { mutableStateOf(true) }
    LaunchedEffect(pkg) { app.extras.refresh(pkg, game.name); loadingExtras = false }
    val scope = rememberCoroutineScope()
    val feed = remember(pkg) { ArtFeed(app.extras, scope) }
    val pager = rememberPageScroller()
    val screenH = windowHeight()

    if (viewer != null) ScreenHints(Hint(Glyph.Options, "Options"), Hint(Glyph.Y, "Hide UI"), Hint(Glyph.B, "Back"))
    else ScreenHints(Hint(Glyph.Options, "Options"), Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
    // Artwork tab: jump back to the top of the grid (View button, or the on-screen button).
    val artTop = remember { androidx.compose.ui.focus.FocusRequester() }
    fun jumpToTop() {
        runCatching { artTop.requestFocus() }
        // After focus has moved (which scrolls the chip into view), settle the page on the tabs.
        scope.launch { androidx.compose.runtime.withFrameNanos { }; pager.toSection() }
    }
    GamepadHandler(enabled = viewer == null) { btn ->
        when (btn) {
            Btn.Select -> if (tab == DetailTab.Artwork) { jumpToTop(); true } else false
            Btn.Start -> { state.openGameOptions(app, game, fromStreaming); true }
            Btn.Y -> { app.repo.toggleFavorite(pkg); true }
            Btn.L1 -> { shiftTab(-1); pager.toSection(); true }
            Btn.R1 -> { shiftTab(1); pager.toSection(); true }
            else -> false
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .skinBackdrop(Brush.verticalGradient(listOf(Deck.PanelRaised, androidx.compose.ui.graphics.lerp(Deck.Bg, Deck.PanelRaised, 0.4f))))
            // Stop above the floating bottom bar so focused items scroll fully into view.
            .padding(bottom = com.godeck.launcher.ui.bottomBarSpace())
            .verticalScroll(pager.scroll),
    ) {
      Column(Modifier.pageUpper(pager)) {
        // ------------------------------------------------------------------ hero + logo
        val settings by app.settings.state.collectAsState()
        DetailHero(game, game.meta.logoPlacement) {
            // SteamDB plugin: players on Steam now, bottom right of the artwork.
            if (settings.steamDbPlugin && game.isGame) {
                com.godeck.launcher.ui.PlayerCountBadge(
                    pkg, extras.store?.title?.ifBlank { null } ?: extras.play?.title?.ifBlank { null } ?: game.name,
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp).remembered(memory, "players"),
                )
            }
        }

        // ------------------------------------------------------------------ action row
        val favButton = @Composable {
            SquareButton(Modifier.remembered(memory, "fav"), onClick = { app.repo.toggleFavorite(pkg) }) {
                Icon(
                    if (game.favorite) Icons.Default.Star else Icons.Default.StarBorder, "Favorite",
                    tint = if (game.favorite) Color(0xFFFFC83D) else Deck.Text, modifier = Modifier.size(22.dp),
                )
            }
        }
        val gearButton = @Composable {
            SquareButton(Modifier.remembered(memory, "gear"), onClick = { state.openGameOptions(app, game, fromStreaming) }) {
                Icon(Icons.Default.Settings, "Options", tint = Deck.Text, modifier = Modifier.size(22.dp))
            }
        }
        if (LocalDeviceUi.current.portrait) {
            // Phone held upright: Play and the buttons on one line, the stats underneath.
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp).focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { PlayButton(Modifier.remembered(memory, "play"), stream = game.cloud != null) { state.play(app, game, choose = fromStreaming) } }
                Spacer(Modifier.width(10.dp))
                favButton()
                Spacer(Modifier.width(10.dp))
                gearButton()
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WhereStat(game)
                Stat("Last Played", formatLastPlayed(game.lastPlayed))
                Stat("Play Time", formatPlayTime(game.playTimeMs))
            }
        } else Row(
            Modifier.fillMaxWidth().padding(start = 27.dp, end = 27.dp, top = 16.dp).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayButton(Modifier.remembered(memory, "play"), stream = game.cloud != null) { state.play(app, game, choose = fromStreaming) }
            Spacer(Modifier.width(16.dp))
            WhereStat(game)
            Spacer(Modifier.width(22.dp))
            Stat("Last Played", formatLastPlayed(game.lastPlayed))
            Spacer(Modifier.width(22.dp))
            Stat("Play Time", formatPlayTime(game.playTimeMs))
            Spacer(Modifier.weight(1f))
            favButton()
            Spacer(Modifier.width(10.dp))
            gearButton()
        }

      }

      // Tabs + their content page up under the top bar when focused, like Big Picture.
      Column(
          Modifier
              .pageAnchor(pager)
              .pageLower(pager)
              .heightIn(min = screenH - 52.dp),
      ) {
        // ------------------------------------------------------------------ tabs (L1 / R1 only)
        // The tabs aren't D-pad focusable: L1/R1 switch them, and Down goes straight into the content.
        val portrait = LocalDeviceUi.current.portrait
        val side = if (portrait) 16.dp else 27.dp
        Row(
            Modifier.fillMaxWidth().padding(top = if (portrait) 20.dp else 28.dp, start = side, end = side),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ButtonGlyph(Glyph.L1, Modifier.clickable { shiftTab(-1); pager.toSection() })
            // Slides sideways when the tabs don't all fit.
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).focusProperties { canFocus = false },
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                tabs.forEach { t ->
                    CapsTab(
                        if (t == DetailTab.Info && !game.isGame) "App Info" else t.label,
                        selected = t == tab, solidSelected = true,
                        modifier = Modifier.focusProperties { canFocus = false },
                        onClick = { tabState = t; pager.toSection() },
                    )
                }
            }
            ButtonGlyph(Glyph.R1, Modifier.clickable { shiftTab(1); pager.toSection() })
        }

        // ------------------------------------------------------------------ tab content
        Column(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 20.dp).padding(bottom = 50.dp)) {
            when (tab) {
                DetailTab.Activity -> GameActivityTab(game, extras, loadingExtras)
                DetailTab.Achievements -> AchievementsTab(game, extras, loadingExtras)
                DetailTab.Artwork -> CommunityArtTab(
                    pkg, extras, loadingExtras, feed,
                    // Remembered so closing the viewer returns to the piece you were looking at.
                    tileModifier = { item -> Modifier.remembered(memory, "art:${item.id}") },
                    topFocus = artTop,
                ) { list, i -> viewer = list to i }
                DetailTab.Info -> if (game.host != null || game.cloud != null) HostGameInfoTab(game, extras, loadingExtras) else GameInfoTab(game, extras, loadingExtras)
            }
        }
      }
    }
    PageTopScrim(pager)
    val scrolledDown = with(androidx.compose.ui.platform.LocalDensity.current) { pager.scroll.value > pager.targetPx + 300.dp.toPx() }
    androidx.compose.animation.AnimatedVisibility(
        visible = tab == DetailTab.Artwork && viewer == null && scrolledDown,
        enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 27.dp, bottom = com.godeck.launcher.ui.bottomBarSpace() + 18.dp),
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xE6343A44))
                .clickable { jumpToTop() }
                .padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ButtonGlyph(Glyph.View)
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.KeyboardArrowUp, null, tint = Deck.Text, modifier = Modifier.size(22.dp))
            Text("Top", fontSize = 14.sp, color = Deck.Text, fontWeight = FontWeight.Medium)
        }
    }
    viewer?.let { (list, i) ->
        ArtViewer(
            list, i, pkg,
            onIndex = { viewer = list to it },
            onClose = {
                // Return focus to the last piece viewed (the D-pad may have paged past the one opened).
                // Compose briefly puts focus on the first tile when the viewer goes away, so keep
                // requesting the right tile for a few frames rather than relying on focus memory.
                val key = "art:${list[i].id}"
                memory.key = key
                viewer = null
                scope.launch {
                    repeat(4) {
                        androidx.compose.runtime.withFrameNanos { }
                        runCatching { memory.requester(key).requestFocus() }
                    }
                }
            },
        )
    }
    }
}

/** Where the game runs: its size on disk, the app it plays in, or the service it streams from. */
@Composable
private fun WhereStat(game: Game) = when {
    // Several services: their logos, since the names side by side don't fit next to the other stats.
    game.clouds.size > 1 -> Stat("Streams on") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in game.clouds) ServiceLogo(c.service, 22.dp)
        }
    }
    game.cloud != null -> Stat("Streams on", game.cloud.serviceName)
    game.host != null -> Stat("Plays in", game.host.label)
    else -> Stat("Size on Disk", formatSize(game.sizeBytes))
}

@Composable
private fun PlayButton(modifier: Modifier, stream: Boolean = false, onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Row(
        modifier
            .then(if (LocalDeviceUi.current.portrait) Modifier.fillMaxWidth().height(47.dp) else Modifier.size(width = 209.dp, height = 47.dp))
            .then(if (focused && com.godeck.launcher.ui.theme.Skin.current != com.godeck.launcher.ui.theme.Skin.SteamDeck) Modifier.skinRing(true, com.godeck.launcher.ui.theme.Skin.current.buttonShape) else Modifier)
            .clip(com.godeck.launcher.ui.theme.Skin.current.buttonShape)
            .background(
                if (focused) Brush.horizontalGradient(listOf(androidx.compose.ui.graphics.lerp(Deck.Play, Color.White, 0.3f), Deck.Play))
                else Brush.horizontalGradient(listOf(Deck.Play, Deck.PlayDark)),
            )
            .deckFocus(com.godeck.launcher.ui.theme.Skin.current.buttonShape, ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (stream) Icons.Default.Cloud else Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(18.dp))
        Text(if (stream) "Stream" else "Play", fontSize = 17.sp, color = Color.White, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Stat(label: String, value: String) = Stat(label) { Text(value, fontSize = 16.sp, color = Deck.Text) }

@Composable
private fun Stat(label: String, value: @Composable () -> Unit) {
    Column {
        Text(label.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(4.dp))
        value()
    }
}

@Composable
private fun SquareButton(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val (src, focused) = rememberFocusState()
    Box(
        modifier
            .size(48.dp)
            .background(if (focused) Deck.Hover else Deck.IconButton, if (com.godeck.launcher.ui.theme.Skin.current.pill) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(maxOf(2.dp, com.godeck.launcher.ui.theme.Skin.current.buttonCorner)))
            .deckFocus(if (com.godeck.launcher.ui.theme.Skin.current.pill) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(maxOf(2.dp, com.godeck.launcher.ui.theme.Skin.current.buttonCorner)), interactionSource = src, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The game page's hero with its logo at [placement]; shared with the logo position editor. */
@Composable
fun DetailHero(
    game: Game,
    placement: LogoPlacement,
    modifier: Modifier = Modifier,
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
) {
    Box(modifier.fillMaxWidth().height(if (LocalDeviceUi.current.portrait) 230.dp + com.godeck.launcher.ui.LocalTopInset.current else 272.dp)) {
        HeroArt(game, Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Deck.Scrim.copy(alpha = if (Deck.Light) 0.75f else 0.3f), 0.2f to Color.Transparent, 1f to Color.Transparent),
            ),
        )
        // Inset so a logo pinned to an edge clears the top bar and the screen edges.
        Box(Modifier.fillMaxSize().padding(start = 27.dp, end = 27.dp, top = 44.dp, bottom = 14.dp)) {
            LogoArt(
                game,
                Modifier
                    .align(BiasAlignment(placement.x, placement.y))
                    .width((300 * placement.scale).dp)
                    .height((170 * placement.scale).dp),
                textSize = (44 * placement.scale).toInt(),
            )
        }
        overlay()
    }
}
