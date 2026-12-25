package com.godeck.launcher.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.godeck.launcher.data.HomeStyle
import kotlin.math.PI
import kotlin.math.sin

/**
 * How the chosen Home UI's platform looks beyond its colours ([Palette]): how focus is shown,
 * tabs, buttons, panels and the screen backdrop. Every menu and screen reads it, so the whole
 * app takes on that platform's look. [Skin.SteamDeck] is GoDeck's own (the default) and keeps
 * everything exactly as designed.
 */
enum class Skin(
    /** Rounded corners of list rows and focus highlights. */
    val rowCorner: Dp,
    /** Rounded corners of pop-up panels and side menus. */
    val panelCorner: Dp,
    /** Buttons and tabs: fully round pills, or this corner. */
    val pill: Boolean,
    val buttonCorner: Dp,
    /** How tab labels are written: "GAMES", "Games" or "games". */
    val tabCase: TabCase,
) {
    SteamDeck(3.dp, 4.dp, pill = false, buttonCorner = 2.dp, tabCase = TabCase.Upper),
    Ps5(12.dp, 18.dp, pill = true, buttonCorner = 0.dp, tabCase = TabCase.Title),
    XboxSeries(6.dp, 10.dp, pill = false, buttonCorner = 6.dp, tabCase = TabCase.Title),
    Blades(0.dp, 0.dp, pill = false, buttonCorner = 0.dp, tabCase = TabCase.Lower),
    Psp(4.dp, 6.dp, pill = false, buttonCorner = 3.dp, tabCase = TabCase.Title),
    Vita(22.dp, 22.dp, pill = true, buttonCorner = 0.dp, tabCase = TabCase.Title),
    Switch(8.dp, 14.dp, pill = true, buttonCorner = 0.dp, tabCase = TabCase.Title),
    WiiU(10.dp, 16.dp, pill = true, buttonCorner = 0.dp, tabCase = TabCase.Title),
    ;

    val rowShape: Shape get() = RoundedCornerShape(rowCorner)
    val panelShape: Shape get() = if (panelCorner == 0.dp) RectangleShape else RoundedCornerShape(panelCorner)
    val buttonShape: Shape get() = if (pill) CircleShape else RoundedCornerShape(buttonCorner)

    fun tabLabel(s: String) = when (tabCase) {
        TabCase.Upper -> s.uppercase()
        TabCase.Lower -> s.lowercase()
        TabCase.Title -> s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            // Keep "r/Subreddit" and the like readable.
            .let { if (s.startsWith("r/", ignoreCase = true)) s else it }
    }

    companion object {
        /** The current skin: follows the Home UI (snapshot state, so everything re-themes at once). */
        var current by mutableStateOf(SteamDeck)

        fun forStyle(style: HomeStyle): Skin = when (style) {
            HomeStyle.Classic -> SteamDeck
            HomeStyle.Ps5 -> Ps5
            HomeStyle.XboxSeries -> XboxSeries
            HomeStyle.Blades -> Blades
            HomeStyle.Psp -> Psp
            HomeStyle.Vita -> Vita
            HomeStyle.Switch -> Switch
            HomeStyle.WiiU -> WiiU
        }
    }
}

enum class TabCase { Upper, Title, Lower }

/** Wii U's selection blue. */
val WiiUBlue = Color(0xFF00A2E8)

/** Switch's selection colour. */
val SwitchCyan = Color(0xFF3CC8EF)

/**
 * The focus outline around a focused element, in the current platform's style. GoDeck's own
 * (Steam Deck) is a light hairline with a faint halo.
 */
fun Modifier.skinRing(focused: Boolean, shape: Shape): Modifier = composed {
    if (!focused) return@composed this
    when (Skin.current) {
        Skin.SteamDeck -> this.border(6.dp, Color.White.copy(alpha = 0.10f), shape).border(1.5.dp, Deck.FocusRing, shape)
        // A bright white outline with a soft glow.
        Skin.Ps5 -> this.border(9.dp, Color.White.copy(alpha = 0.14f), shape).border(2.5.dp, Color.White, shape)
        // Xbox's thick white focus border.
        Skin.XboxSeries -> this.border(3.dp, Color.White, shape)
        Skin.Blades -> this.border(6.dp, Deck.Accent.copy(alpha = 0.25f), shape).border(2.dp, Deck.Accent, shape)
        // A glow more than an outline.
        Skin.Psp -> this.border(10.dp, Color.White.copy(alpha = 0.12f), shape).border(1.dp, Color.White.copy(alpha = 0.8f), shape)
        Skin.Vita -> this.border(7.dp, Deck.Accent.copy(alpha = 0.3f), shape).border(2.dp, Color.White, shape)
        // Switch's pulsing cyan frame.
        Skin.Switch -> this.pulseBorder(shape)
        // Wii U's bright blue frame with a soft glow.
        Skin.WiiU -> this.border(8.dp, WiiUBlue.copy(alpha = 0.25f), shape).border(3.dp, WiiUBlue, shape)
    }
}

