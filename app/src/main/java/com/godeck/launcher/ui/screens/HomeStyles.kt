package com.godeck.launcher.ui.screens

import android.view.KeyEvent as AndroidKey
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.GoDeckApp
import com.godeck.launcher.data.Game
import com.godeck.launcher.data.HomeStyle
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.AppState
import com.godeck.launcher.ui.FocusMemory
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.bottomBarSpace
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.HeroArt
import com.godeck.launcher.ui.components.WideArt
import com.godeck.launcher.ui.components.StreamingBadge
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.iconImage
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.openPowerMenu
import com.godeck.launcher.ui.play
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.ui.topBarSpace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ================================================================== shared

/** What every Home layout draws from. */
internal data class HomeData(val recent: List<Game>, val games: List<Game>, val pinned: List<Game>, val loaded: Boolean)

/** One thing a layout can show: a game or app, or a shortcut such as Settings. */
internal class HomeItem(
    val key: String,
    val title: String,
    val subtitle: String? = null,
    val game: Game? = null,
    val icon: ImageVector? = null,
    val onOptions: (() -> Unit)? = null,
    val onOpen: () -> Unit,
)

private fun gameItem(g: Game, app: GoDeckApp, state: AppState) = HomeItem(
    key = "g:${g.packageName}",
    title = g.name,
    subtitle = if (g.isGame) recentSubtitle(g) else "APP",
    game = g,
    onOptions = { state.openGameOptions(app, g) },
) {
    // Games open their page; regular apps open straight away, as on the classic Home.
    if (g.isGame) state.push(Screen.Detail(g.packageName)) else state.play(app, g)
}

private fun libraryItem(state: AppState, title: String) =
    HomeItem("nav:library:$title", title, "EVERYTHING INSTALLED", icon = Icons.Default.GridView) { state.push(Screen.Library()) }

private fun mediaItem(state: AppState) =
    HomeItem("nav:media", "Photos & videos", "SCREENSHOTS AND CLIPS", icon = Icons.Default.PhotoLibrary) { state.navigateRoot(Screen.Media) }

private fun settingsItem(state: AppState) =
    HomeItem("nav:settings", "Settings", "GODECK SETTINGS", icon = Icons.Default.Settings) { state.navigateRoot(Screen.Settings) }

private fun quickAccessItem(state: AppState) =
    HomeItem("nav:qam", "Quick access", "CUSTOMISATION, PLUGINS AND MORE", icon = Icons.Default.Tune) { state.toggleQam() }

private fun placeholderItem(text: String) = HomeItem("nav:empty", text) {}

/** The focused game's art behind a layout. Waits for focus to settle before crossfading. */
@Composable
private fun HeroBackdrop(game: Game?, modifier: Modifier = Modifier, alpha: Float = 1f) {
    var shown by remember { mutableStateOf(game) }
    LaunchedEffect(game?.packageName) {
        if (shown != null) delay(140)
        shown = game
    }
    AnimatedContent(
        targetState = shown,
        transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(350, delayMillis = 60)) },
        contentKey = { it?.packageName },
        label = "backdrop",
        modifier = modifier.graphicsLayer { this.alpha = alpha },
    ) { g ->
        if (g != null) HeroArt(g, Modifier.fillMaxSize(), alignment = Alignment.Center) else Box(Modifier.fillMaxSize())
    }
}

/** Square-ish tile art for an item: cover for games, icon for apps and shortcuts. */
@Composable
private fun ItemTileArt(item: HomeItem, wide: Boolean = false) {
    val g = item.game
    when {
        g != null && g.isGame -> Box(Modifier.fillMaxSize()) {
            if (wide) WideArt(g) else CapsuleArt(g)
            StreamingBadge(g)
        }
        g != null -> Box(Modifier.fillMaxSize().background(Color(0xFF2A3038)), contentAlignment = Alignment.Center) {
            val icon = g.iconImage()
            if (icon != null) Image(icon, null, Modifier.fillMaxSize(0.55f))
        }
        else -> Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            item.icon?.let { Icon(it, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.42f)) }
        }
    }
}

/**
 * For layouts that move a selection themselves instead of moving focus between tiles: the whole
 * screen takes focus and reads the D-pad. A is acted on when released, like any other button.
 */
private fun Modifier.navHost(memory: FocusMemory, onMove: (Int) -> Unit, onSelect: () -> Unit): Modifier = this
    .onPreviewKeyEvent { e ->
        when (val code = e.nativeKeyEvent.keyCode) {
            AndroidKey.KEYCODE_DPAD_UP, AndroidKey.KEYCODE_DPAD_DOWN,
            AndroidKey.KEYCODE_DPAD_LEFT, AndroidKey.KEYCODE_DPAD_RIGHT -> {
                if (e.type == KeyEventType.KeyDown) onMove(code)
                true
            }
            AndroidKey.KEYCODE_DPAD_CENTER, AndroidKey.KEYCODE_ENTER -> {
                if (e.type == KeyEventType.KeyUp) onSelect()
                true
            }
            else -> false
        }
    }
    .remembered(memory, "nav")
    .focusable()

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun mix(a: Dp, b: Dp, t: Float) = a + (b - a) * t
private fun Color.mixWith(o: Color, t: Float) = Color(mix(red, o.red, t), mix(green, o.green, t), mix(blue, o.blue, t), 1f)

// ================================================================== PS5 style

