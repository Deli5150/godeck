package com.godeck.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.SwitchCyan
import com.godeck.launcher.ui.theme.WiiUBlue
import com.godeck.launcher.ui.theme.pulseBorder

/*
 * The side menu (left) and Quick Access (right) drawn after the chosen System UI's platform.
 * GoDeck's own look (Steam Deck) doesn't use any of this.
 */

private val Ink = Color(0xFF2E3338)
private val BladeGreen = Color(0xFF4E9F2D)
private val BladeColors = listOf(Color(0xFF4E9F2D), Color(0xFF2C7FC6), Color(0xFFC23D77), Color(0xFFD9822B), Color(0xFF6F7A86), Color(0xFF7A4FB0))

private fun Color.mix(o: Color, t: Float) = Color(red + (o.red - red) * t, green + (o.green - green) * t, blue + (o.blue - blue) * t, alpha)

// ================================================================== side menu

/** The side menu's background and shape. */
fun Modifier.sideMenuPanel(): Modifier = composed {
    val skin = Skin.current
    val shape = RoundedCornerShape(topEnd = skin.panelCorner, bottomEnd = skin.panelCorner)
    when (skin) {
        Skin.SteamDeck -> this.background(Deck.Panel)
        Skin.Ps5 -> this.clip(shape).background(Brush.verticalGradient(listOf(Color(0xF2142640), Color(0xF20A1424))))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
        Skin.XboxSeries -> this.clip(shape).background(Color(0xFF1B1D1C)).border(1.dp, Color.White.copy(alpha = 0.06f), shape)
        // The menu is itself a blade.
        Skin.Blades -> this.clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)).background(
            Brush.linearGradient(listOf(BladeGreen.mix(Color.White, 0.18f), BladeGreen, BladeGreen.mix(Color.Black, 0.6f)), start = Offset.Zero, end = Offset.Infinite),
        )
        // No panel: the XMB fades in from the left over whatever is behind.
        Skin.Psp -> this.background(Brush.horizontalGradient(listOf(Color(0xF0061A36), Color(0xC0061A36), Color(0x00061A36))))
        Skin.Vita -> this.clip(shape).background(Brush.linearGradient(listOf(Color(0xF0302660), Color(0xF0151E44)), start = Offset.Zero, end = Offset.Infinite))
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape)
        Skin.Switch -> this.clip(shape).background(Color(0xFF2D2D30)).border(1.dp, Color.White.copy(alpha = 0.06f), shape)
        // Wii U: light, like its menus.
        Skin.WiiU -> this.clip(shape).background(Brush.verticalGradient(listOf(Color(0xFFF4F6F8), Color(0xFFDDE3E9)))).drawBehind {
            val step = 26.dp.toPx()
            var y = 0f
            while (y < size.height) { drawLine(Color(0x12000000), Offset(0f, y), Offset(size.width, y)); y += step }
            var x = 0f
            while (x < size.width) { drawLine(Color(0x12000000), Offset(x, 0f), Offset(x, size.height)); x += step }
        }
    }
}