/** A cyan frame that gently pulses (drawn only; no recomposition per frame). */
fun Modifier.pulseBorder(shape: Shape, width: Dp = 3.dp): Modifier = composed {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "pulseAlpha")
    drawWithContent {
        drawContent()
        val o = shape.createOutline(size, layoutDirection, this)
        drawOutline(o, SwitchCyan.copy(alpha = a), style = Stroke(width.toPx()))
    }
}

/**
 * The highlight of a focused list row (menus, settings, pop-ups). [steam] is GoDeck's own fill
 * for this row, kept as is for the Steam Deck look.
 */
fun Modifier.skinRow(focused: Boolean, steam: Color = Deck.Hover, steamShape: Shape? = null, idle: Color = Color.Transparent): Modifier = composed {
    val skin = Skin.current
    if (skin == Skin.SteamDeck) {
        val s = steamShape
        return@composed (if (s != null) this.clip(s) else this).background(if (focused) steam else idle)
    }
    val shape = skin.rowShape
    val base = this.clip(shape)
    if (!focused) return@composed base.background(idle)
    when (skin) {
        Skin.Ps5 -> base.background(Color.White.copy(alpha = 0.14f)).border(2.dp, Color.White, shape)
        Skin.XboxSeries -> base.background(Color.White)
        Skin.Blades -> base.background(Brush.horizontalGradient(listOf(Deck.Accent, Deck.AccentDim)))
        Skin.Psp -> base.background(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))))
        Skin.Vita -> base.background(Color.White.copy(alpha = 0.16f)).border(1.5.dp, Color.White, shape)
        Skin.Switch -> base.background(Deck.Hover).pulseBorder(shape)
        // A light row with the blue frame, like the Wii U's settings lists.
        Skin.WiiU -> base.background(Color(0xFFEAF4FA)).border(2.5.dp, WiiUBlue, shape)
        Skin.SteamDeck -> base
    }
}

/** Text colour on a list row, matching [skinRow]. */
fun skinRowText(focused: Boolean, normal: Color, steamFocused: Color = Color.White): Color = when {
    !focused -> normal
    Skin.current == Skin.SteamDeck -> steamFocused
    Skin.current == Skin.XboxSeries -> Color(0xFF101010)
    Skin.current == Skin.Blades -> Color(0xFF0C0F0B)
    Skin.current == Skin.WiiU -> Color(0xFF2E3338)
    else -> Color.White
}

/** Fill and text of a focused button. */
fun skinButtonFill(): Color = when (Skin.current) {
    Skin.Blades -> Deck.Accent
    Skin.Switch -> Deck.Hover
    Skin.Psp -> Color.White.copy(alpha = 0.9f)
    Skin.WiiU -> WiiUBlue
    else -> Color.White
}

fun skinButtonText(): Color = if (Skin.current == Skin.Switch || Skin.current == Skin.WiiU) Color.White else Color(0xFF0A0A0A)

/**
 * The background of screens and menus: the platform's own. GoDeck's own is [steam] (a flat
 * colour or the given brush). PSP has its drifting waves; Vita its floating bubbles.
 */
