package com.godeck.launcher.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.Game
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.FocusMemory
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.HeroArt
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.WideArt
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck

private enum class HomeShelf(val label: String) { Favorites("Favorites"), Added("Recently Added"), MostPlayed("Most Played") }

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val loaded by app.repo.loaded.collectAsState()
    val settings by app.settings.state.collectAsState()

    val visible = remember(all) { all.filter { !it.meta.hidden } }
    val games = remember(visible, settings.homeShowsAllApps) {
        val g = visible.filter { it.isGame }
        // Brand-new devices may not have anything tagged as a game yet; show apps rather than nothing.
        if (settings.homeShowsAllApps || g.isEmpty()) visible else g
    }
    val recent = remember(games) {
        games.sortedWith(compareByDescending<Game> { it.lastPlayed }.thenByDescending { it.installTime }).take(15)
    }

    var expandedIndex by rememberSaveable { mutableIntStateOf(0) }
    var heroPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var shelf by rememberSaveable { mutableStateOf(HomeShelf.Favorites) }
    var focusedPkg by remember { mutableStateOf<String?>(null) }

    val memory = rememberFocusMemory("home", recent.firstOrNull()?.let { "recent:${it.packageName}" })
    val heroGame = recent.firstOrNull { it.packageName == heroPkg } ?: recent.getOrNull(expandedIndex) ?: recent.firstOrNull()
    val rowState = rememberLazyListState()

    ScreenHints(Hint(Glyph.Options, "Options"), Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
    GamepadHandler { btn ->
        val g = all.firstOrNull { it.packageName == focusedPkg }
        when (btn) {
            Btn.Start -> { if (g != null) state.openGameOptions(app, g); g != null }
            Btn.Y -> { state.push(Screen.Library()); true }
            else -> false
        }
    }

    LaunchedEffect(expandedIndex) {
        if (recent.isNotEmpty()) rowState.animateScrollToItem(expandedIndex.coerceIn(0, recent.lastIndex))
    }

    Box(Modifier.fillMaxSize().background(Deck.Bg)) {
        // ------------------------------------------------------------------ hero background
        AnimatedContent(
            targetState = heroGame,
            transitionSpec = { fadeIn(tween(300, easing = EaseOutCubic)) togetherWith fadeOut(tween(300, delayMillis = 60)) },
            contentKey = { it?.packageName },
            label = "hero",
        ) { g ->
            if (g != null) HeroArt(g, Modifier.fillMaxSize(), alignment = Alignment.Center)
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.25f),
                    0.25f to Color.Transparent,
                    0.55f to Color.Transparent,
                    0.82f to Deck.Bg.copy(alpha = 0.75f),
                    1f to Deck.Bg,
                ),
            ),
        )

        // ------------------------------------------------------------------ content
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(198.dp))
            Text(
                "Recent Games",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Deck.TextSoft,
                modifier = Modifier.padding(start = 23.dp, bottom = 12.dp),
            )

            if (recent.isEmpty()) {
                EmptyHome(loaded)
            } else {
                LazyRow(
                    state = rowState,
                    modifier = Modifier.fillMaxWidth().height(180.dp).focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(start = 17.dp, end = 400.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(recent, key = { _, g -> g.packageName }) { i, g ->
                        RecentTile(
                            game = g,
                            expanded = i == expandedIndex,
                            memory = memory,
                            onFocus = {
                                expandedIndex = i; heroPkg = g.packageName; focusedPkg = g.packageName
                            },
                            onClick = { state.push(Screen.Detail(g.packageName)) },
                            onLong = { state.openGameOptions(app, g) },
                        )
                    }
                }
                val g = recent.getOrNull(expandedIndex)
                if (g != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        g.name, fontSize = 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 21.dp).width(380.dp),
                    )
                    Row(Modifier.padding(start = 21.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccessTime, null, tint = Deck.TextMuted, modifier = Modifier.size(10.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(recentSubtitle(g), fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted)
                    }
                } else Spacer(Modifier.height(36.dp))
            }

            // ------------------------------------------------------------------ section tabs
            Spacer(Modifier.height(2.dp))
            Row(
                Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            ) {
                HomeShelf.entries.forEach { s ->
                    CapsTab(
                        s.label, selected = false, pill = false,
                        modifier = Modifier.remembered(memory, "tab:${s.name}"),
                        onFocus = { shelf = s },
                        onClick = { shelf = s },
                    )
                }
            }
            Spacer(Modifier.height(22.dp))

            // ------------------------------------------------------------------ shelf
            val shelfGames = remember(games, shelf) {
                when (shelf) {
                    HomeShelf.Favorites -> games.filter { it.favorite }
                    HomeShelf.Added -> games.sortedByDescending { it.installTime }.take(20)
                    HomeShelf.MostPlayed -> games.filter { it.playTimeMs > 0 }.sortedByDescending { it.playTimeMs }.take(20)
                }
            }
            Box(Modifier.fillMaxWidth().background(Deck.Bg).padding(bottom = 60.dp)) {
                if (shelfGames.isEmpty()) {
                    Text(
                        when (shelf) {
                            HomeShelf.Favorites -> "Press Start on a game and choose \"Add to Favorites\"."
                            HomeShelf.MostPlayed -> "Play something and it will show up here."
                            HomeShelf.Added -> "Nothing installed yet."
                        },
                        color = Deck.TextMuted, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp).padding(start = 23.dp),
                    )
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().height(190.dp).focusRestorer().focusGroup(),
                        contentPadding = PaddingValues(horizontal = 23.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        itemsIndexed(shelfGames, key = { _, g -> "shelf:" + g.packageName }) { _, g ->
                            Box(
                                Modifier
                                    .size(width = 114.dp, height = 170.dp)
                                    .remembered(memory, "shelf:${shelf.name}:${g.packageName}")
                                    .deckFocus(
                                        scaleOnFocus = 1.06f,
                                        onFocus = { heroPkg = g.packageName; focusedPkg = g.packageName },
                                        onLongClick = { state.openGameOptions(app, g) },
                                    ) { state.push(Screen.Detail(g.packageName)) }
                                    .shadow(8.dp, RoundedCornerShape(2.dp))
                                    .clip(RoundedCornerShape(2.dp)),
                            ) {
                                CapsuleArt(g)
                                if (g.favorite && shelf != HomeShelf.Favorites) FavoriteBadge()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentTile(
    game: Game,
    expanded: Boolean,
    memory: FocusMemory,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLong: () -> Unit,
) {
    val w by animateDpAsState(if (expanded) 377.dp else 114.dp, tween(220, easing = EaseOutCubic), label = "w")
    val h by animateDpAsState(if (expanded) 178.dp else 170.dp, tween(220, easing = EaseOutCubic), label = "h")
    Box(
        Modifier
            .size(width = w, height = h)
            .remembered(memory, "recent:${game.packageName}")
            .deckFocus(RoundedCornerShape(2.dp), onFocus = onFocus, onLongClick = onLong, onClick = onClick)
            .shadow(10.dp, RoundedCornerShape(2.dp))
            .clip(RoundedCornerShape(2.dp)),
    ) {
        if (expanded) WideArt(game) else CapsuleArt(game)
        if (game.favorite) FavoriteBadge()
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.FavoriteBadge() {
    Box(
        Modifier
            .align(Alignment.BottomStart)
            .padding(8.dp)
            .size(18.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Star, null, tint = Color(0xFFFFC83D), modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun EmptyHome(loaded: Boolean) {
    Box(Modifier.fillMaxWidth().height(180.dp).padding(start = 23.dp), contentAlignment = Alignment.CenterStart) {
        Text(
            if (loaded) "No games found. Open the Library's \"All Apps\" tab and mark apps as games." else "Loading your library…",
            color = Deck.TextSoft, fontSize = 15.sp,
        )
    }
}

private fun recentSubtitle(g: Game): String {
    val twoWeeks = g.lastTwoWeeksMs() / 60_000
    return when {
        twoWeeks > 0 -> if (twoWeeks >= 120) "LAST TWO WEEKS: ${twoWeeks / 60} HRS" else "LAST TWO WEEKS: $twoWeeks MIN"
        g.playTimeMs >= 60_000 -> "PLAYED ${com.godeck.launcher.ui.formatPlayTime(g.playTimeMs).uppercase()}"
        g.lastPlayed > 0 -> "LAST PLAYED ${com.godeck.launcher.ui.formatLastPlayed(g.lastPlayed).uppercase()}"
        else -> "NEVER PLAYED"
    }
}
