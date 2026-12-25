package com.godeck.launcher.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.godeck.launcher.ui.components.pageAnchor
import com.godeck.launcher.ui.components.PageTopScrim
import com.godeck.launcher.ui.components.pageLower
import com.godeck.launcher.ui.components.pageUpper
import com.godeck.launcher.ui.components.rememberPageScroller
import com.godeck.launcher.ui.components.windowHeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import com.godeck.launcher.ui.theme.Icon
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
import com.godeck.launcher.ui.LocalDeviceUi
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.horizontalScroll
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.HeroArt
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.WideArt
import com.godeck.launcher.ui.components.StreamingBadge
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.play
import com.godeck.launcher.ui.components.iconImage
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck

private enum class HomeShelf(val label: String) { Pinned("Pinned"), Favorites("Favorites"), Added("Recently Added") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val loaded by app.repo.loaded.collectAsState()
    val settings by app.settings.state.collectAsState()

    // Streaming games join Home once streamed or favourited, so a big cloud library doesn't flood it.
    val visible = remember(all) { all.filter { !it.meta.hidden && (it.cloud == null || it.lastPlayed > 0 || it.favorite) } }
    val games = remember(visible, settings.homeShowsAllApps) {
        val g = visible.filter { it.isGame }
        // Brand-new devices may not have anything tagged as a game yet; show apps rather than nothing.
        if (settings.homeShowsAllApps || g.isEmpty()) visible else g
    }
    // Pinned apps: regular apps only (not games), in the order they were pinned.
    val pinned = remember(visible) { visible.filter { it.pinned && !it.isGame }.sortedBy { it.meta.pinnedAt } }
    val recent = remember(games) {
        games.sortedWith(compareByDescending<Game> { it.lastPlayed }.thenByDescending { it.installTime }).take(15)
    }

    var expandedIndex by rememberSaveable { mutableIntStateOf(0) }
    var heroPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var shelf by rememberSaveable { mutableStateOf(HomeShelf.Pinned) }
    var focusedPkg by remember { mutableStateOf<String?>(null) }

    val memory = rememberFocusMemory(
        "home", recent.firstOrNull()?.let { "recent:${it.packageName}" },
        enabled = settings.homeStyle == com.godeck.launcher.data.HomeStyle.Classic,
    )
    val pager = rememberPageScroller()
    val portraitScroll = rememberScrollState()
    val screenH = windowHeight()

    // Choosing Home in the side menu starts Home from the beginning: scrolled to the top with the
    // most recently played game selected. Any other way back keeps your place.
    val currentRecent by androidx.compose.runtime.rememberUpdatedState(recent)
    // Choosing Home in the side menu starts you at the first Recent Games tile. (Coming back from
    // a game, an app or B keeps your place.) It's set in the same frame the menu closes, before
    // focus is restored, so focus lands on the first tile directly and the row snaps there
    // instead of sliding to the old tile and back.
    var jumpKey by remember { mutableIntStateOf(0) }
    // Until this time, focus landing on another Recent tile is sent back to the first one: when
    // the menu goes away, Android hands focus back to the tile you had, just after the reset.
    val resetGuardUntil = remember { longArrayOf(0L) }
    val homeScope = rememberCoroutineScope()
    val resetPending = state.homeResetPending
    androidx.compose.runtime.SideEffect {
        if (!resetPending) return@SideEffect
        state.homeResetPending = false
        val first = currentRecent.firstOrNull() ?: return@SideEffect
        expandedIndex = 0
        heroPkg = first.packageName
        focusedPkg = first.packageName
        memory.key = "recent:${first.packageName}"
        resetGuardUntil[0] = android.os.SystemClock.uptimeMillis() + 700
        jumpKey++
    }
    LaunchedEffect(jumpKey) {
        if (jumpKey == 0) return@LaunchedEffect
        pager.scroll.scrollTo(0)
        portraitScroll.scrollTo(0)
    }

    // The full-screen hero only follows focus once it settles, so flicking quickly through the
    // row doesn't start a big image crossfade on every press.
    var shownHeroPkg by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(heroPkg) {
        if (shownHeroPkg != null) delay(140)
        shownHeroPkg = heroPkg
    }
    val heroGame = games.firstOrNull { it.packageName == shownHeroPkg } ?: recent.getOrNull(expandedIndex) ?: recent.firstOrNull()

