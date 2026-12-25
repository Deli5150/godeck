@file:OptIn(ExperimentalFoundationApi::class)

package com.godeck.launcher.ui.components

import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.skinRing
import com.godeck.launcher.ui.theme.pulseBorder
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.godeck.launcher.data.SettingsState
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ------------------------------------------------------------------ focus

/**
 * Clickable + focusable with the handheld-style focus treatment: a light outline,
 * soft glow and a small scale-up. [onFocus] fires when the element gains focus.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.deckFocus(
    shape: Shape = RoundedCornerShape(2.dp),
    scaleOnFocus: Float = 1.0f,
    ring: Boolean = true,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    // Used by touch (phone style, no controller): no selection outline or zoom at all.
    val touch = com.godeck.launcher.ui.LocalDeviceUi.current.touch
    val focused = source.collectIsFocusedAsState().value && !touch
    val currentOnFocus by rememberUpdatedState(onFocus)
    val zooms = scaleOnFocus != 1f
    val scale = remember { Animatable(1f) }
    if (zooms) {
        LaunchedEffect(focused) {
            scale.animateTo(if (focused) scaleOnFocus else 1f, spring(dampingRatio = 0.75f, stiffness = 900f))
        }
    }
    this
        // Read the animated value in the draw phase only: no recomposition per frame.
        .then(if (zooms) Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value } else Modifier)
        // The outline follows the Home UI's platform (GoDeck's own: hairline + faint halo).
        .skinRing(ring && focused, shape)
        // Fires in the same frame focus moves, so backgrounds/titles update without lag.
        .onFocusChanged { if (it.isFocused) currentOnFocus?.invoke() }
        .combinedClickable(
            interactionSource = source,
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

@Composable
fun rememberFocusState(): Pair<MutableInteractionSource, Boolean> {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // Focus highlights only matter with a controller; by touch nothing looks "selected".
    return source to (focused && !com.godeck.launcher.ui.LocalDeviceUi.current.touch)
}

// ------------------------------------------------------------------ system status

@Composable
fun rememberBattery(): Pair<Int, Boolean> {
    val ctx = LocalContext.current
    var level by remember { mutableStateOf(100) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(ctx) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (l >= 0) level = l * 100 / sc
                val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        ctx.registerReceiver(r, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { ctx.unregisterReceiver(r) }
    }
    return level to charging
}

@Composable
fun rememberOnline(): Boolean {
    val ctx = LocalContext.current
    val cm = remember { ctx.getSystemService(ConnectivityManager::class.java) }
    var online by remember {
        mutableStateOf(cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
    }
    DisposableEffect(cm) {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) {
                online = cm.activeNetwork != null && cm.activeNetwork != network
            }
        }
        cm.registerDefaultNetworkCallback(cb)
        onDispose { cm.unregisterNetworkCallback(cb) }
    }
    return online
}

@Composable
fun rememberClock(use24h: Boolean): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 50)
        }
    }
    val fmt = remember(use24h) { SimpleDateFormat(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault()) }
    return fmt.format(Date(now))
}

// ------------------------------------------------------------------ top bar

@Composable
fun BatteryIcon(level: Int, charging: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 25.dp, height = 13.dp)) {
        val stroke = 1.6.dp.toPx()
        val nub = 2.dp.toPx()
        val bodyW = size.width - nub - 1.dp.toPx()
        drawRoundRect(
            Deck.Text, topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(bodyW - stroke, size.height - stroke),
            cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke),
        )
        drawRect(Deck.Text, topLeft = Offset(bodyW + 0.5.dp.toPx(), size.height * 0.3f), size = Size(nub, size.height * 0.4f))
        val inset = stroke + 1.2.dp.toPx()
        val fillW = (bodyW - inset * 2) * (level.coerceIn(0, 100) / 100f)
        drawRect(
            if (level <= 15 && !charging) Color(0xFFE5484D) else Deck.BatteryGreen,
            topLeft = Offset(inset, inset), size = Size(fillW, size.height - inset * 2),
        )
        if (charging) {
            // Lightning bolt across the middle of the battery, outlined so it reads on any fill.
            val bh = size.height * 1.05f
            val bw = bh * 0.62f
            val x0 = bodyW / 2f - bw / 2f
            val y0 = (size.height - bh) / 2f
            val bolt = androidx.compose.ui.graphics.Path().apply {
                fun p(x: Float, y: Float) = Offset(x0 + x * bw, y0 + y * bh)
                moveTo(p(0.66f, 0f).x, p(0.66f, 0f).y)
                listOf(0.10f to 0.58f, 0.46f to 0.58f, 0.34f to 1f, 0.90f to 0.40f, 0.54f to 0.40f)
                    .forEach { (x, y) -> p(x, y).let { lineTo(it.x, it.y) } }
                close()
            }
            drawPath(bolt, Color(0xFF14181F), style = Stroke(1.6.dp.toPx(), join = androidx.compose.ui.graphics.StrokeJoin.Round))
            drawPath(bolt, Color.White)
        }
    }
}

@Composable
fun Avatar(settings: SettingsState, avatarFile: File, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier
            .size(size)
            .border(1.5.dp, Brush.linearGradient(listOf(Color(0xFFE15BD6), Color(0xFF6A5BE1))), shape)
            .padding(1.5.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A4A6B), Color(0xFF1B2433)))),
        contentAlignment = Alignment.Center,
    ) {
        if (settings.hasAvatar) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(avatarFile)
                    .memoryCacheKey("avatar-${settings.avatarVersion}")
                    .diskCacheKey("avatar-${settings.avatarVersion}")
                    .build(),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
        } else {
            Text(
                settings.profileName.take(1).uppercase(),
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.5f).sp,
            )
        }
    }
}

/**
 * The status strip along the top: search, network, battery, clock and avatar.
 * [leading] replaces the search icon (Library puts its search field there).
 */