/** Small square tiles across the top (the selected one larger, with its name), big art and Play below. */
@Composable
internal fun Ps5Home(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    var appsTab by rememberSaveable { mutableStateOf(false) }
    val items = remember(d, appsTab) {
        (if (appsTab) d.pinned else d.recent).map { gameItem(it, app, state) } +
            libraryItem(state, if (appsTab) "All apps" else "Game library")
    }
    var sel by rememberSaveable(appsTab) { mutableStateOf<String?>(null) }
    val current = items.firstOrNull { it.key == sel } ?: items.first()
    LaunchedEffect(current.key) { onSelect(current.game) }
    val memory = rememberFocusMemory("home-ps5", items.first().key)
    val side = if (ui.portrait) 20.dp else 40.dp

    Box(Modifier.fillMaxSize().background(Deck.Bg)) {
        HeroBackdrop(current.game, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.7f), 0.55f to Color.Black.copy(alpha = 0.15f), 1f to Color.Transparent),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.6f), 0.35f to Color.Transparent,
                    0.65f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f),
                ),
            ),
        )
        Column(Modifier.fillMaxSize().padding(top = topBarSpace() + 2.dp, bottom = bottomBarSpace() + 16.dp)) {
            Row(Modifier.padding(start = side - 6.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(false to "Games", true to "Apps").forEach { (apps, label) ->
                    val on = apps == appsTab
                    Text(
                        label, fontSize = 17.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        color = if (on) Color.White else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier
                            .remembered(memory, "tab:$label")
                            .deckFocus(RoundedCornerShape(4.dp)) { appsTab = apps }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyRow(
                Modifier.fillMaxWidth().height(126.dp).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = side, end = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(items, key = { it.key }) { item ->
                    val on = item.key == current.key
                    val size by animateDpAsState(if (on) 112.dp else 76.dp, spring(stiffness = 700f), label = "tile")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(size)
                                .remembered(memory, item.key)
                                .deckFocus(
                                    RoundedCornerShape(14.dp),
                                    onFocus = { sel = item.key },
                                    onLongClick = item.onOptions,
                                ) { if (ui.touch && !on) sel = item.key else item.onOpen() }
                                .shadow(8.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp)),
                        ) { ItemTileArt(item) }
                        AnimatedVisibility(on, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                            Text(
                                item.title, fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 14.dp, end = 4.dp).widthIn(max = 190.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(horizontal = side)) {
                val g = current.game
                if (g?.isGame == true && g.meta.logoUrl != null) {
                    coil3.compose.AsyncImage(
                        model = g.meta.logoUrl, contentDescription = g.name,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.CenterStart,
                        modifier = Modifier.fillMaxWidth(if (ui.portrait) 0.85f else 0.4f).height(92.dp),
                    )
                } else {
                    Text(
                        current.title, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, color = Color.White,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                current.subtitle?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.7f))
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillButton(
                        when { g?.cloud != null -> "Stream"; g?.isGame == true -> "Play"; else -> "Open" },
                        Icons.Default.PlayArrow.takeIf { g?.isGame == true },
                        primary = true, modifier = Modifier.remembered(memory, "btn:play"),
                    ) { if (g != null) state.play(app, g) else current.onOpen() }
                    if (g != null) {
                        if (g.isGame) RoundButton(Icons.Default.Info, Modifier.remembered(memory, "btn:info")) { state.push(Screen.Detail(g.packageName)) }
                        RoundButton(Icons.Default.MoreHoriz, Modifier.remembered(memory, "btn:more")) { state.openGameOptions(app, g) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillButton(label: String, icon: ImageVector?, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val light = primary || focused
    Row(
        modifier
            .height(44.dp)
            .deckFocus(RoundedCornerShape(22.dp), scaleOnFocus = 1.06f, interactionSource = src, onClick = onClick)
            .shadow(if (focused) 12.dp else 0.dp, RoundedCornerShape(22.dp))
            .background(if (light) Color.White else Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (light) Color(0xFF111111) else Color.White
        icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Box(
        modifier
            .size(44.dp)
            .deckFocus(CircleShape, scaleOnFocus = 1.06f, interactionSource = src, onClick = onClick)
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (focused) Color(0xFF111111) else Color.White, modifier = Modifier.size(22.dp))
    }
}

// ================================================================== Xbox Series style

/** A big tile for the latest game and smaller recent tiles beside it, then rows of pins. */
@Composable
internal fun XboxSeriesHome(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val recentItems = remember(d) { d.recent.take(10).map { gameItem(it, app, state) } + libraryItem(state, "My games & apps") }
    val rows = remember(d) {
        listOf(
            "Pinned" to d.pinned.map { gameItem(it, app, state) },
            "Favorites" to d.games.filter { it.favorite }.map { gameItem(it, app, state) },
            "Recently added" to d.games.sortedByDescending { it.installTime }.take(20).map { gameItem(it, app, state) },
        ).filter { it.second.isNotEmpty() }
    }
    var selGame by remember { mutableStateOf(d.recent.firstOrNull()) }
    var selTitle by remember { mutableStateOf(recentItems.first().title) }
    LaunchedEffect(selGame?.packageName) { onSelect(selGame) }
    val memory = rememberFocusMemory("home-xbox", "r:" + recentItems.first().key)
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val side = if (ui.portrait) 16.dp else 36.dp

    Box(Modifier.fillMaxSize().background(Deck.Bg)) {
        HeroBackdrop(selGame, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f), 0.3f to Color.Transparent,
                    0.62f to Color(0xFF0A0C0E).copy(alpha = 0.85f), 1f to Color(0xFF0A0C0E),
                ),
            ),
        )
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (scroll.value / 500f).coerceIn(0f, 0.85f) }.background(Color(0xFF0A0C0E)))
        Column(Modifier.fillMaxSize().padding(top = topBarSpace(), bottom = bottomBarSpace()).verticalScroll(scroll)) {
            Spacer(Modifier.height(if (ui.portrait) 170.dp else 64.dp))
            LazyRow(
                Modifier.fillMaxWidth().height(176.dp).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = side, end = side),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                itemsIndexed(recentItems, key = { _, it -> it.key }) { i, item ->
                    Box(
                        Modifier
                            .size(if (i == 0) 164.dp else 104.dp)
                            .remembered(memory, "r:" + item.key)
                            .deckFocus(
                                RoundedCornerShape(6.dp), scaleOnFocus = 1.05f,
                                onFocus = {
                                    item.game?.let { selGame = it }
                                    selTitle = item.title
                                    scope.launch { scroll.animateScrollTo(0) }
                                },
                                onLongClick = item.onOptions,
                            ) { item.onOpen() }
                            .shadow(10.dp, RoundedCornerShape(6.dp))
                            .clip(RoundedCornerShape(6.dp)),
                    ) { ItemTileArt(item) }
                }
            }
            Text(
                selTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = side, top = 10.dp, end = side),
            )
            rows.forEach { (title, list) ->
                Spacer(Modifier.height(24.dp))
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft, modifier = Modifier.padding(start = side, bottom = 10.dp))
                LazyRow(
                    Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(start = side, end = side),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.key }) { item ->
                        val game = item.game
                        val wide = game?.isGame == true
                        Box(
                            Modifier
                                .size(width = if (wide) 186.dp else 96.dp, height = 96.dp)
                                .remembered(memory, "$title:${item.key}")
                                .deckFocus(
                                    RoundedCornerShape(6.dp), scaleOnFocus = 1.05f,
                                    onFocus = { game?.let { selGame = it }; selTitle = item.title },
                                    onLongClick = item.onOptions,
                                ) { item.onOpen() }
                                .shadow(8.dp, RoundedCornerShape(6.dp))
                                .clip(RoundedCornerShape(6.dp)),
                        ) { ItemTileArt(item, wide = wide) }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

// ================================================================== Xbox 360 Blades style

private class Blade(val title: String, val color: Color, val items: List<HomeItem>)

/** Coloured panels stacked like tabs. Left and right (or LB and RB) flip between them. */
@Composable
internal fun BladesHome(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val blades = remember(d) {
        val favs = d.games.filter { it.favorite }.map { gameItem(it, app, state) }
        listOf(
            Blade(
                "favorites", Color(0xFFD9822B),
                favs.ifEmpty { listOf(placeholderItem("No favorites yet")) },
            ),
            Blade("games", Color(0xFF4E9F2D), d.recent.map { gameItem(it, app, state) } + libraryItem(state, "All games & apps")),
            Blade("apps", Color(0xFF2C7FC6), d.pinned.map { gameItem(it, app, state) } + libraryItem(state, "All apps")),
            Blade("media", Color(0xFFC23D77), listOf(mediaItem(state))),
            Blade("system", Color(0xFF6F7A86), listOf(settingsItem(state), quickAccessItem(state), libraryItem(state, "Library"))),
        )
    }
    var cur by rememberSaveable { mutableIntStateOf(1) }
    val idx = remember { mutableStateMapOf<Int, Int>() }
    fun sel(b: Int) = (idx[b] ?: 0).coerceIn(0, (blades[b].items.size - 1).coerceAtLeast(0))
    val item = blades[cur].items.getOrNull(sel(cur))
    LaunchedEffect(cur, item?.key) { onSelect(item?.game) }
    val memory = rememberFocusMemory("home-blades", "nav")
    fun flip(by: Int) { cur = (cur + by).coerceIn(0, blades.size - 1) }
    fun pick(i: Int) { if (i == sel(cur)) blades[cur].items.getOrNull(i)?.onOpen?.invoke() else idx[cur] = i }
    GamepadHandler { b ->
        when (b) {
            Btn.L1 -> { flip(-1); true }
            Btn.R1 -> { flip(1); true }
            else -> false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF15191D), Color(0xFF050607))))
            .navHost(
                memory,
                onMove = { code ->
                    val n = blades[cur].items.size
                    when (code) {
                        AndroidKey.KEYCODE_DPAD_LEFT -> flip(-1)
                        AndroidKey.KEYCODE_DPAD_RIGHT -> flip(1)
                        AndroidKey.KEYCODE_DPAD_UP -> idx[cur] = (sel(cur) - 1).coerceAtLeast(0)
                        AndroidKey.KEYCODE_DPAD_DOWN -> idx[cur] = (sel(cur) + 1).coerceAtMost(n - 1)
                    }
                },
                onSelect = { item?.onOpen?.invoke() },
            ),
    ) {
        val strip = if (ui.portrait) 24.dp else 30.dp
        Row(
            Modifier.fillMaxSize().padding(top = topBarSpace() + 6.dp, bottom = bottomBarSpace() + 10.dp, start = 10.dp, end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            blades.forEachIndexed { i, b -> if (i < cur) BladeStrip(b, strip) { cur = i } }
            AnimatedContent(
                targetState = cur,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(260)) { it * dir / 3 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(260)) { -it * dir / 3 } + fadeOut(tween(150)))
                },
                label = "blade",
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) { c -> BladePanel(blades[c], sel(c), ui.portrait, ::pick) }
            blades.forEachIndexed { i, b -> if (i > cur) BladeStrip(b, strip) { cur = i } }
        }
    }
}

@Composable
private fun BladeStrip(b: Blade, width: Dp, onTap: () -> Unit) {
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(listOf(b.color.mixWith(Color.White, 0.1f), b.color.mixWith(Color.Black, 0.45f))))
            .pointerInput(Unit) { detectTapGestures { onTap() } },
        contentAlignment = Alignment.TopCenter,
    ) {
        Text(
            b.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f), maxLines = 1,
            modifier = Modifier.padding(top = 12.dp).sideways(),
        )
    }
}