/** What sits at the top of the side menu, in the space under the status bar. */
@Composable
fun SideMenuHeader(upright: Boolean) {
    val skin = Skin.current
    val h = if (upright) 0.dp else 40.dp
    when (skin) {
        Skin.XboxSeries -> Row(Modifier.fillMaxWidth().height(maxOf(h, 52.dp)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).background(Color(0xFF107C10), CircleShape), contentAlignment = Alignment.Center) {
                Text("G", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Text("Guide", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        Skin.Blades -> Text(
            "godeck", fontSize = 28.sp, fontWeight = FontWeight.Light, color = Color.White,
            modifier = Modifier.padding(start = 18.dp, top = 4.dp, bottom = 6.dp),
        )
        else -> Spacer(Modifier.height(h))
    }
}

/** One entry of the side menu. [modifier] carries focus and the click. */
@Composable
fun SideMenuRow(icon: ImageVector, label: String, active: Boolean, focused: Boolean, upright: Boolean, modifier: Modifier) {
    val skin = Skin.current
    val h = if (upright) 60.dp else 48.dp
    val font = if (upright) 22.sp else 17.sp
    val iconSize = if (upright) 26.dp else 20.dp
    val side = if (upright) 16.dp else 8.dp
    val shape: Shape = when (skin) {
        Skin.Ps5, Skin.Vita -> CircleShape
        Skin.WiiU -> RoundedCornerShape(10.dp)
        Skin.Switch -> RoundedCornerShape(4.dp)
        else -> RoundedCornerShape(3.dp)
    }
    val text = when {
        skin == Skin.WiiU -> if (focused) WiiUBlue.mix(Color.Black, 0.25f) else Ink
        focused && (skin == Skin.Ps5 || skin == Skin.XboxSeries || skin == Skin.Blades) -> Color(0xFF101010)
        focused && skin == Skin.Switch -> SwitchCyan
        focused || active -> Color.White
        skin == Skin.Psp -> Color.White.copy(alpha = 0.65f)
        else -> Deck.TextSoft
    }
    val rowFill = when {
        skin == Skin.WiiU -> Modifier.background(Color.White, shape).border(if (focused) 3.dp else 1.dp, if (focused) WiiUBlue else Color(0x1A000000), shape)
        !focused -> Modifier
        skin == Skin.Ps5 -> Modifier.background(Color.White, shape)
        skin == Skin.XboxSeries -> Modifier.background(Color.White, shape)
        skin == Skin.Blades -> Modifier.background(Color.White.copy(alpha = 0.94f), shape)
        skin == Skin.Vita -> Modifier.background(Color.White.copy(alpha = 0.16f), shape).border(1.5.dp, Color.White, shape)
        skin == Skin.Switch -> Modifier.background(Color(0xFF3A3A3E), shape).pulseBorder(shape)
        // PSP: a soft glow behind the entry rather than a highlight.
        skin == Skin.Psp -> Modifier.background(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent)), shape)
        else -> Modifier
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = side, vertical = if (skin == Skin.WiiU) 3.dp else 1.dp)
            .height(h)
            .then(rowFill)
            .clip(shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Xbox and Switch mark the current place with a bar down the left.
        val bar = when {
            skin == Skin.Switch && (focused || active) -> SwitchCyan
            skin == Skin.XboxSeries && active -> Color(0xFF107C10)
            else -> null
        }
        Box(Modifier.width(4.dp).fillMaxHeight().padding(vertical = 10.dp).background(bar ?: Color.Transparent))
        Spacer(Modifier.width(if (upright) 20.dp else 10.dp))
        when (skin) {
            // Vita: every icon sits in a glassy bubble.
            Skin.Vita -> Box(
                Modifier.size(iconSize + 14.dp).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.08f))))
                    .border(1.5.dp, if (focused) Deck.Accent else Color.White.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(iconSize - 2.dp)) }
            // PS5: icons in round buttons.
            Skin.Ps5 -> Box(
                Modifier.size(iconSize + 12.dp).background(if (focused) Color(0x1A000000) else Color.White.copy(alpha = 0.1f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = text, modifier = Modifier.size(iconSize - 2.dp)) }
            Skin.WiiU -> Icon(icon, null, tint = if (focused) WiiUBlue else Color(0xFF6A727B), modifier = Modifier.size(iconSize))
            Skin.Psp -> Icon(icon, null, tint = text, modifier = Modifier.size(if (focused) iconSize + 6.dp else iconSize))
            else -> Icon(icon, null, tint = text, modifier = Modifier.size(iconSize))
        }
        Spacer(Modifier.width(if (upright) 16.dp else 14.dp))
        Text(
            if (skin == Skin.Blades) label.lowercase() else label,
            fontSize = if (skin == Skin.Psp && focused) font * 1.15f else font,
            color = text,
            fontWeight = if (active || (focused && skin != Skin.XboxSeries)) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

// ================================================================== quick access

/** Xbox puts Quick Access's tabs in a row across the top, like the Guide. */
val qamTabsOnTop: Boolean get() = Skin.current == Skin.XboxSeries

/** Quick Access's tab strip, in the platform's style. */
@Composable
fun QamRail(
    icons: List<ImageVector>,
    selected: Int,
    onSelect: (Int) -> Unit,
    first: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val skin = Skin.current
    val horizontal = skin == Skin.XboxSeries
    val railBg = when (skin) {
        Skin.WiiU -> Modifier.background(Color(0xFFE6EBEF))
        Skin.Psp -> Modifier.background(Color(0xE6061A36))
        Skin.Blades -> Modifier.background(Color(0xFF0B0E0A))
        Skin.Ps5 -> Modifier.background(Color(0xF20C1828))
        Skin.Vita -> Modifier.background(Color(0xF0201A44))
        Skin.XboxSeries -> Modifier.background(Color(0xFF1B1D1C))
        else -> Modifier.background(Deck.Panel)
    }
    @Composable
    fun Tab(i: Int, icon: ImageVector) {
        val (src, focused) = rememberFocusState()
        LaunchedEffect(focused) { if (focused) onSelect(i) }
        val on = selected == i
        val slot = if (horizontal) Modifier.width(48.dp).fillMaxHeight() else Modifier.fillMaxWidth().height(if (skin == Skin.Blades) 58.dp else 60.dp)
        val tint: Color
        val deco: Modifier
        when (skin) {
            Skin.Ps5 -> {
                // Control Center: round buttons that turn white when picked.
                tint = if (focused || on) Color(0xFF101010) else Color.White
                deco = Modifier.padding(6.dp).clip(CircleShape)
                    .background(if (focused) Color.White else if (on) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.1f))
                    .then(if (focused) Modifier.border(2.dp, Color.White, CircleShape) else Modifier)
            }
            Skin.XboxSeries -> {
                tint = if (focused) Color(0xFF101010) else if (on) Color.White else Deck.TextMuted
                deco = Modifier.padding(4.dp).clip(RoundedCornerShape(4.dp)).background(if (focused) Color.White else Color.Transparent)
                    .drawBehind { if (on && !focused) drawRect(Color(0xFF107C10), Offset(0f, size.height - 3.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 3.dp.toPx())) }
            }
            Skin.Blades -> {
                // Each tab is a little blade of its own colour.
                val c = BladeColors[i % BladeColors.size]
                tint = Color.White
                deco = Modifier.padding(horizontal = if (on) 2.dp else 6.dp, vertical = 2.dp).clip(RoundedCornerShape(4.dp))
                    .background(Brush.verticalGradient(listOf(c.mix(Color.White, if (focused) 0.3f else 0.1f), c.mix(Color.Black, if (on) 0.25f else 0.5f))))
                    .then(if (focused) Modifier.border(2.dp, Color.White, RoundedCornerShape(4.dp)) else Modifier)
            }
            Skin.Psp -> {
                tint = if (on || focused) Color.White else Color.White.copy(alpha = 0.45f)
                deco = if (focused) Modifier.background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent))) else Modifier
            }
            Skin.Vita -> {
                tint = Color.White
                deco = Modifier.padding(6.dp).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (on) 0.42f else 0.22f), Color.White.copy(alpha = 0.06f))))
                    .border(if (focused) 2.5.dp else 1.dp, if (focused) Deck.Accent else Color.White.copy(alpha = 0.6f), CircleShape)
            }
            Skin.Switch -> {
                tint = if (on || focused) SwitchCyan else Deck.TextMuted
                deco = Modifier.padding(4.dp).clip(RoundedCornerShape(4.dp))
                    .background(if (focused) Color(0xFF3A3A3E) else Color.Transparent)
                    .then(if (focused) Modifier.pulseBorder(RoundedCornerShape(4.dp)) else Modifier)
                    .drawBehind { if (on) drawRect(SwitchCyan, Offset.Zero, androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            }
            Skin.WiiU -> {
                tint = if (on || focused) WiiUBlue else Color(0xFF6A727B)
                deco = Modifier.padding(5.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on || focused) Color.White else Color.Transparent)
                    .then(if (focused) Modifier.border(3.dp, WiiUBlue, RoundedCornerShape(10.dp)) else Modifier)
            }
            Skin.SteamDeck -> { tint = Color.White; deco = Modifier }
        }
        Box(
            slot
                .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                .clickable(src, null) { onSelect(i) }
                .then(deco),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(if (skin == Skin.Psp && (on || focused)) 28.dp else 22.dp))
        }
    }
    if (horizontal) {
        Row(modifier.fillMaxWidth().height(52.dp).then(railBg).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            icons.forEachIndexed { i, ic -> Tab(i, ic) }
        }
    } else {
        Column(modifier.width(if (skin == Skin.Vita || skin == Skin.Ps5) 52.dp else 48.dp).fillMaxHeight().then(railBg).padding(top = 8.dp)) {
            icons.forEachIndexed { i, ic -> Tab(i, ic) }
        }
    }
}

