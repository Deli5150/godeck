package com.godeck.launcher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VisibilityOff
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.godeck.launcher.data.Game
import com.godeck.launcher.data.Integrations
import com.godeck.launcher.data.community.GameExtras
import com.godeck.launcher.data.community.StoreAchievement
import com.godeck.launcher.data.community.SteamCommunity
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck

// Tabs for games imported from GameNative / DroidDeck, filled from the game's store (Steam or
// GOG): the same achievements, icons and details those apps show.

// ====================================================================== Achievements

@Composable
fun AchievementsTab(game: Game, extras: GameExtras, loading: Boolean) {
    val list = extras.achievements
    val host = game.host?.label ?: game.cloud?.storeLabel ?: "the app"
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(bottom = 10.dp)) {
        Text("Achievements", fontSize = 17.sp, color = Color.White)
        if (!list.isNullOrEmpty()) {
            Spacer(Modifier.width(10.dp))
            Text("${list.size}", fontSize = 15.sp, color = Deck.TextMuted)
        }
    }
    when {
        !list.isNullOrEmpty() -> {
            // Most common first, like Steam's global list.
            val sorted = remember(list) { list.sortedByDescending { it.percent ?: -1f } }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.focusGroup()) {
                sorted.forEach { AchievementRow(it) }
            }
            Text(
                "Every achievement in the game, with how many players have it (from Steam). Your own unlocks are kept in $host.",
                fontSize = 11.sp, color = Deck.TextDim, modifier = Modifier.padding(top = 12.dp),
            )
        }
        list == null && loading -> Text("Loading achievements…", fontSize = 15.sp, color = Deck.TextMuted, fontStyle = FontStyle.Italic)
        list == null -> Text("Achievements couldn't be loaded. Check your connection and open this page again.", fontSize = 15.sp, color = Deck.TextMuted)
        else -> Text("No achievements were found for this game.", fontSize = 15.sp, color = Deck.TextMuted)
    }
}

@Composable
private fun AchievementRow(a: StoreAchievement) {
    val (src, focused) = rememberFocusState()
    val portrait = LocalDeviceUi.current.portrait
    // Hidden achievements keep their description secret until you ask for it.
    var revealed by rememberSaveable(a.name) { mutableStateOf(false) }
    val secret = a.hidden && !revealed
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (focused) Deck.Hover else Deck.PanelRaised, RoundedCornerShape(2.dp))
            .deckFocus(RoundedCornerShape(2.dp), ring = false, interactionSource = src) { if (a.hidden) revealed = !revealed }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (portrait) 48.dp else 56.dp).clip(RoundedCornerShape(2.dp)).background(Deck.Panel)) {
            AsyncImage(
                model = a.icon, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            if (secret) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VisibilityOff, null, tint = Deck.TextMuted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (LocalDeviceUi.current.touch) "Hidden achievement · tap to reveal" else "Hidden achievement · A to reveal",
                        fontSize = 13.sp, color = Deck.TextMuted, fontStyle = FontStyle.Italic,
                    )
                }
            } else if (a.description.isNotBlank()) {
                Text(a.description, fontSize = 13.sp, lineHeight = 17.sp, color = Deck.TextSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        a.percent?.let { p ->
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(if (p < 0.1f) "<0.1%" else "%.1f%%".format(p), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                if (!portrait) {
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.width(90.dp).height(4.dp).background(Deck.Panel, RoundedCornerShape(2.dp))) {
                        Box(
                            Modifier.fillMaxHeight().fillMaxWidth((p / 100f).coerceIn(0.02f, 1f))
                                .background(Deck.Accent, RoundedCornerShape(2.dp)),
                        )
                    }
                }
                Text("of players", fontSize = 11.sp, color = Deck.TextMuted)
            }
        }
    }
}