@Composable
fun TopBar(
    settings: SettingsState,
    avatarFile: File,
    modifier: Modifier = Modifier,
    scrim: Boolean = false,
    showSearch: Boolean = true,
    onSearch: () -> Unit = {},
    onAvatar: () -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
) {
    val (level, charging) = rememberBattery()
    val online = rememberOnline()
    val time = rememberClock(settings.use24hClock)
    val ui = com.godeck.launcher.ui.LocalDeviceUi.current
    // Upright phones get the two-row bar with big touch targets; sideways uses the slim handheld bar.
    val phone = ui.phone && ui.portrait
    val avatar = @Composable {
        Avatar(
            settings, avatarFile,
            // Touch only: D-pad navigation never wanders up into the status bar.
            Modifier.focusProperties { canFocus = false }.deckFocus(RoundedCornerShape(3.dp), ring = false, onClick = onAvatar),
            size = if (phone) 42.dp else 32.dp,
        )
    }
    val searchIcon = @Composable {
        Icon(
            Icons.Default.Search, "Search", tint = Deck.Text,
            // Bigger in phone style: it's a touch target in the corner.
            modifier = Modifier.size(if (phone) 30.dp else 20.dp).focusProperties { canFocus = false }.deckFocus(CircleShape, ring = false, onClick = onSearch),
        )
    }
    if (phone) {
        // Phone style upright: a status row in the band at the very top (time on the left, connection
        // and battery on the right, either side of the camera), then search on the left and the
        // profile on the right.
        Column(
            modifier
                .fillMaxWidth()
                .then(if (scrim) Modifier.background(Deck.Scrim.copy(alpha = 0.55f)) else Modifier),
        ) {
            Row(
                Modifier.fillMaxWidth().height(com.godeck.launcher.ui.LocalTopInset.current).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(time, color = Deck.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Icon(if (online) Icons.Default.Wifi else Icons.Default.WifiOff, null, tint = Deck.Text, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(10.dp))
                Text("$level%", color = Deck.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.width(4.dp))
                BatteryIcon(level, charging)
            }
            Row(
                Modifier.fillMaxWidth().height(com.godeck.launcher.ui.PHONE_TOP_BAR.dp).padding(start = 16.dp, end = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    leading != null -> Box(Modifier.weight(1f).padding(end = 12.dp)) { leading() }
                    showSearch -> { searchIcon(); Spacer(Modifier.weight(1f)) }
                    else -> Spacer(Modifier.weight(1f))
                }
                avatar()
            }
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (scrim) Modifier.background(Deck.Scrim.copy(alpha = 0.55f)) else Modifier)
            .padding(top = com.godeck.launcher.ui.LocalTopInset.current)
            .height(40.dp)
            // Phone style sideways: clear of the screen's rounded corners.
            .padding(
                start = maxOf(16.dp, com.godeck.launcher.ui.LocalBarEdges.current.topStart),
                end = maxOf(17.dp, com.godeck.launcher.ui.LocalBarEdges.current.topEnd),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The leading content (the Library's search box) takes whatever room the status icons leave.
        if (leading != null) Box(Modifier.weight(1f).padding(end = 12.dp)) { leading() }
        else Spacer(Modifier.weight(1f))
        val gap = if (com.godeck.launcher.ui.LocalDeviceUi.current.portrait) 14.dp else 22.dp
        if (showSearch) {
            Icon(
                Icons.Default.Search, "Search", tint = Deck.Text,
                // Bigger in phone style: it's a touch target in the corner.
            modifier = Modifier.size(if (ui.touch) 24.dp else 20.dp).focusProperties { canFocus = false }.deckFocus(CircleShape, ring = false, onClick = onSearch),
            )
            Spacer(Modifier.width(gap))
        }
        Icon(
            if (online) Icons.Default.Wifi else Icons.Default.WifiOff, null,
            tint = Deck.Text, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(gap))
        Text("$level%", color = Deck.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(4.dp))
        BatteryIcon(level, charging)
        Spacer(Modifier.width(gap))
        Text(time, color = Deck.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(20.dp))
        Avatar(
            settings, avatarFile,
            // Touch only: D-pad navigation never wanders up into the status bar.
            Modifier.focusProperties { canFocus = false }.deckFocus(RoundedCornerShape(3.dp), ring = false, onClick = onAvatar),
        )
    }
}

// ------------------------------------------------------------------ bottom bar

/** A single "button → action" hint in the bottom bar. */
data class Hint(val glyph: Glyph, val label: String)

enum class Glyph { A, B, X, Y, Options, View, L1, R1 }

/** The controller button style GoDeck draws (Quick access › Customisation). Defaults to Xbox. */
val LocalGlyphStyle = androidx.compose.runtime.compositionLocalOf { com.godeck.launcher.data.GlyphStyle.Xbox }

/**
 * A controller button. [style] forces a style (previews); otherwise the chosen one is used, and
 * nothing is drawn while a phone is used by touch.
 */
@Composable
fun ButtonGlyph(glyph: Glyph, modifier: Modifier = Modifier, style: com.godeck.launcher.data.GlyphStyle? = null) {
    if (style == null && com.godeck.launcher.ui.LocalDeviceUi.current.touch) return
    val st = style ?: LocalGlyphStyle.current
    when (glyph) {
        // Nintendo's + and − buttons.
        Glyph.Options, Glyph.View -> if (st == com.godeck.launcher.data.GlyphStyle.Nintendo) Box(
            modifier.size(20.dp).background(Color.White, CircleShape).glyphEdge(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (glyph == Glyph.Options) "+" else "−", color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        } else Box(
            modifier.size(width = 28.dp, height = 14.dp).background(Color.White, RoundedCornerShape(7.dp)).glyphEdge(RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (glyph == Glyph.View) Icons.Default.FilterNone else Icons.Default.Menu, null,
                tint = Color.Black, modifier = Modifier.size(if (glyph == Glyph.View) 10.dp else 12.dp),
            )
        }
        Glyph.L1, Glyph.R1 -> Box(
            modifier.size(width = 31.dp, height = 28.dp).background(Color.White, RoundedCornerShape(2.dp)).glyphEdge(RoundedCornerShape(2.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val left = glyph == Glyph.L1
            val label = when (st) {
                com.godeck.launcher.data.GlyphStyle.Xbox -> if (left) "LB" else "RB"
                com.godeck.launcher.data.GlyphStyle.PlayStation -> if (left) "L1" else "R1"
                com.godeck.launcher.data.GlyphStyle.Nintendo, com.godeck.launcher.data.GlyphStyle.Universal -> if (left) "L" else "R"
            }
            Text(label, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        else -> when (st) {
            com.godeck.launcher.data.GlyphStyle.Xbox -> Box(
                modifier.size(22.dp).background(Color.White, CircleShape).glyphEdge(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(glyph.name, color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            // Nintendo prints its letters at other positions: the bottom button (Xbox's A) is B, the
            // right one A, the left one Y and the top one X.
            com.godeck.launcher.data.GlyphStyle.Nintendo -> Box(
                modifier.size(22.dp).background(Color.White, CircleShape).glyphEdge(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val letter = when (glyph) { Glyph.A -> "B"; Glyph.B -> "A"; Glyph.X -> "Y"; else -> "X" }
                Text(letter, color = Color(0xFF2B2B2B), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            }
            com.godeck.launcher.data.GlyphStyle.PlayStation -> Canvas(modifier.size(22.dp)) {
                drawCircle(Color.White)
                if (Deck.Light) drawCircle(Color.Black.copy(alpha = 0.18f), style = Stroke(1.dp.toPx()))
                val c = center
                val k = size.minDimension
                val line = Stroke(width = 1.9.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
                when (glyph) {
                    // Cross (bottom button)
                    Glyph.A -> {
                        val d = k * 0.19f
                        drawLine(Color.Black, Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), line.width, cap = line.cap)
                        drawLine(Color.Black, Offset(c.x - d, c.y + d), Offset(c.x + d, c.y - d), line.width, cap = line.cap)
                    }
                    // Circle (right button)
                    Glyph.B -> drawCircle(Color.Black, radius = k * 0.22f, center = c, style = line)
                    // Square (left button)
                    Glyph.X -> {
                        val h = k * 0.2f
                        drawRect(Color.Black, Offset(c.x - h, c.y - h), Size(h * 2, h * 2), style = line)
                    }
                    // Triangle (top button)
                    else -> {
                        val r = k * 0.25f
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(c.x, c.y - r)
                            lineTo(c.x + r * 0.95f, c.y + r * 0.62f)
                            lineTo(c.x - r * 0.95f, c.y + r * 0.62f)
                            close()
                        }
                        drawPath(path, Color.Black, style = line)
                    }
                }
            }
            // Steam-style: all four face buttons, with the one to press filled in.
            com.godeck.launcher.data.GlyphStyle.Universal -> Canvas(modifier.size(22.dp)) {
                val k = size.minDimension
                val dot = k * 0.2f
                val off = k * 0.3f
                val c = center
                val spots = mapOf(
                    Glyph.Y to Offset(c.x, c.y - off),
                    Glyph.X to Offset(c.x - off, c.y),
                    Glyph.B to Offset(c.x + off, c.y),
                    Glyph.A to Offset(c.x, c.y + off),
                )
                spots.forEach { (g, p) ->
                    if (g == glyph) drawCircle(Color.White, radius = dot, center = p)
                    else drawCircle(Color.White.copy(alpha = 0.55f), radius = dot - 0.6.dp.toPx(), center = p, style = Stroke(1.2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
fun BottomBar(hints: List<Hint>, modifier: Modifier = Modifier, onMenu: () -> Unit = {}, onHint: (Glyph) -> Unit = {}) {
    val narrow = com.godeck.launcher.ui.LocalDeviceUi.current.portrait
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(Deck.BottomBar)
            .let {
                val side = if (com.godeck.launcher.ui.LocalDeviceUi.current.portrait) 14.dp else 25.dp
                val edges = com.godeck.launcher.ui.LocalBarEdges.current
                it.padding(start = maxOf(side, edges.bottomStart), end = maxOf(side, edges.bottomEnd))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            // Full bar height so the GoDeck pill and MENU are an easy touch target.
            Modifier.fillMaxHeight().deckFocus(RoundedCornerShape(12.dp), ring = false, onClick = onMenu).padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .height(22.dp)
                    .background(Color.White, RoundedCornerShape(11.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("GODECK", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
            // Upright screens are narrow: the GODECK pill alone is the menu button there, leaving
            // room for up to four button hints.
            if (!narrow) {
                Spacer(Modifier.width(9.dp))
                Text("MENU", color = Deck.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(if (narrow) 10.dp else 19.dp), verticalAlignment = Alignment.CenterVertically) {
            hints.forEach { h ->
                Row(
                    Modifier.fillMaxHeight().deckFocus(RoundedCornerShape(12.dp), ring = false) { onHint(h.glyph) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ButtonGlyph(h.glyph)
                    Spacer(Modifier.width(if (narrow) 6.dp else 9.dp))
                    Text(
                        h.label.uppercase(), color = Deck.Text, fontSize = if (narrow) 11.sp else 12.sp, fontWeight = FontWeight.Bold,
                        letterSpacing = if (narrow) 0.6.sp else 1.2.sp, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }
}

/** Section header tab row item ("WHAT'S NEW"-style). */
@Composable
fun CapsTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    count: Int? = null,
    pill: Boolean = true,
    solidSelected: Boolean = false,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val (src, focused) = rememberFocusState()
    val skin = com.godeck.launcher.ui.theme.Skin.current
    LaunchedEffect(focused) { if (focused) onFocus?.invoke() }
    if (skin != com.godeck.launcher.ui.theme.Skin.SteamDeck) {
        SkinTab(skin, label, selected, focused, count, src, modifier, onLongClick, onClick)
        return
    }
    val bg = when {
        focused -> Color.White
        selected && solidSelected -> Color.White
        selected && pill -> Deck.Pill
        else -> Color.Transparent
    }
    val fg = when {
        focused -> Color.Black
        selected && solidSelected -> Color.Black
        selected -> Color.White
        else -> Deck.TextLabel
    }
    Row(
        modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(bg)
            .combinedClickable(interactionSource = src, indication = null, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label.uppercase(), color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(count.toString(), color = if (focused || (selected && solidSelected)) Color.Black.copy(0.6f) else Deck.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * A tab in another platform's style: PS5 and Switch mark the selected tab with a line under
 * bold text, Xbox with a filled tab, the Xbox 360 blades with a lime tab in lower case, PSP
 * with glowing text, and Vita with a soft bubble.
 */
@Composable
private fun SkinTab(
    skin: com.godeck.launcher.ui.theme.Skin,
    label: String,
    selected: Boolean,
    focused: Boolean,
    count: Int?,
    src: MutableInteractionSource,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val shape = skin.buttonShape
    val underline = skin == Skin.Ps5 || skin == Skin.Switch || skin == Skin.Psp
    val bg = when {
        skin == Skin.Switch -> Color.Transparent
        focused -> com.godeck.launcher.ui.theme.skinButtonFill()
        selected && skin == Skin.XboxSeries -> Deck.Pill
        selected && skin == Skin.Blades -> Deck.Accent
        selected && skin == Skin.Vita -> Deck.Ink.copy(alpha = 0.18f)
        else -> Color.Transparent
    }
    val fg = when {
        focused && skin != Skin.Switch -> com.godeck.launcher.ui.theme.skinButtonText()
        selected && skin == Skin.Blades -> Color(0xFF0C0F0B)
        selected && skin == Skin.Switch -> com.godeck.launcher.ui.theme.SwitchCyan
        selected || focused -> Deck.Text
        else -> Deck.Ink.copy(alpha = 0.55f)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier
                .height(34.dp)
                .then(if (skin == Skin.Switch && focused) Modifier.pulseBorder(shape) else Modifier)
                .clip(shape)
                .background(bg)
                .combinedClickable(interactionSource = src, indication = null, onLongClick = onLongClick, onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                skin.tabLabel(label), color = fg, fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                style = if (skin == Skin.Psp && selected && !focused) androidx.compose.ui.text.TextStyle(
                    shadow = androidx.compose.ui.graphics.Shadow(Color.White.copy(alpha = 0.85f), blurRadius = 14f),
                ) else androidx.compose.ui.text.TextStyle.Default,
            )
            if (count != null) {
                Spacer(Modifier.width(7.dp))
                Text(count.toString(), color = fg.copy(alpha = 0.6f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }
        // PS5, PSP and Switch: a line under the selected tab.
        Box(
            Modifier.padding(top = 2.dp).width(28.dp).height(3.dp).clip(CircleShape)
                .background(
                    when {
                        !underline || !selected -> Color.Transparent
                        skin == Skin.Switch -> com.godeck.launcher.ui.theme.SwitchCyan
                        else -> Deck.Text
                    },
                ),
        )
    }
}

@Composable
fun MenuIcon(icon: ImageVector, tint: Color = Deck.Text, size: Dp = 20.dp) =
    Icon(icon, null, tint = tint, modifier = Modifier.size(size))

/** On a light System UI, a faint outline so white button glyphs don't vanish into the page. */
private fun Modifier.glyphEdge(shape: Shape): Modifier =
    if (Deck.Light) this.border(1.dp, Color.Black.copy(alpha = 0.18f), shape) else this