/** Lays text out reading bottom to top, taking the rotated size. */
private fun Modifier.sideways() = layout { m, _ ->
    val p = m.measure(Constraints())
    layout(p.height, p.width) {
        p.placeWithLayer((p.height - p.width) / 2, (p.width - p.height) / 2) { rotationZ = -90f }
    }
}

@Composable
private fun BladePanel(b: Blade, sel: Int, portrait: Boolean, onPick: (Int) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxSize()
            .shadow(16.dp, shape)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(b.color.mixWith(Color.White, 0.18f), b.color, b.color.mixWith(Color.Black, 0.6f)),
                    start = Offset.Zero, end = Offset.Infinite,
                ),
            ),
    ) {
        // A soft sheen across the top, like light catching the panel.
        Box(Modifier.fillMaxWidth().height(90.dp).background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent))))
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(b.title, fontSize = 34.sp, fontWeight = FontWeight.Light, color = Color.White)
            Spacer(Modifier.height(8.dp))
            val item = b.items.getOrNull(sel)
            if (portrait) {
                if (item != null) BladePreview(item, Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                BladeList(b, sel, onPick, Modifier.fillMaxWidth().weight(1f))
            } else {
                Row(Modifier.fillMaxSize()) {
                    BladeList(b, sel, onPick, Modifier.weight(0.46f).fillMaxHeight())
                    Spacer(Modifier.width(20.dp))
                    if (item != null) BladePreview(item, Modifier.weight(0.54f))
                }
            }
        }
    }
}

