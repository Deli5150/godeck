package com.godeck.launcher.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.Game
import com.godeck.launcher.ui.FocusMemory
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.bottomBarSpace
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.StreamingBadge
import com.godeck.launcher.ui.components.WideArt
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.iconImage
import com.godeck.launcher.ui.openGameOptions
import com.godeck.launcher.ui.play
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.SwitchCyan

/**
 * The Library's games and apps drawn the way each console's own library looks. Steam Deck keeps
 * GoDeck's cover grid; this is used for every other Home UI.
 */
@Composable
internal fun ColumnScope.SkinLibrary(
    items: List<Game>,
    tabKey: String,
    tabLabel: String,
    memory: FocusMemory,
    /** All Apps: A launches straight away instead of opening the game's page. */
    apps: Boolean,
    /** Streaming: pins and service badges, and the streaming options menu. */
    streaming: Boolean,
    onFocus: (Game) -> Unit,
) {
    val app = LocalApp.current
    val state = LocalAppState.current
    var cur by remember(tabKey) { mutableStateOf(items.firstOrNull()) }
    val current = items.firstOrNull { it.packageName == cur?.packageName } ?: items.firstOrNull()
    val lib = LibCtx(
        items = items,
        tabKey = tabKey,
        memory = memory,
        current = current,
        streaming = streaming,
        apps = apps,
        focus = { cur = it; onFocus(it) },
        open = { g ->
            if (apps || !g.isGame && g.cloud == null) state.play(app, g)
            else state.push(Screen.Detail(g.packageName, fromStreaming = streaming))
        },
        options = { g -> state.openGameOptions(app, g, fromStreaming = streaming) },
    )
    Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottomBarSpace())) {
        when (Skin.current) {
            Skin.Ps5 -> Ps5Library(lib)
            Skin.XboxSeries -> XboxLibrary(lib, tabLabel)
            Skin.Switch -> SwitchLibrary(lib)
            Skin.Blades -> BladesLibrary(lib, tabLabel, apps, streaming)
            Skin.Psp -> PspLibrary(lib)
            Skin.Vita -> VitaLibrary(lib)
            Skin.WiiU -> WiiULibrary(lib)
            Skin.SteamDeck -> {}
        }
    }
}

private class LibCtx(
    val items: List<Game>,
    val tabKey: String,
    val memory: FocusMemory,
    val current: Game?,
    val streaming: Boolean,
    /** All Apps: every entry shows its icon, as in an app drawer. */
    val apps: Boolean,
    val focus: (Game) -> Unit,
    val open: (Game) -> Unit,
    val options: (Game) -> Unit,
) {
    fun key(g: Game) = "lib:$tabKey:${g.packageName}"
}

// ================================================================== shared pieces

