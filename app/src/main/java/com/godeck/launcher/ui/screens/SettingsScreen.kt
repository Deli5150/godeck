package com.godeck.launcher.ui.screens

import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.LocalDeviceUi
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.data.DeviceStyle
import androidx.compose.ui.draw.alpha
import com.godeck.launcher.ui.components.ActionRow
import com.godeck.launcher.ui.components.Avatar
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.SettingRow
import com.godeck.launcher.ui.components.ToggleRow
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import com.godeck.launcher.system.Power
import androidx.compose.material.icons.filled.PhoneAndroid
import com.godeck.launcher.data.SyncState
import com.godeck.launcher.data.CloudSync
import androidx.compose.material.icons.filled.Cloud
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.godeck.launcher.data.UpdateState
import com.godeck.launcher.ui.formatSize
import androidx.compose.material.icons.filled.SystemUpdate

private enum class Section(val label: String, val icon: ImageVector) {
    General("General", Icons.Default.Tune),
    Account("Account & Sync", Icons.Default.Cloud),
    Artwork("Artwork", Icons.Default.Image),
    Library("Library", Icons.Default.GridView),
    Profile("Profile", Icons.Default.AccountCircle),
    System("System", Icons.Default.PhoneAndroid),
    Permissions("Permissions", Icons.Default.Security),
    Updates("Updates", Icons.Default.SystemUpdate),
    About("About", Icons.Default.Info),
}