@Composable
private fun BladeList(b: Blade, sel: Int, onPick: (Int) -> Unit, modifier: Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(sel) {
        val visible = list.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (sel <= first || sel >= last) list.animateScrollToItem((sel - 2).coerceAtLeast(0))
    }
    LazyColumn(modifier, state = list, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(b.items, key = { _, it -> it.key }) { i, item ->
            val on = i == sel
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (on) Color.White.copy(alpha = 0.94f) else Color.Transparent)
                    .pointerInput(i) { detectTapGestures { onPick(i) } }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallIcon(item, 26.dp, dark = on)
                Spacer(Modifier.width(10.dp))
                Text(
                    item.title, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) Color(0xFF16191C) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SmallIcon(item: HomeItem, size: Dp, dark: Boolean = false) {
    val icon = item.game?.iconImage()
    when {
        icon != null -> Image(icon, null, Modifier.size(size))
        item.icon != null -> Icon(item.icon, null, tint = if (dark) Color(0xFF16191C) else Color.White, modifier = Modifier.size(size * 0.85f))
        else -> Spacer(Modifier.size(size))
    }
}

@Composable
private fun BladePreview(item: HomeItem, modifier: Modifier) {
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(460f / 215f).shadow(12.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp)),
        ) { ItemTileArt(item, wide = true) }
        Spacer(Modifier.height(10.dp))
        Text(item.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.subtitle?.let {
            Text(it, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

// ================================================================== PSP style

private class XmbCategory(val title: String, val icon: ImageVector, val items: List<HomeItem>)

private val XmbBg = Brush.linearGradient(
    listOf(Color(0xFF1A4E86), Color(0xFF0B2A50), Color(0xFF040E1C)),
    start = Offset.Zero, end = Offset.Infinite,
)

/** A row of categories with each one's items running up and down beneath it, over moving waves. */
@Composable
internal fun PspHome(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val cats = remember(d) {
        val favs = d.games.filter { it.favorite }.map { gameItem(it, app, state) }
        listOf(
            XmbCategory("Settings", Icons.Default.Settings, listOf(settingsItem(state), quickAccessItem(state))),
            XmbCategory("Media", Icons.Default.PhotoLibrary, listOf(mediaItem(state))),
            XmbCategory("Games", Icons.Default.SportsEsports, d.recent.map { gameItem(it, app, state) } + libraryItem(state, "All games & apps")),
            XmbCategory("Favorites", Icons.Default.Star, favs.ifEmpty { listOf(placeholderItem("No favorites yet")) }),
            XmbCategory("Apps", Icons.Default.Apps, d.pinned.map { gameItem(it, app, state) } + libraryItem(state, "All apps")),
        )
    }
    var cur by rememberSaveable { mutableIntStateOf(2) }
    val idx = remember { mutableStateMapOf<Int, Int>() }
    fun sel(c: Int) = (idx[c] ?: 0).coerceIn(0, (cats[c].items.size - 1).coerceAtLeast(0))
    val item = cats[cur].items.getOrNull(sel(cur))
    LaunchedEffect(cur, item?.key) { onSelect(item?.game) }
    val memory = rememberFocusMemory("home-psp", "nav")
    fun moveCat(by: Int) { cur = (cur + by).coerceIn(0, cats.size - 1) }
    fun moveItem(by: Int) { idx[cur] = (sel(cur) + by).coerceIn(0, (cats[cur].items.size - 1).coerceAtLeast(0)) }
    fun pick(i: Int) { if (i == sel(cur)) cats[cur].items.getOrNull(i)?.onOpen?.invoke() else idx[cur] = i }
    val catPos by animateFloatAsState(cur.toFloat(), spring(dampingRatio = 0.9f, stiffness = 450f), label = "cat")
    val topBar = topBarSpace()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(XmbBg)
            .navHost(
                memory,
                onMove = { code ->
                    when (code) {
                        AndroidKey.KEYCODE_DPAD_LEFT -> moveCat(-1)
                        AndroidKey.KEYCODE_DPAD_RIGHT -> moveCat(1)
                        AndroidKey.KEYCODE_DPAD_UP -> moveItem(-1)
                        AndroidKey.KEYCODE_DPAD_DOWN -> moveItem(1)
                    }
                },
                onSelect = { item?.onOpen?.invoke() },
            )
            .pointerInput(cats) {
                var dx = 0f
                var dy = 0f
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        if (abs(dx) > abs(dy)) {
                            if (abs(dx) > 50.dp.toPx()) moveCat(if (dx < 0) 1 else -1)
                        } else {
                            moveItem((-dy / 60.dp.toPx()).roundToInt())
                        }
                    },
                ) { change, amount -> change.consume(); dx += amount.x; dy += amount.y }
            },
    ) {
        HeroBackdrop(item?.game, Modifier.fillMaxSize(), alpha = 0.22f)
        XmbWaves(Modifier.fillMaxSize())

        val anchorX = maxWidth * (if (ui.portrait) 0.2f else 0.24f)
        val barY = topBar + maxHeight * (if (ui.portrait) 0.22f else 0.25f)
        val spacing = if (ui.portrait) 96.dp else 120.dp

        cats.forEachIndexed { i, c ->
            val rel = i - catPos
            val on = i == cur
            val e = (1f - abs(rel)).coerceIn(0f, 1f)
            Column(
                Modifier
                    .offset { IntOffset((anchorX + spacing * rel - 45.dp).roundToPx(), barY.roundToPx()) }
                    .width(90.dp)
                    .pointerInput(i) { detectTapGestures { cur = i } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    c.icon, c.title, tint = Color.White.copy(alpha = mix(0.55f, 1f, e)),
                    modifier = Modifier.size(mix(36.dp, 46.dp, e)),
                )
                Text(
                    c.title, fontSize = 13.sp, color = Color.White, maxLines = 1,
                    modifier = Modifier.padding(top = 4.dp).graphicsLayer { alpha = if (on) e else 0f },
                )
            }
        }

        AnimatedContent(
            targetState = cur,
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(110)) },
            label = "xmb",
            modifier = Modifier.fillMaxSize(),
        ) { c -> XmbItems(cats[c], sel(c), anchorX, barY, topBar, ::pick) }
    }
}