/** Cover art for games, the icon on a plain tile for apps. */
@Composable
private fun LibArt(g: Game, wide: Boolean = false, appBg: Color = Color(0xFF2A3038), badges: Boolean = false, icon: Boolean = false) {
    if (!icon && (g.isGame || g.cloud != null)) {
        Box(Modifier.fillMaxSize()) {
            if (wide) WideArt(g) else CapsuleArt(g)
            if (badges) StreamingBadge(g, all = true)
        }
    } else {
        Box(Modifier.fillMaxSize().background(appBg), contentAlignment = Alignment.Center) {
            val icon = g.iconImage()
            if (icon != null) Image(icon, null, Modifier.fillMaxSize(0.56f))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Marks(g: Game, streaming: Boolean) {
    if (g.favorite) {
        Box(
            Modifier.align(Alignment.BottomStart).padding(6.dp).size(18.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Star, null, tint = Color(0xFFFFC83D), modifier = Modifier.size(12.dp)) }
    }
    if (streaming && g.streamPinned) {
        Box(
            Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.PushPin, "Pinned", tint = Color.White, modifier = Modifier.size(14.dp)) }
    }
}

private fun subtitle(g: Game, apps: Boolean = false): String = if (!apps && (g.isGame || g.cloud != null)) recentSubtitle(g) else "APP"

/** A grid of square tiles, as on PS5, Xbox and Switch. */
@Composable
private fun SquareGrid(
    lib: LibCtx,
    cols: Int,
    shape: Shape,
    gap: Dp,
    side: Dp,
    top: Dp = 12.dp,
    scale: Float = 1.06f,
    appBg: Color = Color(0xFF2A3038),
    caption: @Composable (Game, Boolean) -> Unit = { _, _ -> },
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.(Game, Boolean) -> Unit = { _, _ -> },
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(cols),
        modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
        contentPadding = PaddingValues(start = side, end = side, top = top, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        items(lib.items, key = { it.packageName }) { g ->
            val src = remember { MutableInteractionSource() }
            val focused = src.collectIsFocusedAsState().value && !LocalDeviceUi.current.touch
            Column {
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .remembered(lib.memory, lib.key(g))
                        .deckFocus(
                            shape, scaleOnFocus = scale, interactionSource = src,
                            onFocus = { lib.focus(g) }, onLongClick = { lib.options(g) },
                        ) { lib.open(g) }
                        .shadow(6.dp, shape)
                        .clip(shape),
                ) {
                    LibArt(g, appBg = appBg, badges = lib.streaming, icon = lib.apps)
                    Marks(g, lib.streaming)
                    overlay(g, focused)
                }
                caption(g, focused)
            }
        }
    }
}

// ================================================================== PS5: Game Library

@Composable
private fun Ps5Library(lib: LibCtx) {
    val ui = LocalDeviceUi.current
    val shape = RoundedCornerShape(12.dp)
    SquareGrid(
        lib,
        cols = if (ui.portrait) 3 else 7,
        shape = shape,
        gap = if (ui.portrait) 14.dp else 18.dp,
        side = if (ui.portrait) 16.dp else 40.dp,
        top = 16.dp,
        scale = 1.08f,
        // The name shows under the selected tile only (always on a touch screen).
        caption = { g, focused ->
            Text(
                g.name, fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 10.dp, start = 2.dp).graphicsLayer { alpha = if (focused || ui.touch) 1f else 0f },
            )
        },
    )
}

// ================================================================== Xbox Series: My games & apps

@Composable
private fun XboxLibrary(lib: LibCtx, tabLabel: String) {
    val ui = LocalDeviceUi.current
    val side = if (ui.portrait) 16.dp else 28.dp
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(tabLabel, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.width(10.dp))
            Text("${lib.items.size}", fontSize = 15.sp, color = Deck.TextMuted, modifier = Modifier.padding(bottom = 3.dp))
        }
        SquareGrid(
            lib,
            cols = if (ui.portrait) 3 else 6,
            shape = RoundedCornerShape(4.dp),
            gap = 8.dp,
            side = side,
            scale = 1.04f,
            appBg = Color(0xFF2E3236),
            // The title in a dark strip across the bottom of the selected tile.
            overlay = { g, focused ->
                if (focused || ui.touch) {
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth()
                            .background(Color(0xF0101214))
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                    ) {
                        Text(g.name, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
        )
    }
}

// ================================================================== Switch: All Software

@Composable
private fun SwitchLibrary(lib: LibCtx) {
    val ui = LocalDeviceUi.current
    val side = if (ui.portrait) 16.dp else 48.dp
    Column(Modifier.fillMaxSize()) {
        // The selected title in cyan above the grid.
        Text(
            lib.current?.name ?: "", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = SwitchCyan, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = side, end = side, top = 4.dp, bottom = 2.dp),
        )
        SquareGrid(
            lib,
            cols = if (ui.portrait) 3 else 6,
            shape = RoundedCornerShape(3.dp),
            gap = 14.dp,
            side = side,
            scale = 1f,
            appBg = Color(0xFF45454A),
        )
    }
}

// ================================================================== Xbox 360 Blades: Game Library

