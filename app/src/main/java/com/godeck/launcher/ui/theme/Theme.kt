package com.godeck.launcher.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/** The colours the whole UI is drawn with. Each Home style has its own set. */
data class Palette(
    val bg: Color, val bgTop: Color, val bgLight: Color,
    val panel: Color, val panelRaised: Color, val panelField: Color,
    val hover: Color, val pill: Color, val iconButton: Color,
    val bottomBar: Color, val divider: Color,
    val accent: Color, val accentButton: Color, val accentDim: Color,
    val play: Color, val playDark: Color, val focusRing: Color,
    /** Text and icons on the UI's surfaces. Light systems (Wii U) use dark text. */
    val text: Color = Color(0xFFFFFFFF), val textSoft: Color = Color(0xFFDCDEDF), val textLabel: Color = Color(0xFFB8BCBF),
    val textMuted: Color = Color(0xFF8B929A), val textDim: Color = Color(0xFF67707B),
    /** Faint lines and tints over surfaces are this colour at low alpha. */
    val ink: Color = Color.White,
    /** What fades art behind text: dark under white text, light under dark text. */
    val scrim: Color = Color.Black,
    /** A focused button or chip that inverts: its fill and its text. */
    val focusFill: Color = Color.White, val onFocusFill: Color = Color.Black,
    val light: Boolean = false,
) {
    companion object {
        /** Sampled from the handheld "gamepad UI" look: near-black blues, slate panels, blue accent, green Play. */
        val SteamDeck = Palette(
            bg = Color(0xFF0E141B), bgTop = Color(0xFF0B0F14), bgLight = Color(0xFF1B2129),
            panel = Color(0xFF10161D), panelRaised = Color(0xFF23262E), panelField = Color(0xFF33373F),
            hover = Color(0xFF3D4450), pill = Color(0xFF3A3F47), iconButton = Color(0xFF2E333B),
            bottomBar = Color(0xFF0B0D10), divider = Color(0xFF060708),
            accent = Color(0xFF1A9FFF), accentButton = Color(0xFF4BA3F5), accentDim = Color(0xFF1B6FB4),
            play = Color(0xFF59BF40), playDark = Color(0xFF3F9B2A), focusRing = Color(0xFFD9DCDF),
        )
        /** Deep navy with a bright blue accent and white highlights. */
        val Ps5 = Palette(
            bg = Color(0xFF0A1424), bgTop = Color(0xFF07101D), bgLight = Color(0xFF16243B),
            panel = Color(0xFF0E1A2E), panelRaised = Color(0xFF18273F), panelField = Color(0xFF24354F),
            hover = Color(0xFF2B4166), pill = Color(0xFF2A3A55), iconButton = Color(0xFF1F2E47),
            bottomBar = Color(0xFF060D18), divider = Color(0xFF040A12),
            accent = Color(0xFF3D8EFF), accentButton = Color(0xFF5A9EFF), accentDim = Color(0xFF2460B8),
            play = Color(0xFF2F7DF6), playDark = Color(0xFF1E5FC4), focusRing = Color(0xFFFFFFFF),
        )
        /** Neutral charcoal with green. */
        val XboxSeries = Palette(
            bg = Color(0xFF0F1110), bgTop = Color(0xFF0B0C0B), bgLight = Color(0xFF1C201E),
            panel = Color(0xFF151816), panelRaised = Color(0xFF222624), panelField = Color(0xFF2E3330),
            hover = Color(0xFF38403B), pill = Color(0xFF353B37), iconButton = Color(0xFF2A2F2C),
            bottomBar = Color(0xFF0A0B0A), divider = Color(0xFF050605),
            accent = Color(0xFF3DB33D), accentButton = Color(0xFF4CC34C), accentDim = Color(0xFF237A23),
            play = Color(0xFF2CA243), playDark = Color(0xFF1E7E31), focusRing = Color(0xFFFFFFFF),
        )
        /** Dark green-black with lime highlights, like the blades. */
        val Blades = Palette(
            bg = Color(0xFF0C0F0B), bgTop = Color(0xFF080A07), bgLight = Color(0xFF1A2017),
            panel = Color(0xFF141912), panelRaised = Color(0xFF20281C), panelField = Color(0xFF2D3828),
            hover = Color(0xFF3F5536), pill = Color(0xFF34432D), iconButton = Color(0xFF283224),
            bottomBar = Color(0xFF080A07), divider = Color(0xFF040503),
            accent = Color(0xFF86C440), accentButton = Color(0xFF8FCB4B), accentDim = Color(0xFF4E7F22),
            play = Color(0xFF5BA829), playDark = Color(0xFF417D1B), focusRing = Color(0xFFF0F5E8),
        )
        /** Ocean blue with soft white, like the wave menu. */
        val Psp = Palette(
            bg = Color(0xFF07182F), bgTop = Color(0xFF051226), bgLight = Color(0xFF12294A),
            panel = Color(0xFF0B1F3C), panelRaised = Color(0xFF132D55), panelField = Color(0xFF1C3A68),
            hover = Color(0xFF26508C), pill = Color(0xFF1F4170), iconButton = Color(0xFF173560),
            bottomBar = Color(0xFF041024), divider = Color(0xFF020914),
            accent = Color(0xFF7CC2FF), accentButton = Color(0xFF5BA8F0), accentDim = Color(0xFF2E6FB0),
            play = Color(0xFF3D8BDA), playDark = Color(0xFF2A6AAD), focusRing = Color(0xFFFFFFFF),
        )
        /** Indigo and violet. */
        val Vita = Palette(
            bg = Color(0xFF120E26), bgTop = Color(0xFF0D0A1C), bgLight = Color(0xFF221B42),
            panel = Color(0xFF181332), panelRaised = Color(0xFF241D48), panelField = Color(0xFF30285A),
            hover = Color(0xFF3F346F), pill = Color(0xFF372D62), iconButton = Color(0xFF2A2250),
            bottomBar = Color(0xFF0C091A), divider = Color(0xFF07050F),
            accent = Color(0xFF8C9BFF), accentButton = Color(0xFF7D8CF5), accentDim = Color(0xFF4A55B8),
            play = Color(0xFF4F7DF0), playDark = Color(0xFF3A60C4), focusRing = Color(0xFFFFFFFF),
        )
        /** Flat greys with a cyan selection. */
        val Switch = Palette(
            bg = Color(0xFF2D2D30), bgTop = Color(0xFF272729), bgLight = Color(0xFF38383C),
            panel = Color(0xFF323235), panelRaised = Color(0xFF3C3C40), panelField = Color(0xFF47474C),
            hover = Color(0xFF505057), pill = Color(0xFF4A4A50), iconButton = Color(0xFF45454A),
            bottomBar = Color(0xFF252527), divider = Color(0xFF1E1E20),
            accent = Color(0xFF3CC8EF), accentButton = Color(0xFF34B5DA), accentDim = Color(0xFF2585A1),
            play = Color(0xFF2FB4DA), playDark = Color(0xFF2290B0), focusRing = Color(0xFF3CC8EF),
        )
        /** Light greys and white with the Wii U's bright blue, and dark text. */
        val WiiU = Palette(
            bg = Color(0xFFE6EBEF), bgTop = Color(0xFFF4F6F8), bgLight = Color(0xFFDCE2E8),
            panel = Color(0xFFF4F6F8), panelRaised = Color(0xFFFFFFFF), panelField = Color(0xFFE3E8ED),
            hover = Color(0xFFD3E8F5), pill = Color(0xFFDCE2E8), iconButton = Color(0xFFDDE3E9),
            bottomBar = Color(0xFFD3DAE1), divider = Color(0xFFC9D1D9),
            accent = Color(0xFF00A2E8), accentButton = Color(0xFF1AAEEA), accentDim = Color(0xFF0B76A8),
            play = Color(0xFF00A2E8), playDark = Color(0xFF0082BC), focusRing = Color(0xFF00A2E8),
            text = Color(0xFF2E3338), textSoft = Color(0xFF3C4249), textLabel = Color(0xFF555D66),
            textMuted = Color(0xFF6E7781), textDim = Color(0xFF959EA8),
            ink = Color.Black, scrim = Color.White,
            focusFill = Color(0xFF00A2E8), onFocusFill = Color.White,
            light = true,
        )
    }
}

