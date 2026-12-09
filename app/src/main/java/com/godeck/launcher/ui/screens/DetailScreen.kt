package com.godeck.launcher.ui.screens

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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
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

private enum class DetailTab(val label: String) { Activity("Activity"), Artwork("Artwork"), Info("Game Info") }

@Composable
fun DetailScreen(pkg: String) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg }
    if (game == null) {
        // Uninstalled while we were looking at it.
        LaunchedEffect(Unit) { state.pop() }
        return
    }
    var tab by rememberSaveable { mutableStateOf(DetailTab.Activity) }
    val memory = rememberFocusMemory("detail:$pkg", "play")
    val pager = rememberPageScroller()
    val screenH = windowHeight()

    ScreenHints(Hint(Glyph.Options, "Options"), Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
    GamepadHandler { btn ->
        when (btn) {
            Btn.Start -> { state.openGameOptions(app, game); true }
            Btn.Y -> { app.repo.toggleFavorite(pkg); true }
            Btn.L1 -> { tab = DetailTab.entries[(tab.ordinal + 2) % 3]; true }
            Btn.R1 -> { tab = DetailTab.entries[(tab.ordinal + 1) % 3]; true }
            else -> false
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF262A31), Color(0xFF16191E))))
            .verticalScroll(pager.scroll),
    ) {
      Column(Modifier.pageUpper(pager)) {
        // ------------------------------------------------------------------ hero + logo
        DetailHero(game, game.meta.logoPlacement)

        // ------------------------------------------------------------------ action row
        Row(
            Modifier.fillMaxWidth().padding(start = 27.dp, end = 27.dp, top = 16.dp).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayButton(Modifier.remembered(memory, "play")) { state.play(app, game) }
            Spacer(Modifier.width(16.dp))
            Stat("Size on Disk", formatSize(game.sizeBytes))
            Spacer(Modifier.width(22.dp))
            Stat("Last Played", formatLastPlayed(game.lastPlayed))
            Spacer(Modifier.width(22.dp))
            Stat("Play Time", formatPlayTime(game.playTimeMs))
            Spacer(Modifier.weight(1f))
            SquareButton(Modifier.remembered(memory, "fav"), onClick = { app.repo.toggleFavorite(pkg) }) {
                Icon(
                    if (game.favorite) Icons.Default.Star else Icons.Default.StarBorder, "Favorite",
                    tint = if (game.favorite) Color(0xFFFFC83D) else Color.White, modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            SquareButton(Modifier.remembered(memory, "gear"), onClick = { state.openGameOptions(app, game) }) {
                Icon(Icons.Default.Settings, "Options", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

      }

      // Tabs + their content page up under the top bar when focused, like Big Picture.
      Column(
          Modifier
              .pageAnchor(pager)
              .pageLower(pager)
              .heightIn(min = screenH - 52.dp),
      ) {
        // ------------------------------------------------------------------ tabs
        Row(
            Modifier.fillMaxWidth().padding(top = 28.dp).focusRestorer().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            DetailTab.entries.forEach { t ->
                CapsTab(
                    t.label, selected = t == tab,
                    modifier = Modifier.remembered(memory, "tab:${t.name}"),
                    onFocus = { tab = t },
                    onClick = { tab = t },
                )
            }
        }

        // ------------------------------------------------------------------ tab content
        Column(Modifier.fillMaxWidth().padding(horizontal = 27.dp, vertical = 20.dp).padding(bottom = 50.dp)) {
            when (tab) {
                DetailTab.Activity -> ActivityTab(game)
                DetailTab.Artwork -> ArtworkTab(game) { type -> state.push(Screen.Artwork(pkg, type)) }
                DetailTab.Info -> InfoTab(game)
            }
        }
      }
    }
    PageTopScrim(pager)
    }
}

@Composable
private fun PlayButton(modifier: Modifier, onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Row(
        modifier
            .size(width = 209.dp, height = 47.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(
                if (focused) Brush.horizontalGradient(listOf(Color(0xFF7FE05F), Deck.Play))
                else Brush.horizontalGradient(listOf(Deck.Play, Deck.PlayDark)),
            )
            .deckFocus(RoundedCornerShape(2.dp), ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(18.dp))
        Text("Play", fontSize = 17.sp, color = Color.White, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(label.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 16.sp, color = Color.White)
    }
}

@Composable
private fun SquareButton(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val (src, focused) = rememberFocusState()
    Box(
        modifier
            .size(48.dp)
            .background(if (focused) Deck.Hover else Deck.IconButton, RoundedCornerShape(2.dp))
            .deckFocus(RoundedCornerShape(2.dp), interactionSource = src, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ActivityTab(game: Game) {
    Text("Activity", fontSize = 17.sp, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
    val sessions = game.meta.sessions.sortedByDescending { it.start }
    if (sessions.isEmpty()) {
        Box(
            Modifier.fillMaxWidth().height(37.dp).background(Deck.PanelField, RoundedCornerShape(2.dp)).padding(horizontal = 9.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                if (game.lastPlayed > 0) "Last played ${formatLastPlayed(game.lastPlayed)}. Sessions launched from GoDeck will appear here…"
                else "You haven't played this yet. Press A on Play to start…",
                fontSize = 15.sp, fontStyle = FontStyle.Italic, color = Deck.TextMuted,
            )
        }
    } else {
        val fmt = remember { SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()) }
        Column(Modifier.fillMaxWidth().background(Deck.PanelRaised, RoundedCornerShape(2.dp))) {
            sessions.take(10).forEach { s ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(fmt.format(Date(s.start)), fontSize = 14.sp, color = Deck.TextSoft, modifier = Modifier.weight(1f))
                    Text(formatPlayTime(s.durationMs), fontSize = 14.sp, color = Deck.TextMuted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Last two weeks: ${formatPlayTime(game.lastTwoWeeksMs())}",
            fontSize = 12.sp, color = Deck.TextMuted,
        )
    }
}

@Composable
private fun ArtworkTab(game: Game, onEdit: (ArtType) -> Unit) {
    Text("Artwork", fontSize = 17.sp, color = Color.White, modifier = Modifier.padding(bottom = 4.dp))
    Text(
        "Press A on any slot to choose artwork from SteamGridDB.",
        fontSize = 12.sp, color = Deck.TextMuted, modifier = Modifier.padding(bottom = 12.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.focusGroup()) {
        ArtSlot("Capsule", Modifier.width(100.dp).aspectRatio(2f / 3f), { onEdit(ArtType.Capsule) }) { CapsuleArt(game) }
        ArtSlot("Wide Capsule", Modifier.width(214.dp).aspectRatio(920f / 430f), { onEdit(ArtType.Wide) }) { WideArt(game) }
        ArtSlot("Hero", Modifier.width(240.dp).aspectRatio(1920f / 620f), { onEdit(ArtType.Hero) }) { HeroArt(game) }
        ArtSlot("Logo", Modifier.width(180.dp).aspectRatio(16f / 9f), { onEdit(ArtType.Logo) }) {
            Box(Modifier.fillMaxSize().background(Color(0xFF0B0F14)).padding(10.dp)) { LogoArt(game, Modifier.fillMaxSize(), textSize = 18) }
        }
    }
}

@Composable
private fun ArtSlot(label: String, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column {
        Box(modifier.deckFocus(RoundedCornerShape(2.dp), scaleOnFocus = 1.04f, onClick = onClick).clip(RoundedCornerShape(2.dp))) {
            content()
        }
        Spacer(Modifier.height(6.dp))
        Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted)
    }
}

@Composable
private fun InfoTab(game: Game) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val date = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    Text("Game Info", fontSize = 17.sp, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
    Column(Modifier.fillMaxWidth().background(Deck.PanelRaised, RoundedCornerShape(2.dp)).padding(vertical = 6.dp)) {
        listOf(
            "Name" to game.name,
            "Package" to game.packageName,
            "Version" to (game.versionName ?: "—"),
            "Installed" to date.format(Date(game.installTime)),
            "Updated" to date.format(Date(game.updateTime)),
            "Size on disk" to formatSize(game.sizeBytes),
            "Category" to if (game.isGame) "Game" else "App",
            "SteamGridDB ID" to (game.meta.sgdbGameId?.toString() ?: "Not matched"),
        ).forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp)) {
                Text(k.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextMuted, modifier = Modifier.width(160.dp))
                Text(v, fontSize = 14.sp, color = Deck.TextSoft)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    com.godeck.launcher.ui.components.DeckButton("View in Play Store", onClick = {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${game.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    })
}


/** The game page's hero with its logo at [placement]; shared with the logo position editor. */
@Composable
fun DetailHero(game: Game, placement: LogoPlacement, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(272.dp)) {
        HeroArt(game, Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.2f to Color.Transparent, 1f to Color.Transparent),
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
    }
}