@Composable
fun SettingsScreen() {
    var section by rememberSaveable { mutableStateOf(Section.General) }
    // Phone held upright: one pane at a time, the section list or the open section.
    val portrait = LocalDeviceUi.current.portrait
    var portraitOpen by rememberSaveable { mutableStateOf(false) }
    val appState = LocalAppState.current
    val memory = rememberFocusMemory("settings", "sec:General")
    LaunchedEffect(appState.settingsJump) {
        val jump = appState.settingsJump?.let { j -> Section.entries.firstOrNull { it.name == j } } ?: return@LaunchedEffect
        appState.settingsJump = null
        section = jump
        portraitOpen = true
        memory.key = "sec:${jump.name}"
        appState.focusEpoch++
    }
    // A on a section jumps into its content; B from the content returns to the section list.
    val contentRequester = remember { FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var contentFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun enterContent() {
        scope.launch {
            // The section's rows may need a frame or two to compose after switching.
            for (attempt in 0 until 10) {
                withFrameNanos { }
                // Enter in reading order so the first item is chosen (a directional entry can skip
                // rows whose only focusable part is a text field on the right).
                // Stop at the first success: asking again would step to the following item.
                if (runCatching { contentRequester.requestFocus(androidx.compose.ui.focus.FocusDirection.Next) }.getOrDefault(false)) break
            }
            // Entry can land below rows whose only focusable part is a text field on the right;
            // walk up to the topmost item (nothing above the content can take focus).
            repeat(12) {
                withFrameNanos { }
                if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)) return@launch
            }
        }
    }
    androidx.activity.compose.BackHandler(enabled = contentFocused || (portrait && portraitOpen)) {
        if (portrait) portraitOpen = false
        runCatching { memory.requester("sec:${section.name}").requestFocus() }
    }
    ScreenHints(Hint(Glyph.A, "Select"), Hint(Glyph.B, if (contentFocused) "Sections" else "Back"))

    Row(Modifier.fillMaxSize().background(Deck.Bg).padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())) {
        // ---------------------------------------------------------- section list
        if (!portrait || !portraitOpen) Column(
            // No focusRestorer here: it would override B's "return to this section" request.
            Modifier
                .then(if (portrait) Modifier.fillMaxWidth() else Modifier.width(240.dp))
                .fillMaxHeight().background(Deck.Panel).padding(top = 16.dp).focusGroup(),
        ) {
            Section.entries.forEach { s ->
                val (src, focused) = rememberFocusState()
                LaunchedEffect(focused) { if (focused) section = s }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .remembered(memory, "sec:${s.name}")
                        .background(
                            when {
                                focused -> Deck.Hover
                                s == section -> Deck.PanelRaised
                                else -> Color.Transparent
                            },
                        )
                        .clickable(src, null) {
                            section = s
                            // Touch doesn't move focus: remember this section so closing a popup
                            // restores it instead of the last focused one.
                            memory.key = "sec:${s.name}"
                            if (portrait) portraitOpen = true
                            enterContent()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(if (s == section) Deck.Accent else Color.Transparent))
                    Spacer(Modifier.width(18.dp))
                    Icon(s.icon, null, tint = if (s == section) Color.White else Deck.TextMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(s.label, fontSize = 15.sp, color = if (s == section) Color.White else Deck.TextSoft)
                }
            }
        }

        // ---------------------------------------------------------- content
        if (!portrait || portraitOpen) Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (portrait) 14.dp else 28.dp, vertical = 18.dp)
                .onFocusChanged { contentFocused = it.hasFocus }
                // Requesting focus on this group enters it at its first item.
                .focusRequester(contentRequester)
                .focusGroup(),
        ) {
            if (portrait) {
                Row(
                    Modifier
                        .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {
                            portraitOpen = false; memory.key = "sec:${section.name}"
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Sections", tint = Deck.TextSoft, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sections", fontSize = 14.sp, color = Deck.TextSoft)
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(section.label, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))
            when (section) {
                Section.General -> GeneralSection()
                Section.Account -> AccountSection()
                Section.Artwork -> ArtworkSection()
                Section.Library -> LibrarySection()
                Section.Profile -> ProfileSection()
                Section.System -> SystemSection()
                Section.Permissions -> PermissionsSection()
                Section.Updates -> UpdatesSection()
                Section.About -> AboutSection()
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun GeneralSection() {
    val app = LocalApp.current
    val s by app.settings.state.collectAsState()
    ToggleRow("24-hour clock", null, s.use24hClock) { v -> app.settings.update { it.copy(use24hClock = v) } }
    ToggleRow(
        "Back button opens quick access",
        "The device's Back button opens the quick access menu (and closes any open menu). B still goes back.",
        s.backOpensMenus,
    ) { v -> app.settings.update { it.copy(backOpensMenus = v) } }
    ToggleRow(
        "Show apps on Home", "Include apps that aren't games in Recent Games and the Home shelves.",
        s.homeShowsAllApps,
    ) { v -> app.settings.update { it.copy(homeShowsAllApps = v) } }
}

@Composable
private fun AccountSection() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = rememberCoroutineScope()
    val sync by app.sync.state.collectAsState()
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        scope.launch {
            runCatching { app.sync.completeSignIn(r.data) }
                .onFailure { state.toast = "Google sign-in didn't finish: ${CloudSync.describe(it)}" }
        }
    }
    fun signIn() {
        scope.launch {
            runCatching { app.sync.beginSignIn() }
                .onSuccess { pi -> pi?.let { consent.launch(IntentSenderRequest.Builder(it.intentSender).build()) } }
                .onFailure { state.toast = "Google sign-in failed: ${CloudSync.describe(it)}" }
        }
    }

    Text(
        "Sign in with Google to keep your settings, artwork keys, artwork choices, collections, " +
            "favourites and profile picture in your Google account. They're stored in a private GoDeck " +
            "folder in your Google Drive that only GoDeck can see, and restored when you sign in on another device.",
        fontSize = 14.sp, color = Deck.TextSoft, lineHeight = 20.sp, modifier = Modifier.padding(12.dp),
    )
    when (val st = sync) {
        SyncState.SignedOut -> ActionRow("Google account", "Not signed in.", "Sign in") { signIn() }
        is SyncState.SignedIn -> {
            ActionRow("Google account", st.email, "Sign out") {
                app.sync.signOut(); state.toast = "Signed out. Your data stays on this device."
            }
            val detail = when {
                st.busy -> "Syncing…"
                st.needsReauth -> "Google needs you to approve access again."
                st.error != null -> st.error
                st.lastSync > 0 -> "Last synced " + android.text.format.DateUtils.getRelativeTimeSpanString(
                    st.lastSync, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
                ) + "."
                else -> "Not synced yet."
            }
            if (st.needsReauth) ActionRow("Sync", detail, "Approve") { signIn() }
            else ActionRow("Sync", detail, "Sync now") { app.sync.syncNow() }
        }
    }
}

@Composable
private fun ArtworkSection() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    val status by app.repo.artStatus.collectAsState()
    var key by remember { mutableStateOf(s.sgdbApiKey) }
    var igdbId by remember { mutableStateOf(s.igdbClientId) }
    var igdbSecret by remember { mutableStateOf(s.igdbClientSecret) }
    val fieldWidth = if (LocalDeviceUi.current.portrait) 180.dp else 260.dp

    SettingRow(
        "SteamGridDB API key",
        "Free at steamgriddb.com › Preferences › API. Used to download covers, heroes and logos.",
    ) {
        DeckTextField(
            value = key,
            onValueChange = { key = it.trim() },
            placeholder = "Paste your API key",
            secret = true,
            modifier = Modifier.width(fieldWidth),
            onDone = {
                app.settings.update { it.copy(sgdbApiKey = key) }
                if (key.isNotBlank()) app.repo.startAutoArt()
            },
        )
    }
    ActionRow("Get an API key", "Opens steamgriddb.com in your browser.", "Open") {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.steamgriddb.com/profile/preferences/api"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    SettingRow(
        "IGDB Client ID",
        "A second artwork source: covers, key art, screenshots and logos from IGDB. Uses a free Twitch developer app.",
    ) {
        DeckTextField(
            value = igdbId,
            onValueChange = { igdbId = it.trim() },
            placeholder = "Paste your Client ID",
            modifier = Modifier.width(fieldWidth),
            onDone = {
                app.settings.update { it.copy(igdbClientId = igdbId) }
                if (igdbId.isNotBlank() && igdbSecret.isNotBlank()) app.repo.startAutoArt()
            },
        )
    }
    SettingRow("IGDB Client Secret", "From the same Twitch app (Manage › New Secret).") {
        DeckTextField(
            value = igdbSecret,
            onValueChange = { igdbSecret = it.trim() },
            placeholder = "Paste your Client Secret",
            secret = true,
            modifier = Modifier.width(fieldWidth),
            onDone = {
                app.settings.update { it.copy(igdbClientId = igdbId, igdbClientSecret = igdbSecret) }
                if (igdbId.isNotBlank() && igdbSecret.isNotBlank()) app.repo.startAutoArt()
            },
        )
    }
    ActionRow(
        "Get IGDB keys",
        "Opens the Twitch developer console. Register an app (any name, redirect URL http://localhost, category Application Integration).",
        "Open",
    ) {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://dev.twitch.tv/console/apps/create"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    ToggleRow(
        "Download artwork automatically",
        "When a new game is installed, match it on SteamGridDB and use the top-rated artwork. IGDB fills in anything SteamGridDB doesn't have.",
        s.autoFetchArt,
    ) { v -> app.settings.update { it.copy(autoFetchArt = v) }; if (v) app.repo.startAutoArt() }
    ActionRow(
        "Fetch missing artwork now",
        status ?: "Retry every game that still uses a generated cover.",
        "Fetch",
    ) {
        if (s.sgdbApiKey.isBlank() && (s.igdbClientId.isBlank() || s.igdbClientSecret.isBlank())) state.toast = "Add a SteamGridDB key or IGDB keys first"
        else app.repo.startAutoArt(force = true)
    }
    ActionRow("Clear image cache", "Re-download artwork the next time it's shown.", "Clear") {
        coil3.SingletonImageLoader.get(ctx).let { loader ->
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        }
        state.toast = "Image cache cleared"
    }
}