@Composable
private fun XmbItems(cat: XmbCategory, sel: Int, anchorX: Dp, barY: Dp, topBar: Dp, onPick: (Int) -> Unit) {
    val pos by animateFloatAsState(sel.toFloat(), spring(dampingRatio = 0.9f, stiffness = 500f), label = "items")
    val step = 58.dp
    val bigStep = 98.dp
    val below = barY + 86.dp
    val aboveFirst = barY - 12.dp - 52.dp
    Box(Modifier.fillMaxSize()) {
        cat.items.forEachIndexed { i, item ->
            val rel = i - pos
            if (abs(rel) > 10f) return@forEachIndexed
            val y = if (rel >= 0f) {
                below + bigStep * min(rel, 1f) + step * max(rel - 1f, 0f)
            } else {
                val t = -rel
                mix(below, aboveFirst, min(t, 1f)) - step * max(t - 1f, 0f)
            }
            val e = (1f - abs(rel)).coerceIn(0f, 1f)
            val wide = item.game?.isGame == true
            val w = if (wide) mix(92.dp, 160.dp, e) else mix(44.dp, 70.dp, e)
            val h = if (wide) w * (215f / 460f) else w
            // Items above the category bar fade out before they reach the top bar.
            val fade = ((y - topBar) / 40.dp).coerceIn(0f, 1f)
            Row(
                Modifier
                    .offset { IntOffset((anchorX - w / 2).roundToPx(), y.roundToPx()) }
                    .graphicsLayer { alpha = fade * mix(0.7f, 1f, e) }
                    .pointerInput(i) { detectTapGestures { onPick(i) } },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(w, h).then(if (wide) Modifier.shadow(mix(2.dp, 12.dp, e), RoundedCornerShape(3.dp)) else Modifier)
                        .clip(RoundedCornerShape(3.dp)),
                ) {
                    when {
                        wide -> { WideArt(item.game!!); StreamingBadge(item.game, 18.dp) }
                        item.game != null -> SmallIcon(item, w)
                        item.icon != null -> Icon(item.icon, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.8f).align(Alignment.Center))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        item.title, fontSize = mix(15f, 20f, e).sp, fontWeight = if (e > 0.5f) FontWeight.SemiBold else FontWeight.Normal,
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 420.dp),
                    )
                    if (e > 0.5f) item.subtitle?.let {
                        Text(
                            it, fontSize = 11.sp, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.75f),
                            modifier = Modifier.graphicsLayer { alpha = (e - 0.5f) * 2f },
                        )
                    }
                }
            }
        }
    }
}

/** Slow ribbons of light drifting across the screen. */
@Composable
private fun XmbWaves(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "waves")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "phase")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val steps = 60
        for (k in 0 until 3) {
            val base = h * (0.6f + k * 0.06f)
            val amp = h * (0.05f + 0.015f * k)
            val p = phase * (1f + 0.35f * k) + k * 1.7f
            fun top(x: Float) = base + amp * sin(x / w * 2f * PI.toFloat() * 0.9f + p)
            fun bottom(x: Float) = base + h * 0.035f + amp * 0.7f * sin(x / w * 2f * PI.toFloat() * 1.2f + p * 0.8f + 1.3f)
            val ribbon = Path()
            for (s in 0..steps) { val x = w * s / steps; if (s == 0) ribbon.moveTo(x, top(x)) else ribbon.lineTo(x, top(x)) }
            for (s in steps downTo 0) { val x = w * s / steps; ribbon.lineTo(x, bottom(x)) }
            ribbon.close()
            drawPath(
                ribbon,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.02f)), startY = base - amp, endY = base + amp + h * 0.05f),
            )
            val line = Path()
            for (s in 0..steps) { val x = w * s / steps; if (s == 0) line.moveTo(x, top(x)) else line.lineTo(x, top(x)) }
            drawPath(line, Color.White.copy(alpha = 0.28f), style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}

// ================================================================== PS Vita style

/** Pages of round bubbles, two staggered rows each, over the selected game's art. */
@Composable
internal fun VitaHome(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val items = remember(d) {
        val games = d.games.sortedWith(compareByDescending<Game> { it.lastPlayed }.thenByDescending { it.installTime })
        (games + d.pinned.filter { it !in games }).map { gameItem(it, app, state) } +
            listOf(libraryItem(state, "Library"), mediaItem(state), quickAccessItem(state), settingsItem(state))
    }
    val cols = if (ui.portrait) 3 else 5
    val rowsPerPage = if (ui.portrait) 4 else 2
    val pages = remember(items, cols, rowsPerPage) { items.chunked(cols * rowsPerPage) }
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    val current = items.firstOrNull { it.key == sel } ?: items.first()
    LaunchedEffect(current.key) { onSelect(current.game) }
    val memory = rememberFocusMemory("home-vita", items.first().key)
    var page by rememberSaveable { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3A2C6B), Color(0xFF13234A), Color(0xFF071022)), start = Offset.Zero, end = Offset.Infinite))) {
        HeroBackdrop(current.game, Modifier.fillMaxSize(), alpha = 0.45f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.5f)))))
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = topBarSpace(), bottom = bottomBarSpace()).clipToBounds()) {
            val pageH = maxHeight
            val bubble = if (ui.portrait) 86.dp else 100.dp
            // Pages flip as a whole (no scroll container, so focus moving never scrolls part-way).
            val pageAnim by animateFloatAsState(page.toFloat(), tween(380), label = "page")
            Column(
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .offset { IntOffset(0, -(pageAnim * pageH.toPx()).roundToInt()) }
                    .pointerInput(pages.size) {
                        var dy = 0f
                        detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = {
                            if (abs(dy) > 60.dp.toPx()) page = (page + if (dy < 0) 1 else -1).coerceIn(0, pages.size - 1)
                        }) { change, amount -> change.consume(); dy += amount }
                    },
            ) {
                pages.forEachIndexed { p, pageItems ->
                    Column(
                        Modifier.fillMaxWidth().height(pageH).padding(horizontal = if (ui.portrait) 10.dp else 70.dp),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        pageItems.chunked(cols).forEachIndexed { r, row ->
                            // Every other row sits half a bubble to the right, like the Vita's staggered grid.
                            Row(
                                Modifier.fillMaxWidth().padding(
                                    start = if (r % 2 == 1) bubble * 0.6f else 0.dp,
                                    end = if (r % 2 == 0) bubble * 0.6f else 0.dp,
                                ),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                row.forEach { item ->
                                    val on = item.key == current.key
                                    Column(Modifier.width(bubble + 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier
                                                .size(bubble)
                                                .remembered(memory, item.key)
                                                .deckFocus(
                                                    CircleShape, scaleOnFocus = 1.12f,
                                                    onFocus = {
                                                        sel = item.key
                                                        page = p
                                                    },
                                                    onLongClick = item.onOptions,
                                                ) { item.onOpen() }
                                                .shadow(10.dp, CircleShape)
                                                .clip(CircleShape)
                                                .background(Color(0xFF2A3038)),
                                        ) {
                                            ItemTileArt(item)
                                            // Glassy shine across the top of each bubble.
                                            Box(
                                                Modifier.fillMaxSize().background(
                                                    Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.45f to Color.White.copy(alpha = 0.04f), 1f to Color.Transparent),
                                                ),
                                            )
                                            Box(Modifier.fillMaxSize().border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape))
                                        }
                                        Text(
                                            item.title, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.padding(top = 8.dp).graphicsLayer { alpha = if (on || ui.touch) 1f else 0.75f },
                                        )
                                    }
                                }
                                repeat(cols - row.size) { Spacer(Modifier.width(bubble + 30.dp)) }
                            }
                        }
                        repeat(rowsPerPage - (pageItems.size + cols - 1) / cols) { Spacer(Modifier.height(bubble)) }
                    }
                }
            }
            // Page dots down the right edge.
            if (pages.size > 1) {
                Column(
                    Modifier.align(Alignment.CenterEnd).padding(end = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pages.indices.forEach { i ->
                        Box(
                            Modifier.size(8.dp).background(
                                if (i == page) Color.White else Color.White.copy(alpha = 0.35f), CircleShape,
                            ),
                        )
                    }
                }
            }
        }
    }
}

