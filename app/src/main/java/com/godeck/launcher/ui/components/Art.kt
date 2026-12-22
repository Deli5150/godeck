package com.godeck.launcher.ui.components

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.godeck.launcher.data.Game
import com.godeck.launcher.data.IconArt
import kotlinx.coroutines.delay
import com.godeck.launcher.ui.theme.Deck
import java.util.concurrent.ConcurrentHashMap

// ------------------------------------------------------------------ icon helpers

/** The app's icon, pre-rendered off the main thread by the repository. */
fun Game.iconImage(): ImageBitmap? = art?.icon

private fun Game.tint(): Color = art?.tint ?: IconArt.Fallback

// ------------------------------------------------------------------ artwork composables

/**
 * A remote image drawn over [fallback]. The fallback shows while loading or on error and is
 * dropped once the image arrives. AsyncImage avoids the subcomposition cost of
 * SubcomposeAsyncImage, which matters in grids with dozens of covers.
 */
@Composable
private fun RemoteArt(
    url: String?,
    modifier: Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    fallback: @Composable BoxScope.() -> Unit,
) {
    var loaded by remember(url) { mutableStateOf(false) }
    // Drop the fallback only after Coil's crossfade has finished, so there's no flash.
    var hideFallback by remember(url) { mutableStateOf(false) }
    LaunchedEffect(loaded) { if (loaded) { delay(260); hideFallback = true } }
    Box(modifier) {
        if (!hideFallback) fallback()
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.matchParentSize(),
                onState = { loaded = it is AsyncImagePainter.State.Success },
            )
        }
    }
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
    val url = game.meta.logoUrl
    var failed by remember(url) { mutableStateOf(false) }
    Box(modifier) {
        if (url == null || failed) {
            Text(
                game.name,
                color = Color.White,
                fontSize = textSize.sp,
                lineHeight = (textSize * 1.05f).sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize(),
                onState = { failed = it is AsyncImagePainter.State.Error },
            )
        }
    }
}

@Composable
fun BoxScope.GeneratedCover(game: Game, wide: Boolean) {
    val art = game.art
    val tint = game.tint()
    val bg = remember(tint) { Brush.linearGradient(listOf(lerp(tint, Color.White, 0.08f), lerp(tint, Color.Black, 0.6f))) }
    Box(Modifier.matchParentSize().background(bg)) {
        if (art != null) {
            Image(
                art.backdrop, null, contentScale = ContentScale.Crop, alpha = 0.35f,
                modifier = Modifier.matchParentSize(),
            )
        }
        Column(
            Modifier.matchParentSize().padding(if (wide) 14.dp else 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(if (wide) 0.5f else 0.8f))
            if (art != null) {
                Image(
                    art.icon, null,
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
    val art = game.art
    val tint = game.tint()
    val bg = remember(tint) { Brush.verticalGradient(listOf(tint, Deck.Bg)) }
    Box(Modifier.matchParentSize().background(bg)) {
        if (art != null) {
            Image(art.backdrop, null, contentScale = ContentScale.Crop, alpha = 0.4f, modifier = Modifier.matchParentSize())
        }
        // Keep generated heroes moody so they read like real key art behind white text.
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.25f)))
    }
}

/**
 * The streaming service's logo in the bottom-right corner of a cover, for games that stream from
 * the cloud (GeForce NOW, Xbox Cloud Gaming). Nothing for installed games.
 */
@Composable
fun BoxScope.StreamingBadge(game: Game, size: androidx.compose.ui.unit.Dp = 22.dp, all: Boolean = false) {
    // [all]: every service the game is on (Library's Streaming tab); otherwise the one it was last
    // streamed from (Home's Recent Games).
    val shown = if (all) game.clouds else listOfNotNull(game.lastCloud)
    if (shown.isEmpty()) return
    androidx.compose.foundation.layout.Row(
        Modifier.align(Alignment.BottomEnd).padding(8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        shown.forEach { cloud ->
            Image(
                androidx.compose.ui.res.painterResource(
                    if (cloud.service == com.godeck.launcher.data.XboxCloud.ID) com.godeck.launcher.R.drawable.badge_xbox_cloud
                    else com.godeck.launcher.R.drawable.badge_geforce_now,
                ),
                contentDescription = "Streams on ${cloud.serviceName}",
                modifier = Modifier
                    .shadow(4.dp, RoundedCornerShape(size / 4))
                    .clip(RoundedCornerShape(size / 4))
                    .size(size),
            )
        }
    }
}