@Composable
private fun LibrarySection() {
    val app = LocalApp.current
    val all by app.repo.apps.collectAsState()
    val hidden = all.filter { it.meta.hidden }
    Text(
        "Hidden apps", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted,
        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp),
    )
    if (hidden.isEmpty()) {
        Text("Nothing hidden. Hide apps from Start › Manage › Hide from library.", fontSize = 14.sp, color = Deck.TextSoft, modifier = Modifier.padding(12.dp))
    }
    hidden.forEach { g ->
        SettingRow(g.name, g.packageName, onClick = { app.repo.setHidden(g.packageName, false) }) { f ->
            DeckButton("Unhide", focusedOverride = f)
        }
    }
    Spacer(Modifier.height(12.dp))
    ActionRow("Rescan installed apps", "Pick up anything installed while GoDeck wasn't watching.", "Rescan") {
        app.repo.refresh()
    }

    // ---------------------------------------------------------- integrated apps
    Spacer(Modifier.height(16.dp))
    Text(
        "Integrated apps", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted,
        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp),
    )
    Text(
        "Add the games you've installed in GameNative or DroidDeck to your library. They get artwork like any other " +
            "game, and Play starts them straight in that app.",
        fontSize = 13.sp, color = Deck.TextSoft, lineHeight = 18.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
    )
    com.godeck.launcher.data.Integration.entries.forEach { IntegrationRow(it, all) }
}