// ================================================================== Switch style

/** One row of big square tiles with a pulsing outline, and round shortcut buttons underneath. */
@Composable
internal fun SwitchHome(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val items = remember(d) { d.recent.take(12).map { gameItem(it, app, state) } + libraryItem(state, "All software") }
    val shortcuts = remember {
        listOf(
            HomeItem("s:library", "Library", icon = Icons.Default.GridView) { state.push(Screen.Library()) },
            HomeItem("s:media", "Album", icon = Icons.Default.PhotoLibrary) { state.navigateRoot(Screen.Media) },
            HomeItem("s:qam", "Quick access", icon = Icons.Default.Tune) { state.toggleQam() },
            HomeItem("s:settings", "Settings", icon = Icons.Default.Settings) { state.navigateRoot(Screen.Settings) },
            HomeItem("s:power", "Power", icon = Icons.Default.PowerSettingsNew) { state.openPowerMenu(ctx) },
        )
    }
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    var shortcut by remember { mutableStateOf<String?>(null) }
    val current = items.firstOrNull { it.key == sel } ?: items.first()
    LaunchedEffect(current.key) { onSelect(current.game) }
    val memory = rememberFocusMemory("home-switch", items.first().key)
    val side = if (ui.portrait) 16.dp else 48.dp
    val tile = if (ui.portrait) 190.dp else 220.dp

    Box(Modifier.fillMaxSize().background(Color(0xFF2D2D30))) {
        Column(Modifier.fillMaxSize().padding(top = topBarSpace(), bottom = bottomBarSpace())) {
            Spacer(Modifier.weight(0.6f))
            Text(
                current.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = SwitchCyan, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = side, end = side, bottom = 10.dp),
            )
            LazyRow(
                Modifier.fillMaxWidth().height(tile + 12.dp).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = side, end = side),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(items, key = { it.key }) { item ->
                    val src = remember { MutableInteractionSource() }
                    val focused by src.collectIsFocusedAsState()
                    Box(
                        Modifier
                            .size(tile)
                            .remembered(memory, item.key)
                            .deckFocus(
                                RoundedCornerShape(3.dp), ring = false, interactionSource = src,
                                onFocus = { sel = item.key; shortcut = null },
                                onLongClick = item.onOptions,
                            ) { if (ui.touch && item.key != current.key) sel = item.key else item.onOpen() }
                            .shadow(6.dp, RoundedCornerShape(3.dp))
                            .clip(RoundedCornerShape(3.dp)),
                    ) {
                        ItemTileArt(item)
                        if ((focused && !ui.touch) || (ui.touch && item.key == current.key)) PulseRing(RoundedCornerShape(3.dp))
                    }
                }
            }
            Spacer(Modifier.weight(0.45f))
            Row(
                Modifier.fillMaxWidth().focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(if (ui.portrait) 12.dp else 22.dp, Alignment.CenterHorizontally),
            ) {
                shortcuts.forEach { s ->
                    val src = remember { MutableInteractionSource() }
                    val focused by src.collectIsFocusedAsState()
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp)) {
                        Box(
                            Modifier
                                .size(54.dp)
                                .remembered(memory, s.key)
                                .deckFocus(CircleShape, ring = false, interactionSource = src, onFocus = { shortcut = s.key }) { s.onOpen() }
                                .background(Color(0xFF45454A), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(s.icon!!, s.title, tint = Color.White, modifier = Modifier.size(26.dp))
                            if (focused && !ui.touch) PulseRing(CircleShape)
                        }
                        Text(
                            s.title, fontSize = 11.sp, color = SwitchCyan, maxLines = 1,
                            modifier = Modifier.padding(top = 6.dp).graphicsLayer { alpha = if (focused && !ui.touch) 1f else 0f },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(0.35f))
        }
    }
}

private val SwitchCyan = Color(0xFF3CC8EF)

@Composable
private fun androidx.compose.foundation.layout.BoxScope.PulseRing(shape: androidx.compose.ui.graphics.Shape) {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(
        0.45f, 1f,
        infiniteRepeatable(tween(650), androidx.compose.animation.core.RepeatMode.Reverse), label = "pulseAlpha",
    )
    Box(Modifier.matchParentSize().graphicsLayer { alpha = a }.border(4.dp, SwitchCyan, shape))
}

// ================================================================== Wii U style

internal val WiiUBlueHome = Color(0xFF00A2E8)

