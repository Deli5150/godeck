package com.godeck.launcher.ui.screens

import com.godeck.launcher.ui.theme.skinBackdrop
import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.skinRow
import com.godeck.launcher.ui.theme.skinRowText
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.abs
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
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
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.components.StreamingBadge
import com.godeck.launcher.ui.components.ButtonGlyph
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.TopBar
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.iconImage
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.play
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.data.GameCollection
import com.godeck.launcher.ui.TextPrompt
import com.godeck.launcher.ui.newCollection

/** Library tabs: the built-in views (games, apps, streaming), then one per collection, then "New Collection". */
private sealed interface LibTab {
    val key: String
    val label: String

    data object Games : LibTab { override val key = "games"; override val label = "All Games" }
    data object Apps : LibTab { override val key = "apps"; override val label = "All Apps" }
    data object Streaming : LibTab { override val key = "streaming"; override val label = "Streaming" }
    data class Coll(val c: GameCollection) : LibTab {
        override val key = "c:${c.id}"
        override val label = c.name
    }
    data object New : LibTab { override val key = "new"; override val label = "+ New Collection" }
}

@Composable
fun LibraryScreen(openSearch: Boolean) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val collections by app.repo.collections.collectAsState()
    val settings by app.settings.state.collectAsState()

    var tabKey by rememberSaveable { mutableStateOf(LibTab.Games.key) }
    var query by rememberSaveable { mutableStateOf("") }
    var focusedPkg by remember { mutableStateOf<String?>(null) }

    val cloudSignedIn = app.repo.cloud.map { it.account.collectAsState().value }.any { it != null }
    // The Streaming tab can show one service's games only (chosen from its menu).
    var cloudFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val tabs = remember(collections) { listOf(LibTab.Games, LibTab.Apps, LibTab.Streaming) + collections.map { LibTab.Coll(it) } + LibTab.New }
    // A deleted collection falls back to All Games.
    val tab = tabs.firstOrNull { it.key == tabKey && it != LibTab.New } ?: LibTab.Games

    val visible = remember(all) { all.filter { !it.meta.hidden } }
    val lists = remember(visible, collections, settings.sortMode, query, cloudFilter) {
        val q = query.trim().lowercase()
        val matched = if (q.isEmpty()) visible else visible.filter { q in it.name.lowercase() || q in it.packageName }
        buildMap<String, List<Game>> {
            // Streaming games have their own tab; All Games and All Apps are what's on the device.
            val local = matched.filter { it.cloud == null }
            put(LibTab.Games.key, sort(local.filter { it.isGame }, settings.sortMode))
            // Apps are always alphabetical, like an app drawer.
            put(LibTab.Apps.key, local.sortedBy { it.name.lowercase() })
            // Pinned games first (most recently pinned on top), then the rest in the chosen order.
            val streaming = sort(matched.filter { it.cloud != null && (cloudFilter == null || it.clouds.any { c -> c.service == cloudFilter }) }, settings.sortMode)
            put(
                LibTab.Streaming.key,
                streaming.filter { it.streamPinned }.sortedByDescending { it.meta.streamPinnedAt } + streaming.filterNot { it.streamPinned },
            )
            collections.forEach { c ->
                val set = c.packages.toSet()
                put("c:${c.id}", sort(matched.filter { it.packageName in set }, settings.sortMode))
            }
        }
    }
    val items = lists[tab.key].orEmpty()

    val memory = rememberFocusMemory("library:${tab.key}", items.firstOrNull()?.let { "lib:${tab.key}:${it.packageName}" } ?: "search")
    val searchRequester = remember { FocusRequester() }
    LaunchedEffect(openSearch) { if (openSearch) runCatching { searchRequester.requestFocus() } }

    fun shiftTab(d: Int, wrap: Boolean = true) {
        val real = tabs.filter { it != LibTab.New }
        val i = real.indexOfFirst { it.key == tab.key }.coerceAtLeast(0)
        val j = if (wrap) (i + d + real.size) % real.size else (i + d).coerceIn(0, real.lastIndex)
        tabKey = real[j].key
    }

    // Phone style: swipe left or right anywhere below the tabs to switch tab.
    val phone = settings.deviceStyle == com.godeck.launcher.data.DeviceStyle.Phone
    var headerBottom by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val tabSwipe = if (!phone) Modifier else Modifier.pointerInput(tabs, tab.key) {
        val slop = viewConfiguration.touchSlop
        val distance = 64.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.y < headerBottom) return@awaitEachGesture
            var sideways = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                if (ev.changes.size > 1) return@awaitEachGesture
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                val dx = ch.position.x - down.position.x
                val dy = ch.position.y - down.position.y
                if (!sideways && abs(dx) > slop && abs(dx) > 2 * abs(dy)) sideways = true
                // A vertical drag is the grid's scroll: leave it alone.
                if (!sideways && abs(dy) > slop) return@awaitEachGesture
                // Claim a sideways swipe so it doesn't also tap the game under the finger.
                if (sideways) ch.consume()
                if (!ch.pressed) {
                    if (sideways && abs(dx) > distance) shiftTab(if (dx < 0) 1 else -1, wrap = false)
                    return@awaitEachGesture
                }
            }
        }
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

    fun openStreamingOptions() {
        val services = app.repo.cloud
        state.options = OptionsMenu(
            "Streaming",
            buildList {
                add(OptionItem("Refresh games") {
                    state.closeOverlays(); services.filter { it.account.value != null }.forEach { it.refreshLibrary() }
                    state.toast = "Updating your streaming games…"
                })
                add(OptionItem("Sort by…", submenu = true) { openSort() })
                services.filter { it.account.value != null }.forEach { svc ->
                    add(OptionItem(svc.name, submenu = true) { state.openCloudServiceMenu(app, svc, cloudFilter) { cloudFilter = it } })
                }
                if (services.any { it.account.value == null }) add(OptionItem("Add a service", submenu = true) { state.openAddService(app) })
                add(OptionItem("Cancel", groupStart = true) { state.closeOverlays() })
            },
        )
    }

    fun openCollectionOptions(c: GameCollection) {
        state.options = OptionsMenu(
            c.name,
            listOf(
                OptionItem("Sort by…", submenu = true) { openSort() },
                OptionItem("Rename collection…") {
                    state.prompt = TextPrompt("Rename collection", initial = c.name, confirm = "Rename") { name ->
                        app.repo.renameCollection(c.id, name)
                    }
                },
                OptionItem("Delete collection") {
                    state.options = OptionsMenu(
                        "Delete \"${c.name}\"?",
                        listOf(
                            OptionItem("Delete") {
                                app.repo.deleteCollection(c.id); tabKey = LibTab.Games.key
                                state.toast = "Deleted ${c.name}. The games are still in your library."
                                state.closeOverlays()
                            },
                            OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
                        ),
                    )
                },
                OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
            ),
        )
    }

    val collectionTab = tab as? LibTab.Coll
    val streamingSignedIn = tab == LibTab.Streaming && cloudSignedIn
    ScreenHints(
        Hint(Glyph.X, "Search"),
        Hint(Glyph.Y, if (collectionTab != null) "Collection" else if (streamingSignedIn) "Streaming" else "Sort by"),
        Hint(Glyph.A, "Select"),
        Hint(Glyph.B, "Back"),
    )
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1, Btn.L2 -> { shiftTab(-1); true }
            Btn.R1, Btn.R2 -> { shiftTab(1); true }
            Btn.X -> { runCatching { searchRequester.requestFocus() }; true }
            Btn.Y -> {
                when {
                    collectionTab != null -> openCollectionOptions(collectionTab.c)
                    streamingSignedIn -> openStreamingOptions()
                    else -> openSort()
                }
                true
            }
            Btn.Start -> {
                val g = items.firstOrNull { it.packageName == focusedPkg }
                if (g != null) state.openGameOptions(app, g, fromStreaming = tab == LibTab.Streaming)
                g != null
            }
            else -> false
        }
    }

    val skin = Skin.current
    val skinned = skin != Skin.SteamDeck
    val xboxSidebar = skin == Skin.XboxSeries && !LocalDeviceUi.current.portrait
    Column(
        Modifier
            .fillMaxSize()
            .then(tabSwipe)
            .skinBackdrop(Brush.verticalGradient(listOf(Deck.BgTop, Deck.Bg, Deck.BgLight))),
    ) {
        TopBar(
            settings = settings,
            avatarFile = app.repo.avatarFile,
            showSearch = false,
            onAvatar = { state.openProfile() },
            leading = {
                DeckTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search for games or apps…",
                    modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
                    height = 30.dp,
                    startEditing = false,
                    boxRequester = searchRequester,
                    leading = { Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                )
            },
        )

        val content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
            // ------------------------------------------------------------------ grid
            if (tab == LibTab.Streaming) {
                StreamingTab(items.size, filtered = query.isNotBlank(), filter = cloudFilter, onFilter = { cloudFilter = it }) {
                    if (items.isEmpty()) EmptyMessage("Nothing matches \"$query\".")
                    else if (skinned) SkinLibrary(items, tab.key, tab.label, memory, apps = false, streaming = true, onFocus = { focusedPkg = it.packageName })
                    else CoverGrid(items, tab.key, memory, showPins = true, onFocus = { focusedPkg = it.packageName })
                }
            } else if (items.isEmpty()) {
                EmptyMessage(
                    when {
                        query.isNotBlank() -> "Nothing matches \"$query\"."
                        tab is LibTab.Coll -> "This collection is empty. Press Start on any game › Add to Collection."
                        tab == LibTab.Games -> "No games detected. Mark apps as games from the All Apps tab (Start › Manage)."
                        else -> "No apps found."
                    },
                )
            } else if (skinned) {
                SkinLibrary(items, tab.key, tab.label, memory, apps = tab == LibTab.Apps, streaming = false, onFocus = { focusedPkg = it.packageName })
            } else if (tab == LibTab.Apps) {
                AppIconGrid(items, memory, onFocus = { focusedPkg = it.packageName })
            } else {
                CoverGrid(items, tab.key, memory, onFocus = { focusedPkg = it.packageName })
            }
        }

        if (xboxSidebar) {
            // Xbox "My games & apps": the views run down a sidebar on the left.
            Row(Modifier.fillMaxWidth().weight(1f)) {
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.width(220.dp).fillMaxHeight().padding(start = 20.dp, top = 8.dp, bottom = com.godeck.launcher.ui.bottomBarSpace()).focusRestorer().focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(tabs, key = { it.key }) { t ->
                        val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        val focused by src.collectIsFocusedAsState()
                        val on = t.key == tab.key
                        Row(
                            Modifier.fillMaxWidth().height(44.dp)
                                .deckFocus(RoundedCornerShape(4.dp), ring = false, interactionSource = src) {
                                    if (t == LibTab.New) state.newCollection(app) else tabKey = t.key
                                }
                                .skinRow(focused, idle = if (on) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (on) Box(Modifier.width(3.dp).height(18.dp).background(Color(0xFF107C10)))
                            if (on) Spacer(Modifier.width(10.dp))
                            Text(
                                t.label, fontSize = 15.sp, color = skinRowText(focused, if (on) Color.White else Deck.TextSoft),
                                fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            val n = if (t == LibTab.New || (t == LibTab.Streaming && !cloudSignedIn)) null else lists[t.key]?.size
                            if (n != null) Text("$n", fontSize = 13.sp, color = skinRowText(focused, Deck.TextMuted))
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()) { content() }
            }
        } else {
            // ------------------------------------------------------------------ tabs (L1 / R1), centred
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 27.dp)
                    .onGloballyPositioned { headerBottom = it.boundsInParent().bottom },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ButtonGlyph(Glyph.L1, Modifier.deckFocus(ring = false) { shiftTab(-1) })
                val tabRow = rememberLazyListState()
                LaunchedEffect(tab.key, tabs.size) {
                    val i = tabs.indexOfFirst { it.key == tab.key }
                    if (i >= 0) tabRow.animateScrollToItem(i)
                }
                LazyRow(
                    state = tabRow,
                    modifier = Modifier.weight(1f).focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(tabs, key = { it.key }) { t ->
                        if (t == LibTab.New) {
                            CapsTab(t.label, selected = false, pill = false, onClick = { state.newCollection(app) })
                        } else {
                            CapsTab(
                                t.label,
                                selected = t.key == tab.key,
                                // Streaming has no count until a service is signed in.
                                count = if (t == LibTab.Streaming && !cloudSignedIn) null else lists[t.key]?.size ?: 0,
                                solidSelected = true,
                                onClick = { tabKey = t.key },
                            )
                        }
                    }
                }
                ButtonGlyph(Glyph.R1, Modifier.deckFocus(ring = false) { shiftTab(1) })
            }
            content()
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.EmptyMessage(text: String) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        Text(text, color = Deck.TextMuted, fontSize = 15.sp, textAlign = TextAlign.Center)
    }
}