// ====================================================================== Game info

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HostGameInfoTab(game: Game, extras: GameExtras, loading: Boolean) {
    val ctx = LocalContext.current
    val info = extras.store
    val host = game.host
    fun open(url: String) = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    val portrait = LocalDeviceUi.current.portrait
    val blurb = info?.description?.ifBlank { null } ?: info?.summary?.ifBlank { null }
    val blurbText = blurb ?: when {
        loading -> "Loading store details…"
        extras.storeMissing -> "No store details were found for this game."
        else -> "No description available."
    }
    val achievementCount = extras.achievements?.size?.takeIf { it > 0 } ?: info?.achievementsTotal
    val facts: @Composable (Boolean) -> Unit = { stacked ->
        val row: @Composable (String, String?) -> Unit = { l, v -> if (stacked) StackedFact(l, v) else LabeledFact(l, v) }
        row("Developer", info?.developers?.joinToString(", ")?.ifBlank { null })
        row("Publisher", info?.publishers?.joinToString(", ")?.ifBlank { null })
        row("Release date", info?.released)
    }
    val features: @Composable () -> Unit = {
        info?.genres?.takeIf { it.isNotEmpty() }?.let { InfoFeature(Icons.Default.Category, it.joinToString(", ")) }
        info?.metacritic?.let { InfoFeature(Icons.Default.Star, "Metacritic $it") }
        achievementCount?.let { InfoFeature(Icons.Default.EmojiEvents, "$it achievements") }
        info?.features?.filter { it in HIGHLIGHTS }?.take(5)?.forEach { InfoFeature(Icons.Default.CheckCircle, it) }
    }
    if (portrait) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(110.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { CapsuleArt(game) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(info?.title?.ifBlank { null } ?: game.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                facts(true)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(blurbText, fontSize = 15.sp, lineHeight = 21.sp, color = if (blurb != null) Color.White else Deck.TextMuted, maxLines = 10, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { features() }
    } else Row(Modifier.fillMaxWidth()) {
        Box(Modifier.width(136.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { CapsuleArt(game) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(blurbText, fontSize = 15.sp, lineHeight = 21.sp, color = if (blurb != null) Color.White else Deck.TextMuted, maxLines = 9, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            facts(false)
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.width(210.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { features() }
    }

    // Where the game lives.
    // One row for each service the game streams from.
    val repo = com.godeck.launcher.ui.LocalApp.current.repo
    game.clouds.forEach { cloud ->
        val svc = repo.cloudService(cloud.service)
        val svcApp = remember(svc) { svc?.appPackage() }
        Spacer(Modifier.height(if (cloud == game.clouds.first()) 16.dp else 8.dp))
        Row(
            Modifier.fillMaxWidth().background(Deck.PanelRaised.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                .padding(horizontal = if (portrait) 14.dp else 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceLogo(cloud.service, 22.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                "STREAMS ON ${cloud.serviceName.uppercase()}" + (cloud.storeLabel?.let { " · ${it.uppercase()}" } ?: ""),
                fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (svc != null && svcApp != null) LinkButton("Open ${com.godeck.launcher.ui.appName(svc)}", small = true) { svc.openApp() }
            else if (svc != null) LinkButton(if (svc.id == com.godeck.launcher.data.XboxCloud.ID) "Open on xbox.com" else "GeForce NOW page", small = true) {
                open(svc.webLink(cloud))
            }
        }
    }
    if (host != null) {
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().background(Deck.PanelRaised.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                .padding(horizontal = if (portrait) 14.dp else 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.CheckCircle, null, tint = Deck.Accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "INSTALLED IN ${host.label.uppercase()}", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp,
                color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            LinkButton("Open ${host.label}", small = true) { Integrations.openApp(ctx, host) }
        }
    }

    Spacer(Modifier.height(18.dp))
    FlowRow(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        info?.storeUrl?.let { url -> LinkButton("${info.source} Store Page") { open(url) } }
        extras.steamAppId?.let { id -> LinkButton("Steam Community") { open(SteamCommunity.hubUrl(id)) } }
        extras.subreddit?.let { sub -> LinkButton("r/$sub") { open(com.godeck.launcher.data.community.Reddit.subredditUrl(sub)) } }
        info?.website?.let { url -> LinkButton("Website") { open(url) } }
    }
    if (info != null) {
        Text("Store details from ${info.source}.", fontSize = 11.sp, color = Deck.TextDim, modifier = Modifier.padding(top = 14.dp))
    }
}

/** Store features worth listing (Steam has dozens of categories). */
private val HIGHLIGHTS = setOf(
    "Single-player", "Online Co-op", "Shared/Split Screen", "Full controller support", "Partial Controller Support",
    "Steam Cloud", "Cloud Saves", "Controller support", "Co-op", "Multi-player", "Single-player campaign",
)

@Composable
private fun StackedFact(label: String, value: String?) {
    if (value == null) return
    Column {
        Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted)
        Text(value, fontSize = 14.sp, color = Deck.TextSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LabeledFact(label: String, value: String?) {
    if (value == null) return
    Row(Modifier.padding(vertical = 1.dp)) {
        Text("$label: ", fontSize = 14.sp, color = Deck.TextMuted)
        Text(value, fontSize = 14.sp, color = Deck.TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun InfoFeature(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Deck.TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 14.sp, color = Deck.TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
