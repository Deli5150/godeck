package com.godeck.launcher.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.People
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.godeck.launcher.data.community.PlayerStats
import com.godeck.launcher.data.community.SteamDb
import com.godeck.launcher.data.community.SteamHit
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.components.ButtonGlyph
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.DeckSwitch
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.launch
import java.text.NumberFormat

private val Online = Color(0xFF59BF40)
private fun fmt(n: Int?) = n?.let { NumberFormat.getIntegerInstance().format(it) } ?: "—"

/** The Steam game the SteamDB plugin uses for [pkg]: the one picked by hand, else the detected one. */
@Composable
fun steamDbAppId(pkg: String): String? {
    val extras by LocalApp.current.extras.flow(pkg).collectAsState()
    return extras.steamDbAppId ?: extras.steamAppId
}

// ------------------------------------------------------------------ quick access › Plugins

@Composable
fun QamPlugins() {
    val app = LocalApp.current
    val settings by app.settings.state.collectAsState()
    Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PluginCard(
            name = "SteamDB",
            description = "Shows how many people are playing each game on Steam right now, on its game page. " +
                "Select the count for player peaks and history.",
            enabled = settings.steamDbPlugin,
        ) { on -> app.settings.update { it.copy(steamDbPlugin = on) } }
        Text(
            "More plugins are on the way.",
            fontSize = 12.sp, color = Deck.TextMuted, modifier = Modifier.padding(start = 6.dp, top = 6.dp),
        )
    }
}

@Composable
private fun PluginCard(name: String, description: String, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val (src, focused) = rememberFocusState()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(if (focused) Deck.Hover else Deck.Panel)
            .clickable(src, null) { onToggle(!enabled) }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).background(Color(0xFF1B2838), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Extension, null, tint = Color(0xFF66C0F4), modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
            DeckSwitch(enabled, focused)
        }
        Spacer(Modifier.height(8.dp))
        Text(description, fontSize = 12.sp, lineHeight = 16.sp, color = Deck.TextMuted)
    }
}

// ------------------------------------------------------------------ game page badge

/** Bottom-right of a game page's hero: players on Steam now. Selecting it opens the SteamDB pane. */
@Composable
fun PlayerCountBadge(pkg: String, name: String, modifier: Modifier = Modifier) {
    val state = LocalAppState.current
    val appId = steamDbAppId(pkg)
    var count by remember(appId) { mutableStateOf(appId?.let { SteamDb.cachedPlayers(it) }) }
    var loading by remember(appId) { mutableStateOf(appId != null && count == null) }
    LaunchedEffect(appId) {
        if (appId == null) return@LaunchedEffect
        count = SteamDb.currentPlayers(appId)
        loading = false
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .clip(shape)
            .background(Color(0xCC0E1116))
            .deckFocus(shape) { state.steamDb = SteamDbRequest(pkg, name) }
            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(if (count != null) Online else Deck.TextMuted, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                appId == null -> "Find on Steam"
                loading -> "Players…"
                count == null -> "Player count unavailable"
                else -> "${fmt(count)} playing"
            },
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
        )
        Spacer(Modifier.width(6.dp))
        Text("SteamDB", fontSize = 11.sp, color = Deck.TextMuted)
    }
}

// ------------------------------------------------------------------ the pane

private enum class PaneMode { Stats, Search, Web }

@Composable
fun SteamDbPane(req: SteamDbRequest) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val appId = steamDbAppId(req.pkg)
    var mode by remember(req) { mutableStateOf(if (appId == null) PaneMode.Search else PaneMode.Stats) }
    // B steps back inside the pane before closing it.
    DisposableEffect(req) {
        state.steamDbBack = {
            if (mode != PaneMode.Stats && steamDbAppIdNow(app, req.pkg) != null) { mode = PaneMode.Stats; true } else false
        }
        onDispose { state.steamDbBack = null }
    }
    // The game page underneath mustn't react to buttons while the pane is up.
    GamepadHandler { btn -> btn != Btn.Mode && btn != Btn.Select }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(top = topBarSpace() + 10.dp, bottom = bottomBarSpace() + 10.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .background(Deck.PanelRaised, RoundedCornerShape(6.dp))
                .trapFocus(),
        ) {
            when (mode) {
                PaneMode.Stats -> appId?.let { StatsView(it, req, onSearch = { mode = PaneMode.Search }, onWeb = { mode = PaneMode.Web }) }
                PaneMode.Search -> SearchView(req) { hit ->
                    app.extras.setSteamDbApp(req.pkg, hit.id)
                    mode = PaneMode.Stats
                }
                PaneMode.Web -> appId?.let { WebPane(SteamDb.steamDbUrl(it)) { mode = PaneMode.Stats } }
            }
        }
    }
}

private fun steamDbAppIdNow(app: com.godeck.launcher.GoDeckApp, pkg: String): String? =
    app.extras.flow(pkg).value.let { it.steamDbAppId ?: it.steamAppId }