/** Cover-art grid for All Games, Streaming and collections: A opens the game's page. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CoverGrid(
    items: List<Game>,
    tabKey: String,
    memory: com.godeck.launcher.ui.FocusMemory,
    /** Mark games pinned to the top of the Streaming tab. */
    showPins: Boolean = false,
    onFocus: (Game) -> Unit,
) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val gridState = rememberLazyGridState()
    // Pinning or unpinning moves a game to or from the top: show the top, rather than letting the
    // grid follow the moved game down the list.
    if (showPins) {
        val pins = items.filter { it.streamPinned }.map { it.packageName }
        var lastPins by remember { mutableStateOf(pins) }
        LaunchedEffect(pins) {
            if (pins != lastPins) { lastPins = pins; gridState.scrollToItem(0) }
        }
    }
    val ui = LocalDeviceUi.current
    val portrait = ui.portrait
    val side = if (portrait) 16.dp else 34.dp
    val gap = if (portrait) 12.dp else 18.dp
    // End the grid above the floating bottom bar, so "scroll into view" really shows
    // the whole cover instead of leaving its bottom under the bar.
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().weight(1f).padding(bottom = com.godeck.launcher.ui.bottomBarSpace()),
    ) {
        // Upright: three covers per row. Sideways: size covers to the grid's height (a cover is
        // about half of it, as on a 16:9 handheld, so a full row and part of the next show), then
        // fit as many as the width allows. A handheld gets its usual six; a wide phone gets more
        // columns instead of giant covers that don't fit on screen.
        val cols = if (portrait) 3 else {
            val coverW = maxHeight * 0.5f * (2f / 3f)
            val fit = ((maxWidth - side * 2 + gap) / (coverW + gap)).let { kotlin.math.round(it).toInt() }
            fit.coerceIn(if (ui.phone) 4 else 6, 10)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
            contentPadding = PaddingValues(start = side, end = side, top = 14.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(if (portrait) 16.dp else 42.dp),
        ) {
            items(items, key = { it.packageName }) { g ->
                Box(
                    Modifier
                        .aspectRatio(2f / 3f)
                        .remembered(memory, "lib:$tabKey:${g.packageName}")
                        .deckFocus(
                            scaleOnFocus = 1.05f,
                            onFocus = { onFocus(g) },
                            onLongClick = { state.openGameOptions(app, g, fromStreaming = showPins) },
                        ) { state.push(Screen.Detail(g.packageName, fromStreaming = showPins)) }
                        .shadow(8.dp, RoundedCornerShape(2.dp))
                        .clip(RoundedCornerShape(2.dp)),
                ) {
                    CapsuleArt(g)
                    if (g.favorite) {
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(8.dp).size(18.dp)
                                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.Star, null, tint = Color(0xFFFFC83D), modifier = Modifier.size(12.dp)) }
                    }
                    if (showPins && g.streamPinned) {
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Default.PushPin, "Pinned", tint = Color.White, modifier = Modifier.size(15.dp)) }
                    }
                    // Every service the game streams from.
                    if (showPins) StreamingBadge(g, all = true)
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
    // Phone style: bigger icons (four per row upright, six sideways).
    val ui = LocalDeviceUi.current
    val portrait = ui.portrait
    val iconSize = if (ui.phone) 64.dp else 56.dp
    val side = if (portrait) 12.dp else 34.dp
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (portrait) 4 else if (ui.phone) 6 else 8),
        modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = com.godeck.launcher.ui.bottomBarSpace()).focusRestorer().focusGroup(),
        contentPadding = PaddingValues(start = side, end = side, top = 14.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.packageName }) { g ->
            val icon = g.iconImage()
            Column(
                Modifier
                    .remembered(memory, "lib:apps:${g.packageName}")
                    .deckFocus(
                        RoundedCornerShape(6.dp),
                        onFocus = { onFocus(g) },
                        onLongClick = { state.openGameOptions(app, g) },
                    ) { state.play(app, g) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (icon != null) Image(icon, null, Modifier.size(iconSize))
                else Box(Modifier.size(iconSize).background(Deck.Hover, RoundedCornerShape(14.dp)))
                Spacer(Modifier.height(8.dp))
                Text(
                    g.name, fontSize = if (ui.phone) 13.sp else 12.sp, color = Deck.TextSoft, maxLines = 2, lineHeight = 14.sp,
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