/**
 * The UI's colours. They follow [palette], which is snapshot state, so switching the Home style
 * re-colours every screen and menu at once.
 */
object Deck {
    var palette by mutableStateOf(Palette.SteamDeck)

    val Bg get() = palette.bg
    val BgTop get() = palette.bgTop
    val BgLight get() = palette.bgLight
    val Panel get() = palette.panel
    val PanelRaised get() = palette.panelRaised
    val PanelField get() = palette.panelField
    val Hover get() = palette.hover
    val Pill get() = palette.pill
    val IconButton get() = palette.iconButton
    val BottomBar get() = palette.bottomBar
    val Divider get() = palette.divider

    val Accent get() = palette.accent
    val AccentButton get() = palette.accentButton
    val AccentDim get() = palette.accentDim
    val Play get() = palette.play
    val PlayDark get() = palette.playDark

    val Text get() = palette.text
    val TextSoft get() = palette.textSoft
    val TextLabel get() = palette.textLabel
    val TextMuted get() = palette.textMuted
    val TextDim get() = palette.textDim
    val Ink get() = palette.ink
    val Scrim get() = palette.scrim
    val FocusFill get() = palette.focusFill
    val OnFocusFill get() = palette.onFocusFill
    val Light get() = palette.light
    val FocusRing get() = palette.focusRing
    val BatteryGreen = Color(0xFF59BF40)
    val Badge = Color(0xFF4C6B22)
    val BadgeText = Color(0xFFA4D007)
}