@Composable
private fun BladesLibrary(lib: LibCtx, tabLabel: String, apps: Boolean, streaming: Boolean) {
    val ui = LocalDeviceUi.current
    val color = when {
        apps -> Color(0xFF2C7FC6)
        streaming -> Color(0xFFC23D77)
        lib.tabKey.startsWith("c:") -> Color(0xFFD9822B)
        else -> Color(0xFF4E9F2D)
    }
    fun Color.mix(o: Color, t: Float) = Color(red + (o.red - red) * t, green + (o.green - green) * t, blue + (o.blue - blue) * t)
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxSize()
            .padding(horizontal = if (ui.portrait) 10.dp else 24.dp, vertical = 6.dp)
            .shadow(14.dp, shape)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(color.mix(Color.White, 0.18f), color, color.mix(Color.Black, 0.6f)),
                    start = Offset.Zero, end = Offset.Infinite,
                ),
            ),
    ) {
        Box(Modifier.fillMaxWidth().height(80.dp).background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent))))
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
            Text(tabLabel.lowercase(), fontSize = 30.sp, fontWeight = FontWeight.Light, color = Color.White)
            Spacer(Modifier.height(6.dp))
            val g = lib.current
            if (ui.portrait) {
                if (g != null) BladeInfo(g, lib.apps, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                BladeRows(lib, Modifier.fillMaxWidth().weight(1f))
            } else {
                Row(Modifier.fillMaxSize()) {
                    BladeRows(lib, Modifier.weight(0.46f).fillMaxHeight())
                    Spacer(Modifier.width(20.dp))
                    if (g != null) BladeInfo(g, lib.apps, Modifier.weight(0.54f))
                }
            }
        }
    }
}

@Composable
private fun BladeRows(lib: LibCtx, modifier: Modifier) {
    val ui = LocalDeviceUi.current
    LazyColumn(modifier.focusRestorer().focusGroup(), verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(lib.items, key = { it.packageName }) { g ->
            val src = remember { MutableInteractionSource() }
            val focused = src.collectIsFocusedAsState().value
            // A touch screen has no focus: the first tap selects, the second opens.
            val on = if (ui.touch) g.packageName == lib.current?.packageName else focused
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .remembered(lib.memory, lib.key(g))
                    .deckFocus(
                        RoundedCornerShape(4.dp), ring = false, interactionSource = src,
                        onFocus = { lib.focus(g) }, onLongClick = { lib.options(g) },
                    ) { if (ui.touch && !on) lib.focus(g) else lib.open(g) }
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (on) Color.White.copy(alpha = 0.94f) else Color.Transparent)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = g.iconImage()
                if (icon != null) Image(icon, null, Modifier.size(26.dp)) else Spacer(Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    g.name, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) Color(0xFF16191C) else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun BladeInfo(g: Game, apps: Boolean, modifier: Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(460f / 215f).shadow(12.dp, RoundedCornerShape(6.dp)).clip(RoundedCornerShape(6.dp))) {
            LibArt(g, wide = true, badges = g.cloud != null, icon = apps, appBg = Color.Black.copy(alpha = 0.25f))
        }
        Spacer(Modifier.height(10.dp))
        Text(g.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle(g, apps), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.8f))
    }
}

// ================================================================== PSP: the XMB's Game column