/**
 * One integrated app. Import is one click: GoDeck finds the app's game list on the device by
 * itself (asking once for file access), adds the games and keeps them up to date.
 */
@Composable
private fun IntegrationRow(i: com.godeck.launcher.data.Integration, all: List<com.godeck.launcher.data.Game>) {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val integ = com.godeck.launcher.data.Integrations
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    // Set while the user is granting file access, so the import carries on when they come back.
    var pending by rememberSaveable { mutableStateOf(false) }
    val installed = remember(tick) { integ.installedPackage(ctx, i) != null }
    val setUp = remember(tick) { integ.isSetUp(ctx, i) }
    val count = all.count { it.host == i }

    fun done(games: Int) {
        tick++; app.repo.refresh()
        state.toast = if (games == 0) "No ${i.label} games found yet" else "Imported $games game${if (games == 1) "" else "s"} from ${i.label}"
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { integ.setFolder(ctx, i, uri) }
                .onSuccess { done(integ.scan(ctx, i).size) }
                .onFailure { state.toast = "Couldn't use that folder" }
        }
    }
    val readPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { pending = it }

    fun runImport() {
        if (busy) return
        busy = true
        scope.launch {
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { integ.autoImport(ctx, i) }
            busy = false
            when (result) {
                com.godeck.launcher.data.ImportResult.NeedsAccess -> {
                    pending = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        state.toast = "Allow GoDeck to access files, then come back"
                        runCatching { ctx.startActivity(integ.fileAccessIntent(ctx)) }
                            .onFailure { pending = false; picker.launch(null) }
                    } else readPermission.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                }
                is com.godeck.launcher.data.ImportResult.Imported -> done(result.games)
                is com.godeck.launcher.data.ImportResult.Choose -> state.options = com.godeck.launcher.ui.OptionsMenu(
                    "Which folder has your ${i.label} games?",
                    result.folders.map { f ->
                        val shown = f.path.removePrefix(android.os.Environment.getExternalStorageDirectory().absolutePath).ifEmpty { "/" }
                        com.godeck.launcher.ui.OptionItem("$shown  ·  ${f.games} game${if (f.games == 1) "" else "s"}") {
                            state.options = null
                            done(integ.use(ctx, i, listOf(f)))
                        }
                    } + com.godeck.launcher.ui.OptionItem("All of them", groupStart = true) {
                        state.options = null
                        done(integ.use(ctx, i, result.folders))
                    },
                )
                com.godeck.launcher.data.ImportResult.NotFound -> state.options = com.godeck.launcher.ui.OptionsMenu(
                    "No ${i.label} games found. ${i.howTo}",
                    listOf(
                        com.godeck.launcher.ui.OptionItem("Open ${i.label}", primary = true) {
                            state.options = null; integ.openApp(ctx, i)
                        },
                        com.godeck.launcher.ui.OptionItem("Choose the folder myself") {
                            state.options = null; picker.launch(null)
                        },
                    ),
                )
            }
        }
    }

    LifecycleResumeEffect(Unit) {
        tick++
        if (pending && integ.hasFileAccess(ctx)) { pending = false; runImport() }
        onPauseOrDispose { }
    }

    val detail = when {
        !installed -> "${i.label} isn't installed on this device."
        busy -> "Looking for your ${i.label} games…"
        !setUp -> "Finds the games you've installed in ${i.label} and adds them to your library."
        count == 0 -> "No games found yet. ${i.howTo}"
        else -> "$count game${if (count == 1) "" else "s"} imported. New games appear automatically."
    }
    SettingRow("Import games from ${i.label}", detail, onClick = if (installed) ({ runImport() }) else null) { f ->
        if (installed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (setUp) {
                    DeckButton("Remove", onClick = {
                        integ.clear(ctx, i)
                        tick++; app.repo.refresh()
                        state.toast = "${i.label} games removed from the library"
                    })
                    Spacer(Modifier.width(8.dp))
                }
                DeckButton(if (setUp) "Refresh" else "Import", accent = !setUp, focusedOverride = f, onClick = { runImport() })
            }
        }
    }
}

