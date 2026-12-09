package com.godeck.launcher.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.Game
import com.godeck.launcher.data.SortMode
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.ButtonGlyph
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.TopBar
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.iconBitmap
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.play
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck

private enum class LibTab(val label: String) {
    Games("All Games"),
    Favorites("Favorites"),
    Recent("Recently Played"),
    Apps("All Apps"),
}

@Composable
fun LibraryScreen(openSearch: Boolean) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val settings by app.settings.state.collectAsState()

    var tab by rememberSaveable { mutableStateOf(LibTab.Games) }
    var query by rememberSaveable { mutableStateOf("") }
    var focusedPkg by remember { mutableStateOf<String?>(null) }

    val visible = remember(all) { all.filter { !it.meta.hidden } }
    val lists = remember(visible, settings.sortMode, query) {
        val q = query.trim().lowercase()
        val matched = if (q.isEmpty()) visible else visible.filter { q in it.name.lowercase() || q in it.packageName }
        val games = sort(matched.filter { it.isGame }, settings.sortMode)
        mapOf(
            LibTab.Games to games,
            LibTab.Favorites to sort(matched.filter { it.favorite }, settings.sortMode),
            LibTab.Recent to matched.filter { it.lastPlayed > 0 }.sortedByDescending { it.lastPlayed },
            // Apps are always alphabetical, like an app drawer.
            LibTab.Apps to matched.sortedBy { it.name.lowercase() },
        )
    }
    val items = lists[tab].orEmpty()

    val memory = rememberFocusMemory("library:${tab.name}", items.firstOrNull()?.let { "lib:${tab.name}:${it.packageName}" } ?: "search")
    val searchRequester = remember { FocusRequester() }
    LaunchedEffect(openSearch) { if (openSearch) runCatching { searchRequester.requestFocus() } }

    fun shiftTab(d: Int) {
        val n = LibTab.entries.size
        tab = LibTab.entries[(tab.ordinal + d + n) % n]
    }

    fun openSort() {
        state.options = OptionsMenu(
            "Sort by",
            SortMode.entries.map { m ->
                OptionItem((if (m == settings.sortMode) "✓  " else "") + m.label) {
                    app.settings.update { it.copy(sortMode = m) }; state.closeOverlays()
                }
            },
        )
    }

    ScreenHints(Hint(Glyph.X, "Search"), Hint(Glyph.Y, "Sort by"), Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1, Btn.L2 -> { shiftTab(-1); true }
            Btn.R1, Btn.R2 -> { shiftTab(1); true }
            Btn.X -> { runCatching { searchRequester.requestFocus() }; true }
            Btn.Y -> { openSort(); true }
            Btn.Start -> {
                val g = items.firstOrNull { it.packageName == focusedPkg }
                if (g != null) state.openGameOptions(app, g)
                g != null
            }
            else -> false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Deck.BgTop, Deck.Bg, Deck.BgLight))),
    ) {
        TopBar(
            settings = settings,
            avatarFile = app.repo.avatarFile,
            showSearch = false,
            onAvatar = { state.toggleQam() },
            leading = {
                DeckTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search for games or apps…",
                    modifier = Modifier.width(380.dp),
                    height = 30.dp,
                    startEditing = false,
                    boxRequester = searchRequester,
                    leading = { Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                )
            },
        )

        // ------------------------------------------------------------------ tabs (L1 / R1)
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 27.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ButtonGlyph(Glyph.L1, Modifier.deckFocus(ring = false) { shiftTab(-1) })
            val tabRow = rememberLazyListState()
            LaunchedEffect(tab) { tabRow.animateScrollToItem(tab.ordinal) }
            LazyRow(
                state = tabRow,
                modifier = Modifier.weight(1f).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(LibTab.entries) { t ->
                    CapsTab(
                        t.label,
                        selected = t == tab,
                        count = lists[t]?.size ?: 0,
                        solidSelected = true,
                        onClick = { tab = t },
                    )
                }
            }
            ButtonGlyph(Glyph.R1, Modifier.deckFocus(ring = false) { shiftTab(1) })
        }

        // ------------------------------------------------------------------ grid
        if (items.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        query.isNotBlank() -> "Nothing matches \"$query\"."
                        tab == LibTab.Favorites -> "No favorites yet. Press Start on a game › Add to Favorites."
                        tab == LibTab.Recent -> "Nothing played yet."
                        tab == LibTab.Games -> "No games detected. Mark apps as games from the All Apps tab (Start › Manage)."
                        else -> "No apps found."
                    },
                    color = Deck.TextMuted, fontSize = 15.sp, textAlign = TextAlign.Center,
                )
            }
        } else if (tab == LibTab.Apps) {
            AppIconGrid(items, memory, onFocus = { focusedPkg = it.packageName })
        } else {
            val gridState = rememberLazyGridState()
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = gridState,
                modifier = Modifier.fillMaxWidth().weight(1f).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = 34.dp, end = 34.dp, top = 14.dp, bottom = 60.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(42.dp),
            ) {
                items(items, key = { it.packageName }) { g ->
                    Box(
                        Modifier
                            .aspectRatio(2f / 3f)
                            .remembered(memory, "lib:${tab.name}:${g.packageName}")
                            .deckFocus(
                                scaleOnFocus = 1.05f,
                                onFocus = { focusedPkg = g.packageName },
                                onLongClick = { state.openGameOptions(app, g) },
                            ) { state.push(Screen.Detail(g.packageName)) }
                            .shadow(8.dp, RoundedCornerShape(2.dp))
                            .clip(RoundedCornerShape(2.dp)),
                    ) {
                        CapsuleArt(g)
                        if (g.favorite && tab != LibTab.Favorites) {
                            Box(
                                Modifier.align(Alignment.BottomStart).padding(8.dp).size(18.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(9.dp)),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Default.Star, null, tint = Color(0xFFFFC83D), modifier = Modifier.size(12.dp)) }
                        }
                    }
                }
            }
        }
    }
}