@Composable
private fun StatsView(appId: String, req: SteamDbRequest, onSearch: () -> Unit, onWeb: () -> Unit) {
    var stats by remember(appId) { mutableStateOf<PlayerStats?>(null) }
    var failed by remember(appId) { mutableStateOf(false) }
    var fromSteamDb by remember(appId) { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(appId) {
        val quick = runCatching { SteamDb.stats(appId) }.getOrNull()
        stats = quick
        // The public history doesn't cover every game (and can be unreachable): read the peaks
        // and monthly numbers from SteamDB's own page instead.
        if (quick == null || quick.peak24h == null || quick.allTimePeak == null || quick.months.isEmpty()) {
            fromSteamDb = true
            val db = com.godeck.launcher.data.community.SteamDbPage.fetch(ctx, appId)
            fromSteamDb = false
            if (db != null) {
                stats = PlayerStats(
                    appId = appId,
                    name = quick?.name ?: db.name,
                    header = quick?.header ?: SteamDb.headerImage(appId),
                    now = quick?.now ?: db.now,
                    peak24h = quick?.peak24h ?: db.peak24h,
                    allTimePeak = quick?.allTimePeak ?: db.allTimePeak,
                    months = quick?.months?.takeIf { it.isNotEmpty() } ?: db.months,
                )
            }
        }
        if (stats == null) failed = true
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestSoon() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 160.dp.toPx() }
    // Focus stays on the buttons: Up and Down scroll the numbers and history above them.
    Column(
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            val dir = when (e.key) { Key.DirectionDown -> 1; Key.DirectionUp -> -1; else -> 0 }
            if (dir == 0) return@onPreviewKeyEvent false
            if (e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(dir * step) }
            true
        },
    ) {
        // Header: the game, and the actions.
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1B2838), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                stats?.header, null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(128.dp).aspectRatio(460f / 215f).clip(RoundedCornerShape(3.dp)).background(Deck.Panel),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("STEAMDB", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp, color = Color(0xFF66C0F4))
                Text(
                    stats?.name ?: req.name, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text("Steam app $appId", fontSize = 12.sp, color = Deck.TextMuted)
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            val s = stats
            when {
                s == null && !failed -> Text("Loading player numbers…", fontSize = 14.sp, color = Deck.TextSoft)
                s == null -> Text("Couldn't load player numbers. Check your connection.", fontSize = 14.sp, color = Deck.TextSoft)
                else -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigStat("Playing now", fmt(s.now), live = s.now != null, modifier = Modifier.weight(1f))
                        BigStat("24-hour peak", if (s.peak24h == null && fromSteamDb) "…" else fmt(s.peak24h), modifier = Modifier.weight(1f))
                        BigStat("All-time peak", if (s.allTimePeak == null && fromSteamDb) "…" else fmt(s.allTimePeak), modifier = Modifier.weight(1f))
                    }
                    val last30 = s.months.firstOrNull()?.takeIf { it.month.startsWith("Last") }
                    if (last30 != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BigStat("30-day average", if (last30.avg > 0f) fmt(last30.avg.toInt()) else "—", small = true, modifier = Modifier.weight(1f))
                            BigStat("30-day peak", fmt(last30.peak), small = true, modifier = Modifier.weight(1f))
                            BigStat("Change", last30.gain ?: "—", small = true, modifier = Modifier.weight(1f))
                        }
                    }
                    val history = s.months.filterNot { it.month.startsWith("Last") }.take(12).reversed()
                    // SteamDB only shows monthly peaks to signed-out visitors: chart those when there are no averages.
                    val peaksOnly = history.all { it.avg <= 0f }
                    if (history.size >= 2) {
                        Spacer(Modifier.height(18.dp))
                        Text(
                            if (peaksOnly) "PEAK PLAYERS BY MONTH" else "AVERAGE PLAYERS BY MONTH",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted,
                        )
                        Spacer(Modifier.height(8.dp))
                        MonthBars(history.map { if (peaksOnly) it.peak.toFloat() else it.avg })
                        Row(Modifier.fillMaxWidth()) {
                            Text(history.first().month, fontSize = 11.sp, color = Deck.TextMuted, modifier = Modifier.weight(1f))
                            Text(history.last().month, fontSize = 11.sp, color = Deck.TextMuted)
                        }
                        Spacer(Modifier.height(14.dp))
                        history.reversed().take(6).forEach { m ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(m.month, fontSize = 13.sp, color = Deck.TextSoft, modifier = Modifier.weight(1f))
                                if (!peaksOnly) Text("avg ${fmt(m.avg.toInt())}", fontSize = 13.sp, color = Color.White, modifier = Modifier.width(110.dp))
                                else Text(m.gain.orEmpty(), fontSize = 13.sp, color = Color.White, modifier = Modifier.width(110.dp))
                                Text("peak ${fmt(m.peak)}", fontSize = 13.sp, color = Deck.TextMuted, modifier = Modifier.width(110.dp))
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))
                        }
                    } else if (fromSteamDb) {
                        Spacer(Modifier.height(16.dp))
                        Text("Getting peaks and history from SteamDB…", fontSize = 13.sp, color = Deck.TextMuted)
                    } else {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            if (s.now == null) "No player numbers for this Steam game. If it's the wrong game, change it below."
                            else "No player history for this game yet: peaks and monthly charts appear once it has been tracked for a while. " +
                                "Open SteamDB for its full page, or change the game below if it's the wrong one.",
                            fontSize = 13.sp, lineHeight = 18.sp, color = Deck.TextMuted,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        ) {
            DeckButton("Wrong game? Change", onClick = onSearch)
            DeckButton("Open SteamDB", accent = true, modifier = Modifier.focusRequester(first), onClick = onWeb)
        }
    }
}