@Composable
private fun ProfileSection() {
    val app = LocalApp.current
    val s by app.settings.state.collectAsState()
    var name by remember { mutableStateOf(s.profileName) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) app.repo.saveAvatar(uri)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
        Avatar(s, app.repo.avatarFile, size = 64.dp)
        Spacer(Modifier.width(16.dp))
        Text(s.profileName, fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
    SettingRow("Display name") {
        DeckTextField(
            value = name, onValueChange = { name = it }, placeholder = "Player",
            modifier = Modifier.width(if (LocalDeviceUi.current.portrait) 180.dp else 260.dp),
            onDone = { app.settings.update { it.copy(profileName = name.ifBlank { "Player" }) } },
        )
    }
    ActionRow("Avatar", "Pick any image from your device.", "Choose…") {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}

@Composable
private fun SystemSection() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val isHome = remember(tick) { Power.isDefaultHome(ctx) }
    val powerOn = remember(tick) { Power.serviceEnabled(ctx) }
    val app = LocalApp.current
    val state = LocalAppState.current
    val s by app.settings.state.collectAsState()
    val phone = s.deviceStyle == DeviceStyle.Phone

    SettingRow(
        "Device style",
        "Handheld keeps GoDeck in landscape with controller hints. Phone keeps clear of the camera cut-out " +
            "and rounded corners, rotates with your device, and adds a Menu / Home / Quick Access dock.",
        onClick = {
            state.options = OptionsMenu(
                "Device style",
                DeviceStyle.entries.map { d ->
                    OptionItem(if (d == s.deviceStyle) "${d.label}  ✓" else d.label) {
                        state.closeOverlays()
                        app.settings.update { it.copy(deviceStyle = d) }
                    }
                } + OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
            )
        },
    ) { f -> DeckButton("${s.deviceStyle.label}  ▾", focusedOverride = f) }
    // Only meaningful for the phone style; greyed out otherwise.
    Box(Modifier.alpha(if (phone) 1f else 0.38f)) {
        ToggleRow(
            "Controller-friendly UI",
            "When a controller is being used, switch to button hints and controller navigation. Touch the screen to bring the dock back." +
                if (phone) "" else " Available with the Phone device style.",
            checked = s.controllerUi,
        ) { on ->
            if (phone) app.settings.update { it.copy(controllerUi = on) }
            else state.toast = "Set Device style to Phone to change this"
        }
    }
    ActionRow(
        "Default home app",
        if (isHome) "GoDeck is your home screen. The Home button opens the GoDeck menu."
        else "Make GoDeck your home screen so the Home button brings you back here.",
        if (isHome) "Change" else "Set",
    ) {
        ctx.startActivity(Intent(AndroidSettings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    ActionRow(
        "Power controls",
        if (powerOn) "On. Sleep, Restart and Shut down in the Power menu use Android's power menu."
        else "Off. Turn on \"GoDeck power controls\" in Accessibility so the Power menu can sleep, restart and shut down. " +
            "If Android says it's a restricted setting, open App info › ⋮ › Allow restricted settings first.",
        if (powerOn) "Manage" else "Set up",
    ) { Power.openServiceSettings(ctx) }
    ActionRow("Android settings", "Open the device's Settings app.", "Open") {
        ctx.startActivity(Intent(AndroidSettings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    ActionRow("Restart GoDeck", "Close and reopen GoDeck.", "Restart") { Power.restartGoDeck(ctx) }
}

@Composable
private fun PermissionsSection() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val usage = remember(tick) { app.repo.hasUsageAccess() }
    val isHome = remember(tick) {
        if (Build.VERSION.SDK_INT >= 29) {
            ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
        } else false
    }
    ActionRow(
        "Usage access",
        if (usage) "Granted — play time, last played and size on disk come from Android's records."
        else "Optional. Lets GoDeck show accurate play time and size on disk, including games launched elsewhere.",
        if (usage) "Manage" else "Allow",
    ) {
        ctx.startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        app.repo.refresh()
    }
}

@Composable
private fun UpdatesSection() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    val up by app.updater.state.collectAsState()
    val current = app.updater.currentVersion

    val (title, detail) = when (val u = up) {
        UpdateState.Idle -> "GoDeck $current" to "Check GitHub for a newer version."
        UpdateState.Checking -> "Checking for updates…" to "Contacting GitHub."
        is UpdateState.UpToDate -> "You're up to date" to "GoDeck $current is the latest version."
        is UpdateState.Available -> "GoDeck ${u.release.version} is available" to "You have $current."
        is UpdateState.Downloading -> "Downloading ${u.release.version}… ${(u.progress * 100).toInt()}%" to "Keep GoDeck open."
        is UpdateState.NeedsPermission -> "Allow GoDeck to install updates" to
            "Turn on \"Allow from this source\" for GoDeck, then come back. The update continues automatically."
        is UpdateState.Installing -> "Installing ${u.release.version}…" to "Confirm the install when Android asks. GoDeck restarts afterwards."
        is UpdateState.Failed -> "Update problem" to u.message
    }
    Column(Modifier.padding(12.dp)) {
        Text(title, fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(detail, fontSize = 14.sp, color = Deck.TextSoft, lineHeight = 20.sp)
        (up as? UpdateState.Downloading)?.let { d ->
            Spacer(Modifier.height(10.dp))
            Box(Modifier.widthIn(max = 360.dp).fillMaxWidth().height(4.dp).background(Deck.PanelRaised)) {
                Box(Modifier.fillMaxWidth(d.progress).fillMaxHeight().background(Deck.Accent))
            }
        }
    }

    val release = when (val u = up) {
        is UpdateState.Available -> u.release
        is UpdateState.NeedsPermission -> u.release
        is UpdateState.Failed -> u.release
        else -> null
    }
    when {
        up is UpdateState.NeedsPermission -> ActionRow("Install permission", "Opens Android's \"Install unknown apps\" page for GoDeck.", "Open") {
            app.updater.openInstallPermission()
        }
        release != null -> ActionRow(
            "Download and install",
            "${release.title}${if (release.prerelease) " (beta)" else ""} · ${formatSize(release.apkSize)}",
            "Install",
        ) { app.updater.install(release) }
        up !is UpdateState.Downloading && up !is UpdateState.Installing && up !is UpdateState.Checking ->
            ActionRow("Check for updates", "Looks for new releases on GitHub.", "Check") { app.updater.check() }
    }
    if (release != null && release.notes.isNotBlank()) {
        Text(
            "What's new", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted,
            modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 4.dp),
        )
        Text(
            release.notes.replace(Regex("[#*`]"), "").trim(),
            fontSize = 13.sp, color = Deck.TextSoft, lineHeight = 19.sp, maxLines = 24,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        ActionRow("Release page", "Open the full notes on GitHub.", "Open") {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
    ToggleRow(
        "Check automatically",
        "Check for new versions in the background and notify you when one is out.",
        s.autoCheckUpdates,
    ) { v -> app.settings.update { it.copy(autoCheckUpdates = v) } }
    ToggleRow(
        "Include beta versions",
        "Get test builds before they're marked stable.",
        s.betaUpdates,
    ) { v -> app.settings.update { it.copy(betaUpdates = v) }; app.updater.check() }
}

@Composable
private fun AboutSection() {
    val ctx = LocalContext.current
    val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
    val icon = remember { com.godeck.launcher.data.IconArt.from(ctx.applicationInfo.loadIcon(ctx.packageManager)).icon }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
        Image(icon, null, Modifier.size(56.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text("GoDeck", fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.Bold)
            Text("Version $version", fontSize = 13.sp, color = Deck.TextMuted)
        }
    }
    Text(
        "A controller-first home screen for Android handhelds. Artwork is provided by the SteamGridDB community and IGDB; " +
            "GoDeck isn't affiliated with Valve, SteamGridDB, IGDB or Twitch.",
        fontSize = 14.sp, color = Deck.TextSoft, lineHeight = 20.sp, modifier = Modifier.padding(12.dp),
    )
}
