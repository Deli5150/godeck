package com.godeck.launcher.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil3.compose.SubcomposeAsyncImage
import com.godeck.launcher.data.Game
import com.godeck.launcher.ui.theme.Deck
import java.util.concurrent.ConcurrentHashMap

// ------------------------------------------------------------------ icon helpers

private val iconCache = ConcurrentHashMap<String, ImageBitmap>()
private val colorCache = ConcurrentHashMap<String, Color>()

fun iconBitmap(pkg: String, d: Drawable?): ImageBitmap? {
    if (d == null) return null
    return iconCache.getOrPut(pkg) { d.toBitmap(192, 192, Bitmap.Config.ARGB_8888).asImageBitmap() }
}

/** A saturated "brand" colour pulled from the app icon, used to tint fallback artwork. */
fun iconColor(pkg: String, d: Drawable?): Color {
    if (d == null) return Deck.Hover
    return colorCache.getOrPut(pkg) {
        val bmp = d.toBitmap(24, 24, Bitmap.Config.ARGB_8888)
        var best = 0; var bestScore = -1f
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        val hsv = FloatArray(3)
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            val c = bmp.getPixel(x, y)
            if (android.graphics.Color.alpha(c) < 200) continue
            android.graphics.Color.colorToHSV(c, hsv)
            val score = hsv[1] * hsv[2]
            if (score > bestScore) { bestScore = score; best = c }
            r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c); n++
        }
        val chosen = if (bestScore > 0.25f) Color(best) else if (n > 0) Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt()) else Deck.Hover
        // Keep it moody so white text stays readable.
        lerp(chosen, Color.Black, 0.45f)
    }
}

// ------------------------------------------------------------------ artwork composables

@Composable
private fun RemoteArt(
    url: String?,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    fallback: @Composable BoxScope.() -> Unit,
) {
    if (url == null) {
        Box(modifier, content = fallback)
        return
    }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = contentScale,
        alignment = alignment,
        modifier = modifier,
        loading = { Box(Modifier.fillMaxSize(), content = fallback) },
        error = { Box(Modifier.fillMaxSize(), content = fallback) },
    )
}

/** Vertical 2:3 cover. */
@Composable
fun CapsuleArt(game: Game, modifier: Modifier = Modifier) {
    RemoteArt(game.meta.capsuleUrl, modifier.fillMaxSize()) { GeneratedCover(game, wide = false) }
}

/** Horizontal ~2.14:1 cover. Falls back to hero + logo, then to a generated cover. */
@Composable
fun WideArt(game: Game, modifier: Modifier = Modifier) {
    val m = game.meta
    when {
        m.wideUrl != null -> RemoteArt(m.wideUrl, modifier.fillMaxSize()) { GeneratedCover(game, wide = true) }
        m.heroUrl != null -> Box(modifier.fillMaxSize()) {
            RemoteArt(m.heroUrl, Modifier.fillMaxSize()) { GeneratedCover(game, wide = true) }
            if (m.logoUrl != null) {
                RemoteArt(
                    m.logoUrl,
                    Modifier.align(Alignment.Center).fillMaxWidth(0.6f).height(90.dp),
                    contentScale = ContentScale.Fit,
                ) {}
            }
        }
        else -> Box(modifier.fillMaxSize()) { GeneratedCover(game, wide = true) }
    }
}

/** Full-bleed background art. */
@Composable
fun HeroArt(game: Game, modifier: Modifier = Modifier, alignment: Alignment = Alignment.TopCenter) {
    RemoteArt(game.meta.heroUrl ?: game.meta.wideUrl, modifier.fillMaxSize(), alignment = alignment) {
        GeneratedHero(game)
    }
}

/** The title treatment drawn over a hero: SteamGridDB logo or big bold text. */
@Composable
fun LogoArt(game: Game, modifier: Modifier = Modifier, textSize: Int = 44) {
    RemoteArt(game.meta.logoUrl, modifier, contentScale = ContentScale.Fit) {
        Text(
            game.name,
            color = Color.White,
            fontSize = textSize.sp,
            lineHeight = (textSize * 1.05f).sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).shadow(0.dp),
        )
    }
}

@Composable
fun BoxScope.GeneratedCover(game: Game, wide: Boolean) {
    val icon = remember(game.packageName) { iconBitmap(game.packageName, game.icon) }
    val tint = remember(game.packageName) { iconColor(game.packageName, game.icon) }
    Box(
        Modifier
            .matchParentSize()
            .background(Brush.linearGradient(listOf(lerp(tint, Color.White, 0.08f), lerp(tint, Color.Black, 0.6f)))),
    ) {
        if (icon != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Image(
                icon, null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(40.dp).alpha(0.35f),
            )
        }
        Column(
            Modifier.matchParentSize().padding(if (wide) 14.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(if (wide) 0.5f else 0.8f))
            if (icon != null) {
                Image(
                    icon, null,
                    modifier = Modifier
                        .size(if (wide) 64.dp else 56.dp)
                        .shadow(10.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp)),
                )
            }
            Spacer(Modifier.weight(if (wide) 0.25f else 0.5f))
            Text(
                game.name.uppercase(),
                color = Color.White,
                fontSize = if (wide) 18.sp else 13.sp,
                lineHeight = if (wide) 20.sp else 15.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(if (wide) 0.3f else 0.4f))
        }
    }
}

@Composable
fun BoxScope.GeneratedHero(game: Game) {
    val icon = remember(game.packageName) { iconBitmap(game.packageName, game.icon) }
    val tint = remember(game.packageName) { iconColor(game.packageName, game.icon) }
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(tint, Deck.Bg)))) {
        if (icon != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Image(
                icon, null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(80.dp).alpha(0.4f),
            )
        }
        // Keep generated heroes moody so they read like real key art behind white text.
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.25f)))
    }
}
