package com.godeck.launcher.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.godeck.launcher.GoDeckApp
import com.godeck.launcher.data.Game
import com.godeck.launcher.data.PlatformCard
import com.godeck.launcher.data.ProfileException
import com.godeck.launcher.data.RecentAchievement
import com.godeck.launcher.data.SteamProfile
import com.godeck.launcher.data.XboxCloud
import com.godeck.launcher.data.XboxGamertag
import com.godeck.launcher.data.formatHours
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.TextPrompt
import com.godeck.launcher.ui.bottomBarSpace
import com.godeck.launcher.ui.components.Avatar
import com.godeck.launcher.ui.components.ButtonGlyph
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.formatLastPlayed
import com.godeck.launcher.ui.formatPlayTime
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.ui.theme.Icon
import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.skinBackdrop
import com.godeck.launcher.ui.theme.skinPanel
import com.godeck.launcher.ui.topBarSpace
import kotlinx.coroutines.launch

/** What the profile last loaded from Steam and Xbox, kept while GoDeck runs. */
private object ProfileCache {
    var steam by mutableStateOf<PlatformCard?>(null)
    var steamError by mutableStateOf<String?>(null)
    var xbox by mutableStateOf<PlatformCard?>(null)
    var xboxError by mutableStateOf<String?>(null)
    /** Your newest Xbox achievements, through the Xbox Cloud Gaming sign-in (null: not signed in). */
    var xboxAchievements by mutableStateOf<List<RecentAchievement>?>(null)
    var xboxAchievementsError by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var loadedAt = 0L
    var loadedFor = ""

    suspend fun load(app: GoDeckApp) {
        val s = app.settings.value
        val gamertag = xboxGamertag(app)
        loading = true
        try {
            if (s.steamProfile.isNotBlank()) {
                try { steam = SteamProfile.load(s.steamProfile); steamError = null }
                catch (e: ProfileException) { steamError = e.message }
                catch (e: Exception) { steamError = "Couldn't load your Steam profile. Try again later." }
            } else { steam = null; steamError = null }
            if (gamertag != null) {
                try { xbox = XboxGamertag.load(gamertag); xboxError = null }
                catch (e: ProfileException) { xboxError = e.message }
                catch (e: Exception) { xboxError = "Couldn't load your Xbox profile. Try again later." }
            } else { xbox = null; xboxError = null }
            val service = app.repo.cloud.filterIsInstance<XboxCloud>().firstOrNull()
            try { xboxAchievements = service?.recentAchievements(); xboxAchievementsError = null }
            catch (e: ProfileException) { xboxAchievementsError = e.message }
            catch (e: Exception) { xboxAchievementsError = "Couldn't load your Xbox achievements. Try again later." }
            loadedAt = System.currentTimeMillis()
            loadedFor = key(app)
        } finally {
            loading = false
        }
    }

    fun key(app: GoDeckApp): String {
        val signedIn = app.repo.cloud.filterIsInstance<XboxCloud>().firstOrNull()?.account?.value != null
        return "${app.settings.value.steamProfile}|${xboxGamertag(app)}|$signedIn"
    }

    /** The gamertag you entered, else the one Xbox Cloud Gaming signed in as. */
    fun xboxGamertag(app: GoDeckApp): String? =
        app.settings.value.xboxGamertag.ifBlank { null }
            ?: app.repo.cloud.filterIsInstance<XboxCloud>().firstOrNull()?.account?.value?.name
                ?.takeIf { it.isNotBlank() && it != "Microsoft account" }
}