/** The background behind Quick Access's contents. */
fun Modifier.qamContent(): Modifier = composed {
    when (Skin.current) {
        Skin.SteamDeck -> this.background(androidx.compose.ui.graphics.lerp(Deck.Panel, Deck.PanelRaised, 0.25f))
        Skin.Ps5 -> this.background(Brush.verticalGradient(listOf(Color(0xF2162A46), Color(0xF20B1628))))
        Skin.XboxSeries -> this.background(Color(0xFF232625))
        // The content is a grey "system" blade.
        Skin.Blades -> {
            val c = Color(0xFF6F7A86)
            this.background(Brush.linearGradient(listOf(c.mix(Color.White, 0.1f), c.mix(Color.Black, 0.35f), c.mix(Color.Black, 0.7f)), start = Offset.Zero, end = Offset.Infinite))
        }
        Skin.Psp -> this.background(Brush.verticalGradient(listOf(Color(0xE60A2A57), Color(0xE6031021))))
        Skin.Vita -> this.background(Brush.linearGradient(listOf(Color(0xF0302660), Color(0xF0101A3C)), start = Offset.Zero, end = Offset.Infinite))
        Skin.Switch -> this.background(Color(0xFF323235))
        Skin.WiiU -> this.background(Brush.verticalGradient(listOf(Color(0xFFF7F9FA), Color(0xFFE3E8ED))))
    }
}