@Composable
private fun BigStat(label: String, value: String, modifier: Modifier = Modifier, live: Boolean = false, small: Boolean = false) {
    Column(modifier.background(Deck.Panel, RoundedCornerShape(4.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (live) { Box(Modifier.size(7.dp).background(Online, CircleShape)); Spacer(Modifier.width(6.dp)) }
            Text(label.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, color = Deck.TextMuted, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Text(value, fontSize = if (small) 17.sp else 22.sp, fontWeight = FontWeight.Bold, color = if (live) Online else Color.White, maxLines = 1)
    }
}

@Composable
private fun MonthBars(values: List<Float>) {
    val max = values.maxOrNull()?.takeIf { it > 0f } ?: 1f
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val gap = 6.dp.toPx()
        val w = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = (v / max * size.height).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                color = if (i == values.lastIndex) Color(0xFF66C0F4) else Color(0xFF3D6C8C),
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

@Composable
private fun SearchView(req: SteamDbRequest, onPick: (SteamHit) -> Unit) {
    val scope = rememberCoroutineScope()
    var term by remember(req) { mutableStateOf(req.name) }
    var hits by remember { mutableStateOf<List<SteamHit>?>(null) }
    var error by remember { mutableStateOf(false) }
    fun run() {
        error = false
        scope.launch { runCatching { SteamDb.search(term.trim()) }.onSuccess { hits = it }.onFailure { error = true; hits = emptyList() } }
    }
    LaunchedEffect(req) { run() }
    val firstHit = remember { FocusRequester() }
    var focusedHits by remember { mutableStateOf(false) }
    LaunchedEffect(hits) { if (hits?.isNotEmpty() == true && !focusedHits) { focusedHits = true; firstHit.requestSoon() } }
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("Which game is this on Steam?", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Pick the right one for the player count.", fontSize = 13.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(12.dp))
        DeckTextField(term, { term = it }, placeholder = "Search Steam", modifier = Modifier.fillMaxWidth(), onDone = { run() })
        Spacer(Modifier.height(10.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            when {
                hits == null -> Text("Searching…", fontSize = 14.sp, color = Deck.TextSoft)
                error -> Text("Couldn't search Steam. Check your connection.", fontSize = 14.sp, color = Deck.TextSoft)
                hits!!.isEmpty() -> Text("No Steam games found. Try another name.", fontSize = 14.sp, color = Deck.TextSoft)
                else -> hits!!.forEachIndexed { i, h ->
                    val (src, focused) = rememberFocusState()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (i == 0) Modifier.focusRequester(firstHit) else Modifier)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (focused) Deck.Hover else Color.Transparent)
                            .clickable(src, null) { onPick(h) }
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            h.image, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.width(92.dp).aspectRatio(231f / 87f).clip(RoundedCornerShape(2.dp)).background(Deck.Panel),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(h.name, fontSize = 14.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("App ${h.id}", fontSize = 11.sp, color = Deck.TextMuted)
                        }
                    }
                }
            }
        }
    }
}

/** SteamDB's own page for the game, inside the pane. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebPane(url: String, onClose: () -> Unit) {
    var loading by remember(url) { mutableStateOf(true) }
    val close = remember { FocusRequester() }
    var web by remember { mutableStateOf<WebView?>(null) }
    // L1 / R1 page up and down through SteamDB with a controller.
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1 -> { web?.pageUp(false); true }
            Btn.R1 -> { web?.pageDown(false); true }
            else -> false
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1B2838), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.People, null, tint = Color(0xFF66C0F4), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (loading) "Loading SteamDB…" else "steamdb.info", fontSize = 13.sp, color = Deck.TextSoft,
                modifier = Modifier.weight(1f),
            )
            ButtonGlyph(Glyph.L1)
            Spacer(Modifier.width(4.dp))
            ButtonGlyph(Glyph.R1)
            Spacer(Modifier.width(8.dp))
            Text("Scroll", fontSize = 13.sp, color = Deck.TextMuted)
            Spacer(Modifier.width(16.dp))
            DeckButton("Back to stats", modifier = Modifier.focusRequester(close), onClick = onClose)
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    // A plain mobile Chrome agent: SteamDB's bot check is stricter with "wv".
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    setBackgroundColor(0xFF16191E.toInt())
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, u: String?) { loading = false }
                        // Stay on the web: SteamDB's "Launch" and similar steam:// links go nowhere here.
                        override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean =
                            request?.url?.scheme?.startsWith("http") != true
                    }
                    web = this
                    loadUrl(url)
                }
            },
            onRelease = { it.destroy() },
            modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp)),
        )
    }
    LaunchedEffect(Unit) { close.requestSoon() }
}
