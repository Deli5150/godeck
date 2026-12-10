package com.godeck.launcher.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/**
 * Palette sampled from the handheld "gamepad UI" look: near-black blue backgrounds,
 * slate panels, a bright blue accent and a green play button.
 */
object Deck {
    val Bg = Color(0xFF0E141B)
    val BgTop = Color(0xFF0B0F14)
    val BgLight = Color(0xFF1B2129)
    val Panel = Color(0xFF10161D)
    val PanelRaised = Color(0xFF23262E)
    val PanelField = Color(0xFF33373F)
    val Hover = Color(0xFF3D4450)
    val Pill = Color(0xFF3A3F47)
    val IconButton = Color(0xFF2E333B)
    val BottomBar = Color(0xFF0B0D10)
    val Divider = Color(0xFF060708)

    val Accent = Color(0xFF1A9FFF)
    val AccentButton = Color(0xFF4BA3F5)
    val AccentDim = Color(0xFF1B6FB4)
    val Play = Color(0xFF59BF40)
    val PlayDark = Color(0xFF3F9B2A)

    val Text = Color(0xFFFFFFFF)
    val TextSoft = Color(0xFFDCDEDF)
    val TextLabel = Color(0xFFB8BCBF)
    val TextMuted = Color(0xFF8B929A)
    val TextDim = Color(0xFF67707B)
    val FocusRing = Color(0xFFD9DCDF)
    val BatteryGreen = Color(0xFF59BF40)
    val Badge = Color(0xFF4C6B22)
    val BadgeText = Color(0xFFA4D007)
}

/**
 * Every measurement in this UI is written as half of its pixel size on a 1920×1080
 * reference screenshot. We pin the density so the window is always 960dp wide, which makes
 * the layout match pixel-for-pixel on any 16:9 handheld (and stay proportional on 4:3 ones).
 */
const val DESIGN_WIDTH_DP = 960f

/** Held upright (phone style), the UI is laid out for a phone-width screen instead. */
const val PORTRAIT_DESIGN_WIDTH_DP = 440f

@Composable
fun GoDeckTheme(content: @Composable () -> Unit) {
    BoxWithConstraints {
        val ctxDensity = LocalDensity.current
        val widthPx = with(ctxDensity) { maxWidth.toPx() }
        val design = if (maxHeight > maxWidth) PORTRAIT_DESIGN_WIDTH_DP else DESIGN_WIDTH_DP
        val density = Density(density = widthPx / design, fontScale = 1f)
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
                content = content,
            )
        }
    }
}

object Type {
    /** Uppercase, tracked-out labels used for tabs, stat captions and button hints. */
    val Caps = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Deck.TextLabel)
    val CapsSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted)
    val Body = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, color = Deck.Text)
    val BodyLarge = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal, color = Deck.Text)
    val Title = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Deck.Text)
    val Section = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft)
    val Heading = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Deck.Text)
    val Stat = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Deck.Text)
    val StatLabel = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Deck.TextMuted)
}