/** Your gaming profile: time played, most played, recent achievements and linked accounts. */
@Composable
fun ProfileScreen() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ctx = LocalContext.current
    val ui = LocalDeviceUi.current
    val settings by app.settings.state.collectAsState()
    val apps by app.repo.apps.collectAsState()
    val xboxService = remember { app.repo.cloud.filterIsInstance<XboxCloud>().firstOrNull() }
    val xboxAccount = xboxService?.account?.collectAsState()?.value
    val scope = rememberCoroutineScope()

    fun refresh() { if (!ProfileCache.loading) scope.launch { ProfileCache.load(app) } }
    LaunchedEffect(settings.steamProfile, settings.xboxGamertag, xboxAccount?.name) {
        val stale = System.currentTimeMillis() - ProfileCache.loadedAt > 10 * 60_000
        if (stale || ProfileCache.loadedFor != ProfileCache.key(app)) refresh()
    }

    var tab by rememberSaveable { mutableStateOf(ProfileTab.Steam) }
    fun shiftTab(d: Int) { tab = ProfileTab.entries[(tab.ordinal + d).mod(ProfileTab.entries.size)] }

    ScreenHints(Hint(Glyph.Y, "Refresh"), Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
    GamepadHandler { b ->
        when (b) {
            Btn.Y -> { refresh(); true }
            Btn.L1 -> { shiftTab(-1); true }
            Btn.R1 -> { shiftTab(1); true }
            else -> false
        }
    }

    // GoDeck's own numbers, from the time it has seen you play on this device.
    val played = remember(apps) { apps.filter { it.playTimeMs > 0 } }
    val total = played.sumOf { it.playTimeMs }
    val twoWeeks = remember(apps) { apps.sumOf { it.lastTwoWeeksMs() } }
    val mostPlayed = remember(apps) { played.sortedByDescending { it.playTimeMs }.take(5) }
    val installed = apps.count { it.isGame && it.cloud == null }

    fun linkSteam() {
        state.prompt = TextPrompt(
            "Your Steam profile", initial = settings.steamProfile,
            placeholder = "Profile link, custom name or SteamID", confirm = "Link",
        ) { profile ->
            if (profile.isBlank()) return@TextPrompt
            app.settings.update { it.copy(steamProfile = profile.trim()) }
            state.toast = "Loading your Steam profile…"
        }
    }

    fun linkXbox() {
        state.prompt = TextPrompt(
            "Your Xbox gamertag", initial = ProfileCache.xboxGamertag(app).orEmpty(),
            placeholder = "Gamertag", confirm = "Link",
        ) { tag ->
            if (tag.isBlank()) return@TextPrompt
            app.settings.update { it.copy(xboxGamertag = tag.trim()) }
            state.toast = "Loading your Xbox profile…"
        }
    }

    val side = if (ui.portrait) 16.dp else 40.dp
    Column(
        Modifier
            .fillMaxSize()
            .skinBackdrop(Brush.verticalGradient(listOf(Deck.BgTop, Deck.Bg, Deck.BgLight)))
            .verticalScroll(rememberScrollState())
            .padding(start = side, end = side, top = topBarSpace() + 12.dp, bottom = bottomBarSpace() + 24.dp),
    ) {
        // ------------------------------------------------------------------ header
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(settings, app.repo.avatarFile, size = 72.dp)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(settings.profileName, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val linked = listOfNotNull(
                    ProfileCache.steam?.let { "Steam: ${it.name}" },
                    (ProfileCache.xbox?.name ?: xboxAccount?.name)?.let { "Xbox: $it" },
                )
                Text(
                    if (linked.isEmpty()) "GoDeck profile" else linked.joinToString("  ·  "),
                    fontSize = 13.sp, color = Deck.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            DeckButton("Edit profile", onClick = { state.editProfile() })
            Spacer(Modifier.width(8.dp))
            DeckButton(if (ProfileCache.loading) "Refreshing…" else "Refresh", onClick = { refresh() })
        }

        // ------------------------------------------------------------------ headline numbers
        Spacer(Modifier.height(20.dp))
        val tiles = buildList {
            add("Time played" to formatPlayTime(total).ifBlank { "0 minutes" })
            add("Last two weeks" to formatPlayTime(twoWeeks).ifBlank { "0 minutes" })
            add("Games played" to "${played.count { it.isGame || it.cloud != null }} of $installed")
            ProfileCache.steam?.stats?.firstOrNull { it.first == "Steam level" }?.let { add("Steam level" to it.second) }
            ProfileCache.xbox?.stats?.firstOrNull { it.first == "Gamerscore" }?.let { add("Gamerscore" to it.second) }
        }
        tiles.chunked(if (ui.portrait) 2 else 5).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, value) -> StatTile(label, value, Modifier.weight(1f)) }
                repeat((if (ui.portrait) 2 else 5) - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(
            "Time played counts what GoDeck has seen you play on this device.",
            fontSize = 11.sp, color = Deck.TextDim, modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
        )

        // ------------------------------------------------------------------ most played here
        Section("Most played on this device")
        if (mostPlayed.isEmpty()) Muted("Play something from GoDeck and it shows up here.")
        mostPlayed.forEach { g -> MostPlayedRow(g, total) { state.push(Screen.Detail(g.packageName)) } }

        // ------------------------------------------------------------------ platforms
        Spacer(Modifier.height(18.dp))
        PlatformTabs(tab) { tab = it }
        Spacer(Modifier.height(6.dp))
        when (tab) {
            ProfileTab.Steam -> {
                val steam = ProfileCache.steam
                when {
                    settings.steamProfile.isBlank() -> {
                        Section("Steam")
                        Muted("Link your Steam profile to see your level, recent games, hours and achievements. GoDeck reads your public Steam Community page, so set your profile and game details to public on Steam. No password or key needed.")
                        Spacer(Modifier.height(8.dp))
                        Row { DeckButton("Link Steam", accent = true, onClick = { linkSteam() }) }
                    }
                    steam != null -> {
                        PlatformBlock(steam)
                        ProfileCache.steamError?.let { Muted(it) }
                        Section("Recent achievements")
                        if (steam.achievements.isEmpty()) Muted("No recent achievements in the games you've played lately.")
                        steam.achievements.take(12).forEach { AchievementRow(it) }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DeckButton("Change", onClick = { linkSteam() })
                            DeckButton("Unlink", onClick = {
                                app.settings.update { it.copy(steamProfile = "") }
                                ProfileCache.steam = null
                            })
                        }
                    }
                    else -> {
                        Section("Steam")
                        Muted(ProfileCache.steamError ?: "Loading your Steam profile…")
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DeckButton("Change", onClick = { linkSteam() })
                            DeckButton("Unlink", onClick = { app.settings.update { it.copy(steamProfile = "") } })
                        }
                    }
                }
            }
            ProfileTab.Xbox -> {
                val xbox = ProfileCache.xbox
                val gamertag = ProfileCache.xboxGamertag(app)
                when {
                    gamertag == null -> {
                        Section("Xbox")
                        Muted("Add your gamertag to see your gamerscore and how far you are in the games you've played. GoDeck reads your public gamertag page on xboxgamertag.com.")
                    }
                    xbox != null -> {
                        PlatformBlock(xbox)
                        ProfileCache.xboxError?.let { Muted(it) }
                    }
                    else -> {
                        Section("Xbox")
                        Muted(ProfileCache.xboxError ?: "Loading your Xbox profile…")
                    }
                }
                Section("Recent achievements")
                val xa = ProfileCache.xboxAchievements
                when {
                    xboxAccount == null -> {
                        Muted("Sign in to Xbox to see the achievements you've unlocked. GoDeck uses the same sign-in as Xbox Cloud Gaming.")
                        Spacer(Modifier.height(8.dp))
                        Row { DeckButton("Sign in to Xbox", accent = true, onClick = { state.openAddService(app) }) }
                    }
                    xa != null && xa.isNotEmpty() -> xa.take(12).forEach { AchievementRow(it) }
                    xa != null -> Muted("No achievements unlocked yet.")
                    else -> Muted(ProfileCache.xboxAchievementsError ?: "Loading your achievements…")
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DeckButton(if (gamertag == null) "Add gamertag" else "Change gamertag", accent = gamertag == null, onClick = { linkXbox() })
                    if (settings.xboxGamertag.isNotBlank()) DeckButton("Remove gamertag", onClick = {
                        app.settings.update { it.copy(xboxGamertag = "") }
                        ProfileCache.xbox = null
                    })
                }
            }
            ProfileTab.PlayGames -> {
                Section("Google Play Games")
                Muted("Google doesn't let other apps read your Play Games achievements: only the game itself and Google Play can see them. Open Google Play to see yours.")
                Spacer(Modifier.height(8.dp))
                val playGames = remember { ctx.packageManager.getLaunchIntentForPackage("com.google.android.play.games") }
                val playStore = remember { ctx.packageManager.getLaunchIntentForPackage("com.android.vending") }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (playGames != null) DeckButton("Open Play Games", accent = true, onClick = {
                        runCatching { ctx.startActivity(Intent(playGames).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                    if (playStore != null) DeckButton("Open Google Play", accent = playGames == null, onClick = {
                        runCatching { ctx.startActivity(Intent(playStore).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                }
                // What GoDeck itself knows: the Android games on this device.
                val android = remember(apps) {
                    apps.filter { it.isGame && it.cloud == null && it.host == null }
                        .sortedWith(compareByDescending<Game> { it.playTimeMs }.thenByDescending { it.lastPlayed })
                }
                val androidTotal = android.sumOf { it.playTimeMs }
                Section("Android games on this device")
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Installed", "${android.size}", Modifier.weight(1f))
                    StatTile("Played", "${android.count { it.playTimeMs > 0 }}", Modifier.weight(1f))
                    StatTile("Time played", formatPlayTime(androidTotal).ifBlank { "0 minutes" }, Modifier.weight(1f))
                    StatTile("Last two weeks", formatPlayTime(android.sumOf { it.lastTwoWeeksMs() }).ifBlank { "0 minutes" }, Modifier.weight(1f))
                }
                if (android.isEmpty()) Muted("No Android games installed yet.")
                android.take(8).forEach { g -> MostPlayedRow(g, androidTotal) { state.push(Screen.Detail(g.packageName)) } }
            }
        }
    }
}

private enum class ProfileTab(val label: String, val icon: Int) {
    Steam("Steam", com.godeck.launcher.R.drawable.ic_brand_steam),
    Xbox("Xbox", com.godeck.launcher.R.drawable.ic_brand_xbox),
    PlayGames("Google Play Games", com.godeck.launcher.R.drawable.ic_brand_playgames),
}

/** The platform tabs: just each platform's logo, with L1 and R1 glyphs at the ends. */
@Composable
private fun PlatformTabs(selected: ProfileTab, onSelect: (ProfileTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ButtonGlyph(Glyph.L1)
        ProfileTab.entries.forEach { t ->
            val on = t == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(width = 72.dp, height = 52.dp)
                        .deckFocus(Skin.current.rowShape) { onSelect(t) }
                        .skinPanel(if (on) Deck.PanelRaised else Deck.Panel),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.foundation.Image(
                        painterResource(t.icon), contentDescription = t.label,
                        colorFilter = ColorFilter.tint(if (on) Deck.Text else Deck.TextMuted),
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.size(width = 40.dp, height = 3.dp).clip(CircleShape).background(if (on) Deck.Accent else Color.Transparent))
            }
        }
        ButtonGlyph(Glyph.R1)
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title.let { if (Skin.current == Skin.Blades) it.lowercase() else it },
        fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text,
        modifier = Modifier.padding(top = 24.dp, bottom = 10.dp),
    )
}

@Composable
private fun Muted(text: String) {
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = Deck.TextMuted, modifier = Modifier.widthIn(max = 720.dp))
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Column(
        modifier
            .deckFocus(Skin.current.rowShape) {}
            .skinPanel(Deck.PanelRaised)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MostPlayedRow(g: Game, total: Long, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .deckFocus(Skin.current.rowShape) { onOpen() }
            .skinPanel(Deck.PanelRaised)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 36.dp, height = 54.dp).clip(RoundedCornerShape(2.dp))) { CapsuleArt(g) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(g.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "Last played ${formatLastPlayed(g.lastPlayed)}", fontSize = 12.sp, color = Deck.TextMuted, maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            // Share of all your time on this device.
            val share = if (total > 0) (g.playTimeMs.toFloat() / total).coerceIn(0.02f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Deck.Ink.copy(alpha = 0.1f))) {
                Box(Modifier.fillMaxWidth(share).height(4.dp).clip(CircleShape).background(Deck.Accent))
            }
        }
        Spacer(Modifier.width(16.dp))
        Text(formatPlayTime(g.playTimeMs), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft)
    }
}

@Composable
private fun AchievementRow(a: RecentAchievement) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .deckFocus(Skin.current.rowShape) {}
            .skinPanel(Deck.PanelRaised)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(4.dp)).background(Deck.PanelField), contentAlignment = Alignment.Center) {
            if (a.icon != null) AsyncImage(model = a.icon, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Default.EmojiEvents, null, tint = Deck.TextMuted, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (a.description.isNotBlank()) Text(a.description, fontSize = 12.sp, color = Deck.TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(a.game, a.source, formatLastPlayed(a.unlockedAt)).filter { it.isNotBlank() }.joinToString("  ·  "),
                fontSize = 11.sp, color = Deck.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        a.points?.let {
            Spacer(Modifier.width(12.dp))
            Text("G $it", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Deck.Accent)
        }
    }
}

/** A linked account: its picture, numbers and recently played games. */
@Composable
private fun ColumnScope.PlatformBlock(p: PlatformCard) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(Deck.PanelField)) {
            if (p.avatar != null) AsyncImage(model = p.avatar, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Text(p.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
    }
    if (p.stats.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            p.stats.take(4).forEach { (l, v) -> StatTile(l, v, Modifier.weight(1f)) }
            repeat(4 - p.stats.take(4).size) { Spacer(Modifier.weight(1f)) }
        }
    }
    p.note?.let { Text(it, fontSize = 13.sp, color = Deck.TextMuted, modifier = Modifier.padding(top = 8.dp)) }
    if (p.games.isNotEmpty()) {
        Text("Recently played", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
        p.games.take(6).forEach { g ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .deckFocus(Skin.current.rowShape) {}
                    .skinPanel(Deck.PanelRaised)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(width = 92.dp, height = 43.dp).clip(RoundedCornerShape(2.dp)).background(Deck.PanelField), contentAlignment = Alignment.Center) {
                    if (g.image != null) AsyncImage(model = g.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Icon(Icons.Default.SportsEsports, null, tint = Deck.TextMuted, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val bits = listOfNotNull(
                        g.recentMinutes?.takeIf { it > 0 }?.let { "${formatHours(it)} in the last two weeks" },
                        g.totalMinutes?.takeIf { it > 0 }?.let { "${formatHours(it)} total" },
                        g.detail,
                    )
                    if (bits.isNotEmpty()) Text(bits.joinToString("  ·  "), fontSize = 12.sp, color = Deck.TextMuted, maxLines = 1)
                }
                if (g.achieved != null) {
                    Spacer(Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (g.achievementsTotal != null) "${g.achieved} / ${g.achievementsTotal}" else "${g.achieved}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextSoft)
                        Text("achievements", fontSize = 10.sp, color = Deck.TextMuted)
                    }
                }
            }
        }
    }
}