fun Modifier.skinBackdrop(steam: Brush? = null): Modifier = composed {
    when (Skin.current) {
        Skin.SteamDeck -> if (steam != null) this.background(steam) else this.background(Deck.Bg)
        Skin.Ps5 -> this.background(Deck.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(Color(0xFF1F4E9E).copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.85f, -size.height * 0.1f), radius = size.maxDimension * 0.75f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF0E2B5C).copy(alpha = 0.6f), Color.Transparent), center = Offset(0f, size.height), radius = size.maxDimension * 0.6f))
        }
        Skin.XboxSeries -> this.background(Deck.Bg).drawBehind {
            drawRect(Brush.radialGradient(listOf(Color(0xFF1E4A22).copy(alpha = 0.55f), Color.Transparent), center = Offset(size.width * 0.15f, -size.height * 0.15f), radius = size.maxDimension * 0.7f))
        }
        Skin.Blades -> this.background(Brush.verticalGradient(listOf(Color(0xFF1A2416), Deck.Bg, Color(0xFF070906)))).drawBehind {
            // Two soft diagonal streaks of light, like the dashboard's backdrop.
            for (k in 0..1) {
                val x0 = size.width * (0.35f + k * 0.3f)
                val band = size.width * 0.12f
                val p = Path().apply {
                    moveTo(x0, 0f); lineTo(x0 + band, 0f)
                    lineTo(x0 + band - size.height * 0.5f, size.height); lineTo(x0 - size.height * 0.5f, size.height); close()
                }
                drawPath(p, Brush.verticalGradient(listOf(Color(0xFF9BD55A).copy(alpha = 0.07f), Color.Transparent)))
            }
        }
        Skin.Psp -> {
            val t = rememberInfiniteTransition(label = "waves")
            val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "phase")
            this.background(Brush.verticalGradient(listOf(Color(0xFF0A2A57), Deck.Bg, Color(0xFF031021)))).drawBehind {
                val w = size.width
                val h = size.height
                val steps = 48
                for (k in 0 until 3) {
                    val base = h * (0.62f + k * 0.06f)
                    val amp = h * (0.05f + 0.015f * k)
                    val p = phase * (1f + 0.35f * k) + k * 1.7f
                    fun top(x: Float) = base + amp * sin(x / w * 2f * PI.toFloat() * 0.9f + p)
                    fun bottom(x: Float) = base + h * 0.035f + amp * 0.7f * sin(x / w * 2f * PI.toFloat() * 1.2f + p * 0.8f + 1.3f)
                    val ribbon = Path()
                    for (s in 0..steps) { val x = w * s / steps; if (s == 0) ribbon.moveTo(x, top(x)) else ribbon.lineTo(x, top(x)) }
                    for (s in steps downTo 0) { val x = w * s / steps; ribbon.lineTo(x, bottom(x)) }
                    ribbon.close()
                    drawPath(ribbon, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.015f)), startY = base - amp, endY = base + amp + h * 0.05f))
                    val line = Path()
                    for (s in 0..steps) { val x = w * s / steps; if (s == 0) line.moveTo(x, top(x)) else line.lineTo(x, top(x)) }
                    drawPath(line, Color.White.copy(alpha = 0.2f), style = Stroke(width = 1.5.dp.toPx()))
                }
            }
        }
        Skin.Vita -> {
            val t = rememberInfiniteTransition(label = "bubbles")
            val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "drift")
            this.background(Brush.linearGradient(listOf(Color(0xFF2E2358), Color(0xFF13234A), Color(0xFF071022)), start = Offset.Zero, end = Offset.Infinite)).drawBehind {
                // A few large, faint bubbles rising slowly.
                val spots = listOf(0.12f to 0.18f, 0.32f to 0.11f, 0.55f to 0.22f, 0.74f to 0.14f, 0.9f to 0.2f)
                spots.forEachIndexed { i, (fx, r) ->
                    val y = ((1.15f - ((drift + i * 0.23f) % 1f) * 1.3f)) * size.height
                    val c = Offset(size.width * fx, y)
                    val radius = size.minDimension * r
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.015f)), center = c, radius = radius), radius, c)
                    drawCircle(Color.White.copy(alpha = 0.06f), radius, c, style = Stroke(1.dp.toPx()))
                }
            }
        }
        Skin.Switch -> this.background(Color(0xFF2D2D30))
        // The Wii U menu's light background with its faint grid.
        Skin.WiiU -> this.background(Brush.verticalGradient(listOf(Color(0xFFF4F6F8), Color(0xFFDDE3E9)))).drawBehind {
            val step = 26.dp.toPx()
            var x = 0f
            while (x < size.width) { drawLine(Color.Black.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height)); x += step }
            var y = 0f
            while (y < size.height) { drawLine(Color.Black.copy(alpha = 0.06f), Offset(0f, y), Offset(size.width, y)); y += step }
        }
    }
}

/** A side menu or pop-up panel's background, in the platform's style. */
fun Modifier.skinPanel(color: Color = Deck.Panel, shape: Shape? = null): Modifier = composed {
    val skin = Skin.current
    if (skin == Skin.SteamDeck) return@composed this.background(color)
    val s = shape ?: skin.panelShape
    val fill = when (skin) {
        // Frosted, slightly see-through panels.
        Skin.Ps5, Skin.Vita, Skin.Psp -> color.copy(alpha = 0.94f)
        else -> color
    }
    this.clip(s).background(fill).border(1.dp, Deck.Ink.copy(alpha = if (skin == Skin.Blades) 0f else if (Deck.Light) 0.1f else 0.07f), s)
}