fun paletteFor(style: com.godeck.launcher.data.HomeStyle): Palette = when (style) {
    com.godeck.launcher.data.HomeStyle.Classic -> Palette.SteamDeck
    com.godeck.launcher.data.HomeStyle.Ps5 -> Palette.Ps5
    com.godeck.launcher.data.HomeStyle.XboxSeries -> Palette.XboxSeries
    com.godeck.launcher.data.HomeStyle.Blades -> Palette.Blades
    com.godeck.launcher.data.HomeStyle.Psp -> Palette.Psp
    com.godeck.launcher.data.HomeStyle.Vita -> Palette.Vita
    com.godeck.launcher.data.HomeStyle.Switch -> Palette.Switch
    com.godeck.launcher.data.HomeStyle.WiiU -> Palette.WiiU
}

/**
 * Every measurement in this UI is written as half of its pixel size on a 1920×1080
 * reference screenshot. We pin the density so the window is always 960dp wide, which makes
 * the layout match pixel-for-pixel on any 16:9 handheld (and stay proportional on 4:3 ones).
 */
const val DESIGN_WIDTH_DP = 960f

/** The design's height (16:9): landscape screens wider than that are sized to fit it. */
const val DESIGN_HEIGHT_DP = 540f

/** Held upright (phone style), the UI is laid out for a phone-width screen instead. */
const val PORTRAIT_DESIGN_WIDTH_DP = 440f

@Composable
fun GoDeckTheme(phone: Boolean = false, content: @Composable () -> Unit) {
    BoxWithConstraints {
        val ctxDensity = LocalDensity.current
        val landscape = maxWidth >= maxHeight
        // Phone style keeps clear of the camera cut-out and the live navigation bar: size the UI to
        // the space that's left, so nothing ends up under the gesture handle or clipped.
        val insets = if (phone && landscape) {
            WindowInsets.displayCutout
                .union(WindowInsets.navigationBars)
        } else null
        val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
        val widthPx = with(ctxDensity) { maxWidth.toPx() } -
            (insets?.let { it.getLeft(ctxDensity, dir) + it.getRight(ctxDensity, dir) } ?: 0)
        val heightPx = with(ctxDensity) { maxHeight.toPx() } -
            (insets?.let { it.getTop(ctxDensity) + it.getBottom(ctxDensity) } ?: 0)
        val scale = if (maxHeight > maxWidth) widthPx / PORTRAIT_DESIGN_WIDTH_DP
        // Landscape: fit the 960×540 design inside the screen. Screens wider than 16:9 (most phones
        // are 19.5:9 to 21:9) are sized by their height, so nothing is squashed vertically; the extra
        // width just gives rows more room.
        else minOf(widthPx / DESIGN_WIDTH_DP, heightPx / DESIGN_HEIGHT_DP)
        val density = Density(density = scale, fontScale = 1f)
        CompositionLocalProvider(LocalDensity provides density) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Deck.Accent,
                    background = Deck.Bg,
                    surface = Deck.PanelRaised,
                    onPrimary = Deck.Text,
                    onBackground = Deck.Text,
                    onSurface = Deck.Text,
                ),
            ) {
                // The System UI's font for every piece of text that doesn't pick its own.
                val font = Skin.current.font
                if (font == null) content()
                else CompositionLocalProvider(
                    androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = font),
                    content = content,
                )
            }
        }
    }
}

object Type {
    /** Uppercase, tracked-out labels used for tabs, stat captions and button hints. */
    val Caps get() = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Deck.TextLabel, fontFamily = Skin.current.font)
    val CapsSmall get() = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted, fontFamily = Skin.current.font)
    val Body get() = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, color = Deck.Text, fontFamily = Skin.current.font)
    val BodyLarge get() = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal, color = Deck.Text, fontFamily = Skin.current.font)
    val Title get() = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Deck.Text, fontFamily = Skin.current.font)
    val Section get() = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft, fontFamily = Skin.current.font)
    val Heading get() = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Deck.Text, fontFamily = Skin.current.font)
    val Stat get() = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Deck.Text, fontFamily = Skin.current.font)
    val StatLabel get() = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Deck.TextMuted, fontFamily = Skin.current.font)
}