    // Warm the image cache for everything the row can show, so focusing a tile never waits on decoding.
    val ctx = LocalContext.current
    LaunchedEffect(recent) {
        val loader = coil3.SingletonImageLoader.get(ctx)
        recent.forEach { g ->
            listOfNotNull(g.meta.wideUrl, g.meta.capsuleUrl, g.meta.heroUrl, g.meta.logoUrl).forEach { url ->
                loader.enqueue(coil3.request.ImageRequest.Builder(ctx).data(url).build())
            }
        }
    }

    ScreenHints(Hint(Glyph.Options, "Options"), Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
    GamepadHandler { btn ->
        val g = all.firstOrNull { it.packageName == focusedPkg }
        when (btn) {
            Btn.Start -> { if (g != null) state.openGameOptions(app, g); g != null }
            Btn.Y -> { state.push(Screen.Library()); true }
            else -> false
        }
    }

    // Other layouts chosen in Quick access › Customisation.
    val data = remember(recent, games, pinned, loaded) { HomeData(recent, games, pinned, loaded) }
    val onSelect: (Game?) -> Unit = { focusedPkg = it?.packageName }
    when (settings.homeStyle) {
        com.godeck.launcher.data.HomeStyle.Ps5 -> { Ps5Home(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.XboxSeries -> { XboxSeriesHome(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.Blades -> { BladesHome(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.Psp -> { PspHome(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.Vita -> { VitaHome(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.Switch -> { SwitchHome(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.WiiU -> { WiiUHome(data, onSelect); return }
        com.godeck.launcher.data.HomeStyle.Classic -> Unit
    }

    if (LocalDeviceUi.current.portrait) {
        PortraitHome(
            recent, games, pinned, heroGame, loaded, shelf, { shelf = it }, memory, portraitScroll,
            onFocusGame = { g -> heroPkg = g.packageName; focusedPkg = g.packageName },
        )
        return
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
        // Darkens the hero as the page scrolls down to the shelves.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = pager.progress * 0.85f }.background(Deck.Bg))

        // ------------------------------------------------------------------ content
        // Stops above the floating bottom bar so focused shelf items scroll fully into view.
        Column(Modifier.fillMaxSize().padding(bottom = com.godeck.launcher.ui.bottomBarSpace()).verticalScroll(pager.scroll)) {
            Column(Modifier.pageUpper(pager)) {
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
                    RecentRow(
                        recent = recent,
                        expandedIndex = expandedIndex,
                        jumpKey = jumpKey,
                        memory = memory,
                        onFocus = { i, g ->
                            val first = recent.first()
                            if (i != 0 && android.os.SystemClock.uptimeMillis() < resetGuardUntil[0]) {
                                val key = "recent:${first.packageName}"
                                memory.key = key
                                homeScope.launch { runCatching { memory.requester(key).requestFocus() } }
                            } else {
                                expandedIndex = i; heroPkg = g.packageName; focusedPkg = g.packageName
                            }
                        },
                        onClick = { g -> state.push(Screen.Detail(g.packageName)) },
                        onLong = { g -> state.openGameOptions(app, g) },
                        onSwipeTo = { i ->
                            recent.getOrNull(i)?.let { g -> expandedIndex = i; heroPkg = g.packageName; focusedPkg = g.packageName }
                        },
                    )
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
                Spacer(Modifier.height(2.dp))
            }

            // ------------------------------------------------------------------ shelves (paged in)
            Column(
                Modifier
                    .pageAnchor(pager)
                    .pageLower(pager)
                    // Tall enough that the tabs can reach the top of the screen.
                    .heightIn(min = screenH - 52.dp),
            ) {
                ShelfContent(
                    games, pinned, shelf, { shelf = it }, memory,
                    onFocusGame = { g -> heroPkg = g.packageName; focusedPkg = g.packageName },
                )
            }
        }
        PageTopScrim(pager)
    }
}


/** Favorites / Recently Added / Most Played: the tabs and the grid of the chosen shelf. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShelfContent(
    games: List<Game>,
    pinned: List<Game>,
    shelf: HomeShelf,
    onShelf: (HomeShelf) -> Unit,
    memory: FocusMemory,
    onFocusGame: (Game) -> Unit,
    scrollTabs: Boolean = false,
    bottomPad: androidx.compose.ui.unit.Dp = 60.dp,
) {
    val app = LocalApp.current
    val state = LocalAppState.current
    Row(
        Modifier.fillMaxWidth().then(if (scrollTabs) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .focusRestorer().focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(if (scrollTabs) 20.dp else 28.dp, Alignment.CenterHorizontally),
    ) {
        HomeShelf.entries.forEach { s ->
            CapsTab(
                s.label, selected = false, pill = false,
                modifier = Modifier.remembered(memory, "tab:${s.name}"),
                onFocus = { onShelf(s) },
                onClick = { onShelf(s) },
            )
        }
    }
    Spacer(Modifier.height(22.dp))

    val shelfGames = remember(games, pinned, shelf) {
        when (shelf) {
            HomeShelf.Favorites -> games.filter { it.favorite }
            HomeShelf.Added -> games.sortedByDescending { it.installTime }.take(30)
            // Regular apps only, in the order they were pinned.
            HomeShelf.Pinned -> pinned
        }
    }
    if (shelfGames.isEmpty()) {
        Text(
            when (shelf) {
                HomeShelf.Favorites ->
                    if (LocalDeviceUi.current.touch) "Long-press a game and choose \"Add to Favorites\"."
                    else "Press Start on a game and choose \"Add to Favorites\"."
                HomeShelf.Pinned ->
                    if (LocalDeviceUi.current.touch) "Long-press an app in the Library and choose \"Pin to Home\"."
                    else "Press Start on an app in the Library and choose \"Pin to Home\"."
                HomeShelf.Added -> "Nothing installed yet."
            },
            color = Deck.TextMuted, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp).padding(start = 23.dp),
        )
    } else if (shelf == HomeShelf.Pinned) {
        PinnedAppGrid(shelfGames, memory, onFocusGame, bottomPad)
    } else if (LocalDeviceUi.current.portrait) {
        // Upright: three covers per row, filling the width.
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = bottomPad).focusRestorer().focusGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            shelfGames.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { g ->
                        key("shelf:" + g.packageName) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(2f / 3f)
                                    .remembered(memory, "shelf:${shelf.name}:${g.packageName}")
                                    .deckFocus(
                                        scaleOnFocus = 1.05f,
                                        onFocus = { onFocusGame(g) },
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
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    } else {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 23.dp).padding(bottom = bottomPad).focusRestorer().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            shelfGames.forEach { g ->
                key("shelf:" + g.packageName) {
                    Box(
                        Modifier
                            .size(width = 130.dp, height = 195.dp)
                            .remembered(memory, "shelf:${shelf.name}:${g.packageName}")
                            .deckFocus(
                                scaleOnFocus = 1.05f,
                                onFocus = { onFocusGame(g) },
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

/**
 * Pinned apps as icons with their names, laid out like the Library's All Apps tab (four per row
 * upright). Selecting one opens the app straight away, as in All Apps.
 */
@Composable
private fun PinnedAppGrid(apps: List<Game>, memory: FocusMemory, onFocusGame: (Game) -> Unit, bottomPad: androidx.compose.ui.unit.Dp) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val cols = if (ui.portrait) 4 else if (ui.phone) 6 else 8
    val iconSize = if (ui.phone) 64.dp else 56.dp
    Column(
        Modifier.fillMaxWidth().padding(horizontal = if (ui.portrait) 12.dp else 23.dp).padding(bottom = bottomPad)
            .focusRestorer().focusGroup(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        apps.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { g ->
                    key("pinned:" + g.packageName) {
                        val icon = g.iconImage()
                        Column(
                            Modifier
                                .weight(1f)
                                .remembered(memory, "shelf:Pinned:${g.packageName}")
                                .deckFocus(
                                    RoundedCornerShape(6.dp),
                                    onFocus = { onFocusGame(g) },
                                    onLongClick = { state.openGameOptions(app, g) },
                                ) { state.play(app, g) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (icon != null) androidx.compose.foundation.Image(icon, null, Modifier.size(iconSize))
                            else Box(Modifier.size(iconSize).background(Deck.Hover, RoundedCornerShape(14.dp)))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                g.name, fontSize = if (ui.phone) 13.sp else 12.sp, color = Deck.TextSoft, maxLines = 2, lineHeight = 15.sp,
                                overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ------------------------------------------------------------------ recent games row

private const val TileW = 114f
private const val TileWide = 377f
private const val TileH = 170f
private const val TileHWide = 178f
private const val TileGap = 10f
private const val RowStart = 17f

/** How "expanded" tile [j] is when focus sits at fractional position [f] (1 = fully wide). */
private fun expansion(j: Int, f: Float) = (1f - abs(f - j)).coerceIn(0f, 1f)
private fun tileWidth(j: Int, f: Float) = TileW + (TileWide - TileW) * expansion(j, f)
private fun tileHeight(j: Int, f: Float) = TileH + (TileHWide - TileH) * expansion(j, f)

/** Left edge of tile [j] (in dp) when the row is scrolled so fractional index [f] sits at the start. */
private fun tileX(j: Int, f: Float): Float {
    fun start(i: Int): Float { var x = 0f; for (k in 0 until i) x += tileWidth(k, f) + TileGap; return x }
    val base = f.toInt()
    val scroll = start(base) + (f - base) * (tileWidth(base, f) + TileGap)
    return RowStart + start(j) - scroll
}

/**
 * The Recent Games row. Every tile's width and position come from one animated value (the
 * focused index), read only in the layout phase: the focused tile grows, its neighbour shrinks
 * and the row slides in lock-step, with no recomposition or competing scroll animation per frame.
 */
@Composable
private fun RecentRow(
    recent: List<Game>,
    expandedIndex: Int,
    /** Changes when the row should jump (not slide) to [expandedIndex]. */
    jumpKey: Int,
    memory: FocusMemory,
    onFocus: (Int, Game) -> Unit,
    onClick: (Game) -> Unit,
    onLong: (Game) -> Unit,
    onSwipeTo: (Int) -> Unit,
) {
    val f = remember { Animatable(expandedIndex.toFloat()) }
    LaunchedEffect(expandedIndex) {
        f.animateTo(expandedIndex.toFloat(), spring(dampingRatio = 1f, stiffness = 420f))
    }
    // Declared after the slide so it runs second and cancels it.
    LaunchedEffect(jumpKey) { if (jumpKey > 0) f.snapTo(expandedIndex.toFloat()) }
    val scope = rememberCoroutineScope()
    val last = (recent.size - 1).coerceAtLeast(0).toFloat()
    Box(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            // Touch: drag the row; it settles on the nearest game, which becomes the selected one.
            .pointerInput(recent.size) {
                val step = (TileW + TileGap).dp.toPx()
                var velocity = 0f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val target = (f.value - velocity * 0.15f / step).roundToInt().coerceIn(0, last.toInt())
                        velocity = 0f
                        onSwipeTo(target)
                        scope.launch { f.animateTo(target.toFloat(), spring(dampingRatio = 1f, stiffness = 420f)) }
                    },
                ) { change, dx ->
                    change.consume()
                    velocity = dx / ((change.uptimeMillis - change.previousUptimeMillis).coerceAtLeast(1) / 1000f)
                    scope.launch { f.snapTo((f.value - dx / step).coerceIn(0f, last)) }
                }
            }
            .focusRestorer()
            .focusGroup(),
    ) {
        recent.forEachIndexed { j, g ->
            key(g.packageName) {
                Box(
                    Modifier
                        .offset {
                            val fv = f.value
                            IntOffset(
                                tileX(j, fv).dp.roundToPx(),
                                ((180f - tileHeight(j, fv)) / 2f).dp.roundToPx(),
                            )
                        }
                        .layout { measurable, _ ->
                            val fv = f.value
                            val w = tileWidth(j, fv).dp.roundToPx()
                            val h = tileHeight(j, fv).dp.roundToPx()
                            val p = measurable.measure(Constraints.fixed(w, h))
                            layout(w, h) { p.place(0, 0) }
                        }
                        .remembered(memory, "recent:${g.packageName}")
                        .deckFocus(
                            RoundedCornerShape(2.dp),
                            onFocus = { onFocus(j, g) },
                            onLongClick = { onLong(g) },
                            onClick = { onClick(g) },
                        )
                        .shadow(10.dp, RoundedCornerShape(2.dp))
                        .clip(RoundedCornerShape(2.dp)),
                ) {
                    if (j == expandedIndex) WideArt(g) else CapsuleArt(g)
                    if (g.favorite) FavoriteBadge()
                    StreamingBadge(g, if (j == expandedIndex) 28.dp else 22.dp)
                }
            }
        }
    }
}


/**
 * Phone style held upright: the hero on top, recent games as a two-column grid running down the
 * page, then the shelves.
 */
@Composable
private fun PortraitHome(
    recent: List<Game>,
    games: List<Game>,
    pinned: List<Game>,
    heroGame: Game?,
    loaded: Boolean,
    shelf: HomeShelf,
    onShelf: (HomeShelf) -> Unit,
    memory: FocusMemory,
    scroll: androidx.compose.foundation.ScrollState,
    onFocusGame: (Game) -> Unit,
) {
    val app = LocalApp.current
    val state = LocalAppState.current
    Box(Modifier.fillMaxSize().background(Deck.Bg)) {
        AnimatedContent(
            targetState = heroGame,
            transitionSpec = { fadeIn(tween(300, easing = EaseOutCubic)) togetherWith fadeOut(tween(300, delayMillis = 60)) },
            contentKey = { it?.packageName },
            label = "hero",
        ) { g ->
            if (g != null) HeroArt(g, Modifier.fillMaxWidth().height(300.dp), alignment = Alignment.Center)
        }
        Box(
            Modifier.fillMaxWidth().height(300.dp).background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.35f to Color.Transparent, 1f to Deck.Bg),
            ),
        )
        Column(
            Modifier.fillMaxSize().padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace()).verticalScroll(scroll),
        ) {
            Spacer(Modifier.height(110.dp))
            Text(
                "Recent Games", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft,
                modifier = Modifier.padding(start = 16.dp, bottom = 10.dp),
            )
            if (recent.isEmpty()) EmptyHome(loaded)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRestorer().focusGroup(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Three covers per row, as in the Library.
                recent.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { g ->
                            key("recent:" + g.packageName) {
                                Column(Modifier.weight(1f)) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(2f / 3f)
                                            .remembered(memory, "recent:${g.packageName}")
                                            .deckFocus(
                                                RoundedCornerShape(3.dp), scaleOnFocus = 1.03f,
                                                onFocus = { onFocusGame(g) },
                                                onLongClick = { state.openGameOptions(app, g) },
                                            ) { state.push(Screen.Detail(g.packageName)) }
                                            .shadow(8.dp, RoundedCornerShape(3.dp))
                                            .clip(RoundedCornerShape(3.dp)),
                                    ) {
                                        CapsuleArt(g)
                                        if (g.favorite) FavoriteBadge()
                                        StreamingBadge(g)
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        g.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        recentSubtitle(g), fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.8.sp, color = Deck.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            ShelfContent(games, pinned, shelf, onShelf, memory, onFocusGame, scrollTabs = true, bottomPad = 24.dp)
        }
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

internal fun recentSubtitle(g: Game): String {
    val twoWeeks = g.lastTwoWeeksMs() / 60_000
    return when {
        twoWeeks > 0 -> if (twoWeeks >= 120) "LAST TWO WEEKS: ${twoWeeks / 60} HRS" else "LAST TWO WEEKS: $twoWeeks MIN"
        g.playTimeMs >= 60_000 -> "PLAYED ${com.godeck.launcher.ui.formatPlayTime(g.playTimeMs).uppercase()}"
        g.lastPlayed > 0 -> "LAST PLAYED ${com.godeck.launcher.ui.formatLastPlayed(g.lastPlayed).uppercase()}"
        else -> "NEVER PLAYED"
    }
}