/** Pages of rounded tiles on a light grid that scroll sideways, with round shortcuts along the bottom. */
@Composable
internal fun WiiUHome(d: HomeData, onSelect: (Game?) -> Unit) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val items = remember(d) {
        val games = d.games.sortedWith(compareByDescending<Game> { it.lastPlayed }.thenByDescending { it.installTime })
        (games + d.pinned.filter { it !in games }).map { gameItem(it, app, state) } + libraryItem(state, "All software")
    }
    val shortcuts = remember {
        listOf(
            HomeItem("s:library", "Library", icon = Icons.Default.GridView) { state.push(Screen.Library()) },
            HomeItem("s:media", "Album", icon = Icons.Default.PhotoLibrary) { state.navigateRoot(Screen.Media) },
            HomeItem("s:qam", "Quick access", icon = Icons.Default.Tune) { state.toggleQam() },
            HomeItem("s:settings", "System Settings", icon = Icons.Default.Settings) { state.navigateRoot(Screen.Settings) },
            HomeItem("s:power", "Power", icon = Icons.Default.PowerSettingsNew) { state.openPowerMenu(ctx) },
        )
    }
    var sel by rememberSaveable { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf<String?>(null) }
    val current = items.firstOrNull { it.key == sel } ?: items.first()
    LaunchedEffect(current.key) { onSelect(current.game) }
    val memory = rememberFocusMemory("home-wiiu", items.first().key)
    val rows = if (ui.portrait) 4 else 3
    val ink = Color(0xFF3C4148)

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFF4F6F8), Color(0xFFDDE3E9))))
            .drawBehind {
                // The menu's faint grid.
                val step = 26.dp.toPx()
                var x = 0f
                while (x < size.width) { drawLine(Color(0x14000000), Offset(x, 0f), Offset(x, size.height)); x += step }
                var y = 0f
                while (y < size.height) { drawLine(Color(0x14000000), Offset(0f, y), Offset(size.width, y)); y += step }
            },
    ) {
        // A darker band under the status bar, so the clock and battery stay readable.
        Box(Modifier.fillMaxWidth().height(topBarSpace()).background(Brush.verticalGradient(listOf(Color(0xFF4A5561), Color(0xFF6B7783)))))
        Column(Modifier.fillMaxSize().padding(top = topBarSpace(), bottom = bottomBarSpace())) {
            // The selected title in a white balloon at the top.
            Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                Text(
                    label ?: current.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .shadow(4.dp, RoundedCornerShape(20.dp))
                        .background(Color.White, RoundedCornerShape(20.dp))
                        .padding(horizontal = 22.dp, vertical = 7.dp),
                )
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val tile = ((maxHeight - 24.dp - 14.dp * (rows - 1)) / rows).coerceIn(60.dp, 140.dp)
                androidx.compose.foundation.lazy.grid.LazyHorizontalGrid(
                    rows = androidx.compose.foundation.lazy.grid.GridCells.Fixed(rows),
                    modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(horizontal = if (ui.portrait) 16.dp else 40.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                ) {
                    items(items.size, key = { items[it].key }) { i ->
                        val item = items[i]
                        val src = remember { MutableInteractionSource() }
                        val focused by src.collectIsFocusedAsState()
                        val on = (focused && !ui.touch) || (ui.touch && item.key == current.key)
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier
                                .size(tile)
                                .remembered(memory, item.key)
                                .deckFocus(
                                    shape, ring = false, scaleOnFocus = 1.06f, interactionSource = src,
                                    onFocus = { sel = item.key; label = null },
                                    onLongClick = item.onOptions,
                                ) { if (ui.touch && item.key != current.key) sel = item.key else item.onOpen() }
                                .then(if (on) Modifier.border(8.dp, WiiUBlueHome.copy(alpha = 0.25f), shape) else Modifier)
                                .shadow(if (on) 10.dp else 3.dp, shape)
                                .background(Color.White, shape)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(9.dp)),
                        ) {
                            if (item.game == null) {
                                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFEEF1F4), Color(0xFFD5DCE3)))), contentAlignment = Alignment.Center) {
                                    item.icon?.let { Icon(it, null, tint = Color(0xFF6A727B), modifier = Modifier.fillMaxSize(0.42f)) }
                                }
                            } else ItemTileArt(item)
                            if (on) Box(Modifier.matchParentSize().border(3.dp, WiiUBlueHome, RoundedCornerShape(9.dp)))
                        }
                    }
                }
            }
            // Round shortcuts, like the menu's bottom row.
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp).focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(if (ui.portrait) 14.dp else 26.dp, Alignment.CenterHorizontally),
            ) {
                shortcuts.forEach { s ->
                    val src = remember { MutableInteractionSource() }
                    val focused by src.collectIsFocusedAsState()
                    val on = focused && !ui.touch
                    Box(
                        Modifier
                            .size(50.dp)
                            .remembered(memory, s.key)
                            .deckFocus(CircleShape, ring = false, interactionSource = src, onFocus = { label = s.title }) { s.onOpen() }
                            .shadow(if (on) 8.dp else 3.dp, CircleShape)
                            .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFE6EAEE))), CircleShape)
                            .then(if (on) Modifier.border(3.dp, WiiUBlueHome, CircleShape) else Modifier.border(1.dp, Color(0x22000000), CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(s.icon!!, s.title, tint = if (on) WiiUBlueHome else Color(0xFF6A727B), modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

// ================================================================== picker previews

/** A small drawing of each layout for the Customisation picker. */
@Composable
internal fun HomeStylePreview(style: HomeStyle, modifier: Modifier = Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(4.dp))) {
        val w = size.width
        val h = size.height
        fun box(x: Float, y: Float, bw: Float, bh: Float, c: Color, r: Float = 3f) =
            drawRoundRect(c, Offset(x * w, y * h), Size(bw * w, bh * h), CornerRadius(r.dp.toPx()))
        val dim = Color.White.copy(alpha = 0.28f)
        val bright = Color.White.copy(alpha = 0.85f)
        when (style) {
            HomeStyle.Classic -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF3B4D63), Deck.Bg)))
                box(0.04f, 0.42f, 0.34f, 0.3f, bright)
                for (i in 0 until 4) box(0.41f + i * 0.14f, 0.43f, 0.12f, 0.28f, dim)
                for (i in 0 until 3) box(0.3f + i * 0.15f, 0.84f, 0.1f, 0.04f, dim, 1f)
            }
            HomeStyle.Ps5 -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFF233247), Color(0xFF0B1220))))
                box(0.05f, 0.12f, 0.12f, 0.24f, bright, 5f)
                box(0.19f, 0.2f, 0.16f, 0.06f, dim, 1f)
                for (i in 0 until 5) box(0.38f + i * 0.11f, 0.15f, 0.08f, 0.17f, dim, 4f)
                box(0.05f, 0.5f, 0.32f, 0.12f, Color.White.copy(alpha = 0.6f), 2f)
                box(0.05f, 0.74f, 0.15f, 0.12f, bright, 12f)
                drawCircle(dim, 0.06f * h, Offset(0.25f * w, 0.8f * h))
                drawCircle(dim, 0.06f * h, Offset(0.31f * w, 0.8f * h))
            }
            HomeStyle.XboxSeries -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF2E3B2C), Color(0xFF0A0C0E))))
                box(0.05f, 0.18f, 0.2f, 0.44f, bright)
                for (i in 0 until 5) box(0.27f + i * 0.14f, 0.34f, 0.12f, 0.28f, dim)
                for (i in 0 until 4) box(0.05f + i * 0.24f, 0.76f, 0.22f, 0.18f, Color.White.copy(alpha = 0.18f))
            }
            HomeStyle.Blades -> {
                drawRect(Color(0xFF0B0D10))
                drawRoundRect(
                    Brush.linearGradient(listOf(Color(0xFF6CBA4C), Color(0xFF2A5A18))),
                    Offset(0.04f * w, 0.08f * h), Size(0.68f * w, 0.84f * h), CornerRadius(4.dp.toPx()),
                )
                box(0.08f, 0.16f, 0.18f, 0.08f, bright, 1f)
                box(0.08f, 0.34f, 0.26f, 0.09f, bright, 2f)
                for (i in 0 until 4) box(0.08f, 0.48f + i * 0.1f, 0.22f, 0.05f, Color.White.copy(alpha = 0.45f), 1f)
                box(0.38f, 0.34f, 0.3f, 0.3f, Color.White.copy(alpha = 0.35f))
                listOf(Color(0xFF2C7FC6), Color(0xFFC23D77), Color(0xFF6F7A86)).forEachIndexed { i, c ->
                    box(0.74f + i * 0.08f, 0.08f, 0.07f, 0.84f, c)
                }
            }
            HomeStyle.Vita -> {
                drawRect(Brush.linearGradient(listOf(Color(0xFF5A3F9A), Color(0xFF13234A))))
                for (r in 0 until 2) for (c in 0 until 4) {
                    val x = (0.16f + c * 0.2f + (if (r == 1) 0.08f else 0f)) * w
                    val y = (0.32f + r * 0.38f) * h
                    drawCircle(if (r == 0 && c == 0) bright else Color.White.copy(alpha = 0.4f), 0.13f * h, Offset(x, y))
                    drawCircle(Color.White.copy(alpha = 0.7f), 0.13f * h, Offset(x, y), style = Stroke(1.dp.toPx()))
                }
                for (i in 0 until 3) drawCircle(if (i == 0) bright else dim, 0.025f * h, Offset(0.95f * w, (0.4f + i * 0.1f) * h))
            }
            HomeStyle.Switch -> {
                drawRect(Color(0xFF2D2D30))
                box(0.06f, 0.2f, 0.25f, 0.06f, SwitchCyan, 1f)
                for (i in 0 until 4) box(0.06f + i * 0.27f, 0.3f, 0.25f, 0.42f, if (i == 0) bright else dim, 1f)
                drawRoundRect(SwitchCyan, Offset(0.06f * w, 0.3f * h), Size(0.25f * w, 0.42f * h), CornerRadius(1.dp.toPx()), style = Stroke(2.dp.toPx()))
                for (i in 0 until 5) drawCircle(Color.White.copy(alpha = 0.3f), 0.055f * h, Offset((0.3f + i * 0.1f) * w, 0.86f * h))
            }
            HomeStyle.WiiU -> {
                drawRect(Brush.verticalGradient(listOf(Color(0xFFF4F6F8), Color(0xFFDDE3E9))))
                drawRect(Color(0xFF55606C), size = Size(w, 0.08f * h))
                box(0.36f, 0.12f, 0.28f, 0.07f, Color.White, 6f)
                for (r in 0 until 3) for (c in 0 until 5) {
                    val x = 0.08f + c * 0.175f
                    val y = 0.24f + r * 0.19f
                    box(x, y, 0.14f, 0.16f, Color.White, 3f)
                    box(x + 0.012f, y + 0.02f, 0.116f, 0.12f, if (r == 0 && c == 0) Color(0xFF9FB4C8) else Color(0xFFC9D2DB), 2f)
                }
                drawRoundRect(WiiUBlueHome, Offset(0.08f * w, 0.24f * h), Size(0.14f * w, 0.16f * h), CornerRadius(3.dp.toPx()), style = Stroke(2.dp.toPx()))
                for (i in 0 until 5) drawCircle(Color.White, 0.05f * h, Offset((0.3f + i * 0.1f) * w, 0.89f * h))
            }
            HomeStyle.Psp -> {
                drawRect(XmbBg)
                wavePreview(this)
                for (i in 0 until 5) drawCircle(if (i == 1) bright else dim, 0.055f * h, Offset((0.12f + i * 0.17f) * w, 0.22f * h))
                box(0.22f, 0.4f, 0.16f, 0.16f, bright, 2f)
                box(0.41f, 0.45f, 0.25f, 0.06f, bright, 1f)
                for (i in 0 until 3) {
                    box(0.24f, 0.62f + i * 0.12f, 0.1f, 0.08f, dim, 1f)
                    box(0.37f, 0.645f + i * 0.12f, 0.18f, 0.035f, dim, 1f)
                }
            }
        }
    }
}

private fun wavePreview(s: DrawScope) = with(s) {
    val w = size.width
    val h = size.height
    for (k in 0 until 2) {
        val path = Path()
        for (i in 0..30) {
            val x = w * i / 30
            val y = h * (0.62f + 0.08f * k) + h * 0.08f * sin(x / w * 6f + k * 1.5f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Color.White.copy(alpha = 0.3f), style = Stroke(1.dp.toPx()))
    }
}