@Composable
private fun PspLibrary(lib: LibCtx) {
    val ui = LocalDeviceUi.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val start = maxWidth * (if (ui.portrait) 0.08f else 0.18f)
        LazyColumn(
            Modifier.fillMaxSize().focusRestorer().focusGroup(),
            contentPadding = PaddingValues(start = start, end = 24.dp, top = 10.dp, bottom = maxHeight * 0.4f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(lib.items, key = { it.packageName }) { g ->
                val src = remember { MutableInteractionSource() }
                val focused = src.collectIsFocusedAsState().value
                val on = if (ui.touch) g.packageName == lib.current?.packageName else focused
                val e by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "xmb")
                val game = !lib.apps && (g.isGame || g.cloud != null)
                val w by animateDpAsState(if (game) (if (on) 160.dp else 92.dp) else (if (on) 70.dp else 44.dp), tween(180), label = "xmbW")
                val h = if (game) w * (215f / 460f) else w
                Row(
                    Modifier
                        .fillMaxWidth()
                        .remembered(lib.memory, lib.key(g))
                        .deckFocus(
                            RoundedCornerShape(3.dp), ring = false, interactionSource = src,
                            onFocus = { lib.focus(g) }, onLongClick = { lib.options(g) },
                        ) { if (ui.touch && !on) lib.focus(g) else lib.open(g) }
                        .padding(vertical = if (on) 10.dp else 2.dp)
                        .graphicsLayer { alpha = 0.7f + 0.3f * e },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(160.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(w, h).shadow(if (on) 12.dp else 2.dp, RoundedCornerShape(3.dp)).clip(RoundedCornerShape(3.dp))) {
                            if (game) LibArt(g, wide = true, badges = lib.streaming)
                            else g.iconImage()?.let { Image(it, null, Modifier.fillMaxSize()) }
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            g.name, fontSize = (15f + 5f * e).sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (on) Text(subtitle(g, lib.apps), fontSize = 11.sp, letterSpacing = 1.sp, color = Color.White.copy(alpha = 0.75f))
                    }
                }
            }
        }
    }
}

// ================================================================== PS Vita: bubbles

@Composable
private fun VitaLibrary(lib: LibCtx) {
    val ui = LocalDeviceUi.current
    val bubble = if (ui.portrait) 84.dp else 96.dp
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (ui.portrait) 3 else 6),
        modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(lib.items, key = { it.packageName }) { g ->
            val src = remember { MutableInteractionSource() }
            val focused = src.collectIsFocusedAsState().value
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(bubble)
                        .remembered(lib.memory, lib.key(g))
                        .deckFocus(
                            CircleShape, scaleOnFocus = 1.12f, interactionSource = src,
                            onFocus = { lib.focus(g) }, onLongClick = { lib.options(g) },
                        ) { lib.open(g) }
                        .shadow(10.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xFF2A3038)),
                ) {
                    LibArt(g, icon = lib.apps)
                    // Glassy shine across the top, and the bubble's white rim.
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.45f to Color.White.copy(alpha = 0.04f), 1f to Color.Transparent),
                        ),
                    )
                    Box(Modifier.fillMaxSize().border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape))
                }
                Text(
                    g.name, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp),
                )
            }
        }
    }
}

// ================================================================== Wii U: rounded tiles in white frames

@Composable
private fun WiiULibrary(lib: LibCtx) {
    val ui = LocalDeviceUi.current
    val outer = RoundedCornerShape(12.dp)
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (ui.portrait) 3 else 6),
        modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
        contentPadding = PaddingValues(start = if (ui.portrait) 16.dp else 40.dp, end = if (ui.portrait) 16.dp else 40.dp, top = 14.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(lib.items, key = { it.packageName }) { g ->
            val src = remember { MutableInteractionSource() }
            val focused = src.collectIsFocusedAsState().value && !ui.touch
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .remembered(lib.memory, lib.key(g))
                        .deckFocus(
                            outer, ring = false, scaleOnFocus = 1.06f, interactionSource = src,
                            onFocus = { lib.focus(g) }, onLongClick = { lib.options(g) },
                        ) { lib.open(g) }
                        .then(if (focused) Modifier.border(8.dp, com.godeck.launcher.ui.theme.WiiUBlue.copy(alpha = 0.25f), outer) else Modifier)
                        .shadow(if (focused) 10.dp else 3.dp, outer)
                        .background(Color(0xFFF2F4F6), outer)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(9.dp)),
                ) {
                    LibArt(g, appBg = Color(0xFFE3E8ED), badges = lib.streaming, icon = lib.apps)
                    Marks(g, lib.streaming)
                    if (focused) Box(Modifier.matchParentSize().border(3.dp, com.godeck.launcher.ui.theme.WiiUBlue, RoundedCornerShape(9.dp)))
                }
                Text(
                    g.name, fontSize = 12.sp, color = if (focused) Color.White else Deck.TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}
