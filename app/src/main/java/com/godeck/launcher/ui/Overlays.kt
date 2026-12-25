package com.godeck.launcher.ui

import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.skinPanel
import com.godeck.launcher.ui.theme.skinRing
import com.godeck.launcher.ui.theme.skinRow
import com.godeck.launcher.ui.theme.skinRowText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn

import android.app.ActivityManager
import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.SystemUpdate
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.DeckTextField
import androidx.compose.runtime.mutableStateOf
import com.godeck.launcher.ui.components.ButtonGlyph
import com.godeck.launcher.ui.components.rememberBattery
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck

/** Keeps D-pad focus inside an overlay until it closes. */
fun Modifier.trapFocus(): Modifier = this
    .focusProperties { onExit = { cancelFocusChange() } }
    .focusGroup()

/** Requests focus, retrying for a few frames (e.g. while a closing panel still holds focus). */
suspend fun FocusRequester.requestSoon() {
    repeat(40) {
        withFrameNanos { }
        if (runCatching { requestFocus() }.getOrDefault(false)) return
    }
}

// ------------------------------------------------------------------ main menu (left)

private data class MenuEntry(val label: String, val icon: ImageVector, val action: () -> Unit, val active: Boolean)

@Composable
fun MainMenuPanel(modifier: Modifier = Modifier) {
    val state = LocalAppState.current
    val ctx = LocalContext.current
    val current = state.stack.getOrNull(1) ?: Screen.Home
    val entries = listOf(
        MenuEntry("Home", Icons.Default.Home, { state.goHomeFromMenu() }, current == Screen.Home),
        MenuEntry("Library", Icons.Default.GridView, { state.navigateRoot(Screen.Library()) }, current is Screen.Library),
        MenuEntry("Store", Icons.Default.LocalOffer, { state.closeOverlays(); openPlayStore(ctx) }, false),
        MenuEntry("Media", Icons.Default.Image, { state.navigateRoot(Screen.Media) }, current == Screen.Media),
        MenuEntry("Downloads", Icons.Default.Download, {
            state.closeOverlays()
            runCatching {
                ctx.startActivity(Intent("android.intent.action.VIEW_DOWNLOADS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { state.toast = "No downloads app found" }
        }, false),
        MenuEntry("Settings", Icons.Default.Settings, { state.navigateRoot(Screen.Settings) }, current == Screen.Settings),
        MenuEntry("Power", Icons.Default.PowerSettingsNew, { state.openPowerMenu(ctx) }, false),
    )
    val first = remember { FocusRequester() }
    val activeIndex = entries.indexOfFirst { it.active }.coerceAtLeast(0)
    LaunchedEffect(Unit) { first.requestSoon() }
    // Phone held upright: a wider panel sliding over from the left (as wide as Quick Access on the
    // right), with bigger entries.
    val upright = LocalDeviceUi.current.let { it.phone && it.portrait }
    if (Skin.current != Skin.SteamDeck) {
        // Drawn after the chosen system's own look.
        Column(
            modifier
                .width(if (upright) 346.dp else 239.dp)
                .fillMaxHeight()
                .sideMenuPanel()
                .trapFocus(),
            verticalArrangement = if (upright) Arrangement.spacedBy(6.dp, Alignment.CenterVertically) else Arrangement.Top,
        ) {
            SideMenuHeader(upright)
            entries.forEachIndexed { i, e ->
                val (src, focused) = rememberFocusState()
                SideMenuRow(
                    e.icon, e.label, e.active, focused, upright,
                    Modifier
                        .then(if (i == activeIndex) Modifier.focusRequester(first) else Modifier)
                        .clickable(src, null) { e.action() },
                )
            }
        }
        return
    }
    Column(
        modifier
            .width(if (upright) 346.dp else 239.dp)
            .fillMaxHeight()
            .skinPanel(shape = RoundedCornerShape(topEnd = Skin.current.panelCorner, bottomEnd = Skin.current.panelCorner))
            .padding(top = if (upright) 0.dp else 40.dp)
            .trapFocus(),
        verticalArrangement = if (upright) Arrangement.spacedBy(6.dp, Alignment.CenterVertically) else Arrangement.Top,
    ) {
        entries.forEachIndexed { i, e ->
            val (src, focused) = rememberFocusState()
            if (upright) Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(60.dp)
                    .then(if (i == activeIndex) Modifier.focusRequester(first) else Modifier)
                    .skinRow(focused, steamShape = RoundedCornerShape(30.dp))
                    .clickable(src, null) { e.action() }
                    .padding(start = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(e.icon, null, tint = skinRowText(focused, if (e.active) Color.White else Deck.TextSoft), modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(16.dp))
                Text(
                    e.label, fontSize = 22.sp, color = skinRowText(focused, if (e.active) Color.White else Deck.TextSoft),
                    fontWeight = if (e.active) FontWeight.SemiBold else FontWeight.Normal,
                )
            } else Row(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .then(if (i == activeIndex) Modifier.focusRequester(first) else Modifier)
                    .then(if (Skin.current == Skin.SteamDeck) Modifier else Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    .skinRow(focused)
                    .clickable(src, null) { e.action() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // GoDeck's own look marks the focused entry with an accent bar.
                Box(Modifier.width(4.dp).fillMaxHeight().background(if (focused && Skin.current == Skin.SteamDeck) Deck.Accent else Color.Transparent))
                Spacer(Modifier.width(if (Skin.current == Skin.SteamDeck) 20.dp else 12.dp))
                Icon(e.icon, null, tint = skinRowText(focused, Deck.TextSoft), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(16.dp))
                Text(e.label, fontSize = 17.sp, color = skinRowText(focused, Deck.TextSoft))
            }
        }
    }
}

// ------------------------------------------------------------------ options popup (center)

@Composable
fun OptionsPopup(menu: OptionsMenu) {
    val first = remember(menu) { FocusRequester() }
    LaunchedEffect(menu) { first.requestSoon() }
    // Phone held upright: wider, with bigger rows and text that are easy to tap.
    val upright = LocalDeviceUi.current.let { it.phone && it.portrait }
    // Centred on screen, between the top and bottom bars; a long menu scrolls.
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = topBarSpace() + 12.dp, bottom = bottomBarSpace() + 12.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            menu.title, fontSize = if (upright) 20.sp else 17.sp, color = Deck.TextSoft, textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 16.dp, start = 24.dp, end = 24.dp),
        )
        Column(
            (if (upright) Modifier.padding(horizontal = 24.dp).widthIn(max = 440.dp).fillMaxWidth()
                .clip(RoundedCornerShape(8.dp)) else Modifier.width(280.dp))
                .then(if (Skin.current == Skin.SteamDeck) Modifier.background(Deck.Divider) else Modifier.skinPanel(Deck.PanelRaised).padding(6.dp))
                .trapFocus(),
        ) {
            menu.items.forEachIndexed { i, item ->
                if (item.groupStart && i > 0) Spacer(Modifier.height(2.dp))
                val (src, focused) = rememberFocusState()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(if (upright) 58.dp else 48.dp)
                        .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                        .skinRow(focused, steam = Deck.AccentButton, idle = if (Skin.current == Skin.SteamDeck) Deck.PanelRaised else Color.Transparent)
                        .clickable(src, null) { item.action() }
                        .padding(horizontal = if (upright) 20.dp else 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.primary) {
                        Icon(Icons.Default.PlayArrow, null, tint = skinRowText(focused, Color.White), modifier = Modifier.size(if (upright) 22.dp else 18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(item.label, fontSize = if (upright) 19.sp else 16.sp, color = skinRowText(focused, Deck.TextSoft), modifier = Modifier.weight(1f))
                    if (item.submenu) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = skinRowText(focused, Deck.TextSoft))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ text prompt (center)

@Composable
fun PromptDialog(p: TextPrompt) {
    val state = LocalAppState.current
    var text by remember(p) { mutableStateOf(p.initial) }
    val fieldBox = remember(p) { FocusRequester() }
    val confirmButton = remember(p) { FocusRequester() }
    fun submit() {
        val v = text.trim()
        if (v.isEmpty()) { state.toast = "Enter a name first"; return }
        state.prompt = null
        state.focusEpoch++
        p.onDone(v)
    }
    Box(Modifier.fillMaxSize().padding(top = 70.dp + LocalTopInset.current), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                // Fits narrow (upright phone) screens too.
                .padding(horizontal = 12.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .then(if (Skin.current == Skin.SteamDeck) Modifier.background(Deck.PanelRaised, RoundedCornerShape(4.dp)) else Modifier.skinPanel(Deck.PanelRaised))
                .padding(20.dp)
                .trapFocus(),
        ) {
            Text(p.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(14.dp))
            DeckTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = p.placeholder,
                // After typing, Down goes straight to the confirm button.
                modifier = Modifier.fillMaxWidth().focusProperties { down = confirmButton },
                startEditing = true,
                boxRequester = fieldBox,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DeckButton("Cancel", onClick = { state.back() })
                DeckButton(p.confirm, accent = true, modifier = Modifier.focusRequester(confirmButton), onClick = { submit() })
            }
        }
    }
}

// ------------------------------------------------------------------ quick access (right)

private enum class QamTab(val icon: ImageVector, val title: String) {
    Notifications(Icons.Default.Notifications, "Notifications"),
    Quick(Icons.Default.Settings, "Quick Settings"),
    Performance(Icons.Default.Bolt, "Performance"),
    Customisation(Icons.Default.Palette, "Customisation"),
    Plugins(Icons.Default.Extension, "Plugins"),
    Help(Icons.AutoMirrored.Filled.HelpOutline, "Controls"),
    ;

    companion object {
        /** Tab order in the panel. Controls always comes last, whatever tabs are added later. */
        val ordered: List<QamTab> = entries.sortedBy { it == Help }
    }
}

@Composable
fun QuickAccessPanel(modifier: Modifier = Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestSoon() }
    val content: @Composable (Modifier) -> Unit = { m ->
        Column(
            m
                .fillMaxHeight()
                .qamContent()
                .padding(horizontal = 10.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                QamTab.ordered[tab].title.let { if (Skin.current == Skin.Blades) it.lowercase() else it },
                fontSize = 22.sp,
                fontWeight = if (Skin.current == Skin.Blades || Skin.current == Skin.Psp) FontWeight.Light else FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.padding(start = 6.dp, top = 22.dp, bottom = 16.dp),
            )
            when (QamTab.ordered[tab]) {
                QamTab.Notifications -> QamNotifications()
                QamTab.Quick -> QamQuickSettings()
                QamTab.Performance -> QamPerformance()
                QamTab.Customisation -> QamCustomisation()
                QamTab.Plugins -> QamPlugins()
                QamTab.Help -> QamHelp()
            }
        }
    }
    val skin = Skin.current
    if (skin != Skin.SteamDeck) {
        val shape = RoundedCornerShape(topStart = skin.panelCorner, bottomStart = skin.panelCorner)
        val panel = modifier.width(346.dp).fillMaxHeight().clip(shape)
            .then(if (skin == Skin.Psp || skin == Skin.Blades) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.07f), shape))
            .trapFocus()
        val icons = QamTab.ordered.map { it.icon }
        if (qamTabsOnTop) {
            Column(panel) {
                QamRail(icons, tab, { tab = it }, first)
                content(Modifier.fillMaxWidth().weight(1f))
            }
        } else {
            Row(panel) {
                QamRail(icons, tab, { tab = it }, first)
                content(Modifier.weight(1f))
            }
        }
        return
    }
    Row(
        modifier.width(346.dp).fillMaxHeight().trapFocus(),
    ) {
        Column(Modifier.width(48.dp).fillMaxHeight().background(Deck.Panel).padding(top = 8.dp)) {
            QamTab.ordered.forEachIndexed { i, t ->
                val (src, focused) = rememberFocusState()
                LaunchedEffect(focused) { if (focused) tab = i }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                        .skinRow(focused, idle = if (tab == i) Deck.PanelRaised else Color.Transparent)
                        .clickable(src, null) { tab = i },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(t.icon, null, tint = skinRowText(focused, if (tab == i) Color.White else Deck.TextMuted), modifier = Modifier.size(22.dp))
                }
            }
        }
        content(Modifier.weight(1f))
    }
}

@Composable
private fun QamRow(icon: ImageVector?, title: String, subtitle: String? = null, onClick: (() -> Unit)? = null) {
    val (src, focused) = rememberFocusState()
    Row(
        Modifier
            .fillMaxWidth()
            .skinRow(focused, steamShape = RoundedCornerShape(3.dp))
            .then(if (onClick != null) Modifier.clickable(src, null, onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(34.dp).background(Deck.PanelRaised, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Deck.TextSoft, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = skinRowText(focused, Color.White))
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = skinRowText(focused, Deck.TextMuted).let { if (focused && it != Color.White) it.copy(alpha = 0.7f) else it })
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
}

@Composable
private fun QamNotifications() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val status by app.repo.artStatus.collectAsState()
    val settings by app.settings.state.collectAsState()
    val update by app.updater.state.collectAsState()
    var any = false
    (update as? com.godeck.launcher.data.UpdateState.Available)?.let { u ->
        any = true
        QamRow(Icons.Default.SystemUpdate, "Update available", "GoDeck ${u.release.version} is ready to install.") {
            state.settingsJump = "Updates"
            state.navigateRoot(Screen.Settings)
        }
    }
    if (status != null) {
        any = true
        QamRow(Icons.Default.Image, "SteamGridDB", status)
    }
    if (settings.sgdbApiKey.isBlank()) {
        any = true
        QamRow(Icons.Default.Info, "Artwork", "Add a SteamGridDB API key to download covers.") {
            state.navigateRoot(Screen.Settings)
        }
    }
    if (!app.repo.hasUsageAccess()) {
        any = true
        QamRow(Icons.Default.Info, "Play time", "Allow usage access for accurate play time and sizes.") {
            state.closeOverlays()
            app.startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    if (!any) {
        Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
            Text("No new notifications", fontSize = 16.sp, color = Deck.TextSoft)
        }
    }
}

@Composable
private fun QamQuickSettings() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val settings by app.settings.state.collectAsState()
    fun open(action: String) {
        state.closeOverlays()
        runCatching { app.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    QamRow(Icons.Default.Wifi, "Wi‑Fi", "Open the Wi‑Fi panel") { open(AndroidSettings.Panel.ACTION_WIFI) }
    QamRow(Icons.Default.Bluetooth, "Bluetooth", "Pair controllers and headphones") { open(AndroidSettings.ACTION_BLUETOOTH_SETTINGS) }
    QamRow(Icons.AutoMirrored.Filled.VolumeUp, "Volume", "Media and system volume") { open(AndroidSettings.Panel.ACTION_VOLUME) }
    QamRow(Icons.Default.BrightnessMedium, "Display", "Brightness and screen") { open(AndroidSettings.ACTION_DISPLAY_SETTINGS) }
    QamRow(null, "24-hour clock", if (settings.use24hClock) "On" else "Off") {
        app.settings.update { it.copy(use24hClock = !it.use24hClock) }
    }
}

@Composable
private fun QamPerformance() {
    val ctx = LocalContext.current
    val (level, charging) = rememberBattery()
    val mem = remember {
        val am = ctx.getSystemService(ActivityManager::class.java)
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }
    val stat = remember { StatFs(Environment.getDataDirectory().path) }
    QamRow(null, "Battery", "$level%${if (charging) " · charging" else ""}")
    QamRow(null, "Memory", "${formatSize(mem.totalMem - mem.availMem)} used of ${formatSize(mem.totalMem)}")
    QamRow(null, "Storage", "${formatSize(stat.availableBytes)} free of ${formatSize(stat.totalBytes)}")
}

@Composable
private fun QamCustomisation() {
    val app = LocalApp.current
    val settings by app.settings.state.collectAsState()
    Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "CONTROLLER GLYPHS", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            color = Deck.TextMuted, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        )
        com.godeck.launcher.data.GlyphStyle.entries.forEach { st ->
            GlyphStyleCard(st, selected = settings.glyphStyle == st) {
                app.settings.update { it.copy(glyphStyle = st) }
            }
        }
        Text(
            "SYSTEM UI", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            color = Deck.TextMuted, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp),
        )
        com.godeck.launcher.data.HomeStyle.entries.forEach { st ->
            HomeStyleCard(st, selected = settings.homeStyle == st) {
                app.settings.update { it.copy(homeStyle = st) }
            }
        }
    }
}

/** One Home layout, with a small drawing of it. */
@Composable
private fun HomeStyleCard(style: com.godeck.launcher.data.HomeStyle, selected: Boolean, onPick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Column(
        Modifier
            .fillMaxWidth()
            .skinRing(focused && Skin.current != Skin.SteamDeck, RoundedCornerShape(maxOf(Skin.current.rowCorner, 4.dp)))
            .clip(RoundedCornerShape(maxOf(Skin.current.rowCorner, 4.dp)))
            .background(if (focused && Skin.current == Skin.SteamDeck) Deck.Hover else Deck.Panel)
            .then(if (selected) Modifier.border(1.5.dp, Deck.Accent, RoundedCornerShape(maxOf(Skin.current.rowCorner, 4.dp))) else Modifier)
            .clickable(src, null, onClick = onPick)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(style.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            if (style == com.godeck.launcher.data.HomeStyle.Classic) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "DEFAULT", fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Color.White,
                    modifier = Modifier.background(Deck.AccentButton, RoundedCornerShape(3.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (selected) Icon(Icons.Default.CheckCircle, "Selected", tint = Deck.Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        com.godeck.launcher.ui.screens.HomeStylePreview(style, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Spacer(Modifier.height(8.dp))
        Text(style.description, fontSize = 12.sp, lineHeight = 16.sp, color = Deck.TextMuted)
    }
}

/** One controller glyph style, with a preview of its buttons. */
@Composable
private fun GlyphStyleCard(style: com.godeck.launcher.data.GlyphStyle, selected: Boolean, onPick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Column(
        Modifier
            .fillMaxWidth()
            .skinRing(focused && Skin.current != Skin.SteamDeck, RoundedCornerShape(maxOf(Skin.current.rowCorner, 4.dp)))
            .clip(RoundedCornerShape(maxOf(Skin.current.rowCorner, 4.dp)))
            .background(if (focused && Skin.current == Skin.SteamDeck) Deck.Hover else Deck.Panel)
            .then(if (selected) Modifier.border(1.5.dp, Deck.Accent, RoundedCornerShape(maxOf(Skin.current.rowCorner, 4.dp))) else Modifier)
            .clickable(src, null, onClick = onPick)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(style.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Default.CheckCircle, "Selected", tint = Deck.Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Glyph.A, Glyph.B, Glyph.X, Glyph.Y, Glyph.L1, Glyph.R1).forEach { ButtonGlyph(it, style = style) }
        }
        Spacer(Modifier.height(8.dp))
        Text(style.description, fontSize = 12.sp, lineHeight = 16.sp, color = Deck.TextMuted)
    }
}

@Composable
private fun QamHelp() {
    val rows = listOf(
        Glyph.A to "Select / launch",
        Glyph.B to "Back",
        Glyph.X to "Context action (search, filter)",
        Glyph.Y to "Sort / secondary action",
        Glyph.Options to "Start: options for the focused game",
        Glyph.View to "Select: this quick access menu",
        Glyph.L1 to "Previous tab",
        Glyph.R1 to "Next tab",
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(start = 6.dp)) {
        rows.forEach { (g, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp)) { ButtonGlyph(g) }
                Text(label, fontSize = 13.sp, color = Deck.TextSoft)
            }
        }
        Text(
            "Back button: this menu. Home or Guide: main menu.",
            fontSize = 12.sp, color = Deck.TextMuted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

// ------------------------------------------------------------------ update available (center)

/** Offered on Home when a new GoDeck version is out (once per launch): install it now, or later. */
@Composable
fun UpdatePopup(release: com.godeck.launcher.data.ReleaseInfo) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val first = remember(release) { FocusRequester() }
    LaunchedEffect(release) { first.requestSoon() }
    fun close() {
        state.updatePopup = null
        state.focusEpoch++
    }
    // GitHub release notes are Markdown: show them as plain text with bullets.
    val notes = remember(release) {
        release.notes.lines()
            .map { it.trim().replace("**", "").replace(Regex("^[-*] "), "•  ") }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }
    Box(
        Modifier.fillMaxSize().padding(top = topBarSpace() + 12.dp, bottom = bottomBarSpace() + 12.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .background(Deck.PanelRaised, RoundedCornerShape(4.dp))
                .trapFocus()
                .padding(22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).background(Deck.Accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.SystemUpdate, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Update available", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(
                        "GoDeck ${release.version}  ·  you have ${app.updater.currentVersion}",
                        fontSize = 13.sp, color = Deck.TextMuted,
                    )
                }
            }
            if (notes.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text("WHAT'S NEW", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().heightIn(max = 160.dp)) {
                    Text(
                        notes, fontSize = 14.sp, lineHeight = 20.sp, color = Deck.TextSoft,
                        modifier = Modifier.verticalScroll(rememberScrollState()).focusProperties { canFocus = false },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DeckButton("Later", onClick = { close() })
                DeckButton("Update now", accent = true, modifier = Modifier.focusRequester(first), onClick = {
                    close()
                    app.updater.install(release)
                    // Settings › Updates shows the download and install progress.
                    state.settingsJump = "Updates"
                    state.navigateRoot(Screen.Settings)
                })
            }
        }
    }
}