/** Plain app-drawer style grid for the "All Apps" tab: icon + label, A launches directly. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.AppIconGrid(
    items: List<Game>,
    memory: com.godeck.launcher.ui.FocusMemory,
    onFocus: (Game) -> Unit,
) {
    val app = LocalApp.current
    val state = LocalAppState.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(8),
        modifier = Modifier.fillMaxWidth().weight(1f).focusRestorer().focusGroup(),
        contentPadding = PaddingValues(start = 34.dp, end = 34.dp, top = 14.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.packageName }) { g ->
            val icon = remember(g.packageName) { iconBitmap(g.packageName, g.icon) }
            Column(
                Modifier
                    .remembered(memory, "lib:Apps:${g.packageName}")
                    .deckFocus(
                        RoundedCornerShape(6.dp),
                        onFocus = { onFocus(g) },
                        onLongClick = { state.openGameOptions(app, g) },
                    ) { state.play(app, g) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (icon != null) Image(icon, null, Modifier.size(56.dp))
                else Box(Modifier.size(56.dp).background(Deck.Hover, RoundedCornerShape(14.dp)))
                Spacer(Modifier.height(8.dp))
                Text(
                    g.name, fontSize = 12.sp, color = Deck.TextSoft, maxLines = 2, lineHeight = 14.sp,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun sort(list: List<Game>, mode: SortMode): List<Game> = when (mode) {
    SortMode.Alphabetical -> list.sortedBy { it.name.lowercase() }
    SortMode.LastPlayed -> list.sortedByDescending { it.lastPlayed }
    SortMode.PlayTime -> list.sortedByDescending { it.playTimeMs }
    SortMode.InstallDate -> list.sortedByDescending { it.installTime }
    SortMode.Size -> list.sortedByDescending { it.sizeBytes }
}
