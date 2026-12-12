package com.godeck.launcher.ui.screens

import androidx.activity.result.contract.ActivityResultContracts

import androidx.activity.result.PickVisualMediaRequest

import androidx.activity.compose.rememberLauncherForActivityResult

import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.godeck.launcher.data.ArtType
import com.godeck.launcher.data.GameRepository
import com.godeck.launcher.data.SgdbAsset
import com.godeck.launcher.data.SgdbGame
import com.godeck.launcher.data.IgdbGame
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.ButtonGlyph
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.launch

/**
 * "Change Artwork…": pick a SteamGridDB or IGDB game match, then browse and apply capsules,
 * wide capsules, heroes and logos. L1/R1 switch the art type.
 */
@Composable
fun ArtworkScreen(pkg: String, initialType: ArtType) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = rememberCoroutineScope()
    val all by app.repo.apps.collectAsState()
    val settings by app.settings.state.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg } ?: return

    var type by rememberSaveable { mutableStateOf(initialType) }
    var term by rememberSaveable { mutableStateOf(GameRepository.cleanName(game.name)) }
    // Where artwork comes from: SteamGridDB unless only IGDB is set up.
    var source by rememberSaveable {
        mutableStateOf(if (settings.sgdbApiKey.isBlank() && app.repo.igdb.hasKey) ArtSource.Igdb else ArtSource.SteamGridDb)
    }
    val hasKey = when (source) {
        ArtSource.SteamGridDb -> settings.sgdbApiKey.isNotBlank()
        ArtSource.Igdb -> settings.igdbClientId.isNotBlank() && settings.igdbClientSecret.isNotBlank()
    }
    var matches by remember(source) { mutableStateOf<List<ArtMatch>>(emptyList()) }
    var selectedGameId by rememberSaveable(source) {
        mutableStateOf(if (source == ArtSource.SteamGridDb) game.meta.sgdbGameId?.toString() else null)
    }
    var assets by remember(source) { mutableStateOf<List<ArtPick>>(emptyList()) }
    var page by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searchNonce by remember { mutableIntStateOf(0) }

    val memory = rememberFocusMemory("art:$pkg:${type.name}", "search")

    // Search for game matches.
    LaunchedEffect(searchNonce, source, hasKey, settings.sgdbApiKey, settings.igdbClientId, settings.igdbClientSecret) {
        if (!hasKey) { loading = false; return@LaunchedEffect }
        loading = true; error = null
        runCatching {
            // Steam games from GameNative / DroidDeck: their exact entry comes first.
            val steamId = app.repo.steamAppIdOf(pkg)
            val (exact, found) = when (source) {
                ArtSource.SteamGridDb ->
                    steamId?.let { id -> runCatching { app.repo.sgdb.gameForSteamApp(id) }.getOrNull() }?.toMatch() to
                        app.repo.sgdb.search(term).map { it.toMatch() }
                ArtSource.Igdb ->
                    steamId?.let { id -> runCatching { app.repo.igdb.gameForSteamApp(id) }.getOrNull() }?.toMatch() to
                        app.repo.igdb.search(term).map { it.toMatch() }
            }
            if (exact != null && searchNonce == 0) listOf(exact) + found.filter { it.id != exact.id } else found
        }
            .onSuccess {
                matches = it
                if (selectedGameId == null || (searchNonce > 0 && it.none { m -> m.id == selectedGameId })) {
                    selectedGameId = it.firstOrNull()?.id
                }
                if (it.isEmpty()) error = "No ${source.label} games match \"$term\". Try another search."
            }
            .onFailure { error = it.message }
        loading = false
    }

    // Load assets for the selected game + type.
    var exhausted by remember { mutableStateOf(false) }
    LaunchedEffect(selectedGameId, type, source) {
        val id = selectedGameId ?: return@LaunchedEffect
        loading = true; error = null; page = 0; exhausted = false
        runCatching {
            when (source) {
                ArtSource.SteamGridDb -> app.repo.sgdb.assets(id.toInt(), type, 0).map { it.toPick() }
                    .also { exhausted = it.size < com.godeck.launcher.data.SteamGridDb.PAGE_SIZE }
                // IGDB sends everything at once.
                ArtSource.Igdb -> app.repo.igdb.art(id.toLong(), type).map { ArtPick(it.id, it.url, it.thumb, null) }
                    .also { exhausted = true }
            }
        }
            .onSuccess { assets = it; if (it.isEmpty()) error = "No ${type.label.lowercase()} artwork for this game on ${source.label} yet." }
            .onFailure { error = it.message; assets = emptyList() }
        loading = false
    }

    fun loadMore() {
        val id = selectedGameId?.toIntOrNull() ?: return
        if (source != ArtSource.SteamGridDb) return
        scope.launch {
            loading = true
            runCatching { app.repo.sgdb.assets(id, type, page + 1).map { it.toPick() } }.onSuccess {
                if (it.isNotEmpty()) { page += 1; assets = assets + it.filter { a -> assets.none { b -> b.key == a.key } } }
                if (it.size < com.godeck.launcher.data.SteamGridDb.PAGE_SIZE) exhausted = true
            }
            loading = false
        }
    }

    fun shift(d: Int) {
        val n = ArtType.entries.size
        type = ArtType.entries[(type.ordinal + d + n) % n]
    }

    ScreenHints(
        Hint(Glyph.X, "Reset"), Hint(Glyph.Y, "Apply match to all"), Hint(Glyph.A, "Apply"), Hint(Glyph.B, "Back"),
    )
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1, Btn.L2 -> { shift(-1); true }
            Btn.R1, Btn.R2 -> { shift(1); true }
            Btn.X -> { app.repo.setArt(pkg, type, null); state.toast = "${type.label} reset to default"; true }
            Btn.Y -> {
                val id = selectedGameId
                if (id != null) scope.launch {
                    state.toast = "Applying ${source.label} artwork…"
                    when (source) {
                        ArtSource.SteamGridDb -> app.repo.applySgdbGame(pkg, id.toInt())
                        ArtSource.Igdb -> app.repo.applyIgdbGame(pkg, id.toLong())
                    }
                    state.toast = "Artwork updated"
                }
                true
            }
            else -> false
        }
    }

    // Picking a picture opens the crop editor, which fits it to the chosen category's shape.
    var cropping by remember { mutableStateOf<android.net.Uri?>(null) }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cropping = uri
    }
    cropping?.let { uri ->
        // After saving, show the category that was just set.
        ArtCropEditor(pkg, uri, type) { saved -> cropping = null; if (saved != null) type = saved }
        return
    }
    val portrait = com.godeck.launcher.ui.LocalDeviceUi.current.portrait
    val phone = com.godeck.launcher.ui.LocalDeviceUi.current.phone
    val side = if (portrait) 16.dp else 27.dp
    Column(Modifier.fillMaxSize().background(Deck.Bg).padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())) {
        // ---------------------------------------------------------- header
        Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Change Artwork", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(game.name, fontSize = 13.sp, color = Deck.TextMuted)
            }
            if (!portrait) {
                SourceTabs(source) { source = it }
                Spacer(Modifier.width(12.dp))
            }
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Deck.Accent, strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            // Phone style: go back to the default for this type (also clears an imported picture).
            if (phone && game.meta.art(type) != null) {
                DeckButton("Default", onClick = {
                    app.repo.setArt(pkg, type, null)
                    state.toast = "${type.label} back to default"
                })
                Spacer(Modifier.width(8.dp))
            }
            // Use your own picture for the selected artwork type.
            DeckButton("Import", modifier = Modifier.remembered(memory, "import"), onClick = {
                importPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
        }

        if (portrait) {
            Row(Modifier.fillMaxWidth().padding(start = side, end = side, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Source", fontSize = 13.sp, color = Deck.TextMuted)
                Spacer(Modifier.width(10.dp))
                SourceTabs(source) { source = it }
            }
        }
        if (!hasKey) {
            NoKey(source) { state.navigateRoot(Screen.Settings) }
            return@Column
        }

        // ---------------------------------------------------------- search + matches
        val searchField: @Composable (Modifier) -> Unit = { mod ->
            DeckTextField(
                value = term,
                onValueChange = { term = it },
                placeholder = "Search ${source.label}…",
                modifier = mod.remembered(memory, "search"),
                height = if (portrait) 42.dp else 37.dp,
                leading = { Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                onDone = { searchNonce++ },
            )
        }
        val matchRow: @Composable (Modifier) -> Unit = { mod ->
            LazyRow(
                mod.focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = if (portrait) side else 0.dp),
            ) {
                items(matches, key = { it.id }) { m ->
                    MatchChip(m, selected = m.id == selectedGameId) { selectedGameId = m.id }
                }
            }
        }
        if (portrait) Column(Modifier.fillMaxWidth().focusGroup()) {
            // Phone held upright: a full-width search box with the matches sliding underneath.
            searchField(Modifier.padding(horizontal = side).fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            matchRow(Modifier.fillMaxWidth())
        } else Row(
            Modifier.fillMaxWidth().padding(horizontal = side).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            searchField(Modifier.width(260.dp))
            Spacer(Modifier.width(12.dp))
            matchRow(Modifier.weight(1f))
        }

        // ---------------------------------------------------------- type tabs
        Row(
            Modifier.fillMaxWidth().padding(horizontal = side, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ButtonGlyph(Glyph.L1)
            // Slides sideways when the tabs don't all fit on screen.
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                ArtType.entries.forEach { t ->
                    CapsTab(t.label, selected = t == type, solidSelected = true, onClick = { type = t })
                }
            }
            ButtonGlyph(Glyph.R1)
        }
        if (type == ArtType.Logo) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.Center) {
                DeckButton("Adjust logo position", onClick = { state.push(Screen.LogoPosition(pkg)) })
            }
        }

        // ---------------------------------------------------------- results
        val current = game.meta.art(type)
        val (cols, ratio) = when (type) {
            ArtType.Capsule -> (if (portrait) 2 else 6) to 2f / 3f
            ArtType.Wide -> (if (portrait) 1 else 3) to 920f / 430f
            ArtType.Hero -> (if (portrait) 1 else 2) to 1920f / 620f
            ArtType.Logo -> (if (portrait) 2 else 4) to 16f / 9f
        }
        // Your own imported picture for this category, shown first so it can be deselected.
        val custom = current?.takeIf { it.startsWith("file:") }
        if (error != null && assets.isEmpty() && custom == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(error!!, color = Deck.TextMuted, fontSize = 15.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                modifier = Modifier.fillMaxWidth().weight(1f).focusRestorer().focusGroup(),
                contentPadding = PaddingValues(horizontal = side, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (custom != null) item(key = "custom:$custom") {
                    Box(
                        Modifier
                            .aspectRatio(ratio)
                            .remembered(memory, "asset:custom")
                            .deckFocus(RoundedCornerShape(2.dp), scaleOnFocus = 1.04f) {
                                // Selected: tapping it deselects it (back to the default).
                                app.repo.setArt(pkg, type, null)
                                state.toast = "${type.label} back to default"
                            }
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (type == ArtType.Logo) Color(0xFF2A3038) else Deck.PanelRaised),
                    ) {
                        AsyncImage(
                            model = custom, contentDescription = "Your picture",
                            contentScale = if (type == ArtType.Logo) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().then(if (type == ArtType.Logo) Modifier.padding(10.dp) else Modifier),
                        )
                        Icon(
                            Icons.Default.CheckCircle, "Current", tint = Deck.Accent,
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                                .background(Color.White, RoundedCornerShape(10.dp)),
                        )
                        Text(
                            "Your picture · tap to remove", fontSize = if (portrait) 11.sp else 9.sp, color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart)
                                .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                if (error != null && assets.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(error!!, color = Deck.TextMuted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 24.dp))
                }
                items(assets, key = { it.key }) { a ->
                    Box(
                        Modifier
                            .aspectRatio(ratio)
                            .remembered(memory, "asset:${a.key}")
                            .deckFocus(RoundedCornerShape(2.dp), scaleOnFocus = 1.04f) {
                                if (phone && a.url == current) {
                                    // Phone style: tapping the selected artwork again deselects it.
                                    app.repo.setArt(pkg, type, null)
                                    state.toast = "${type.label} back to default"
                                } else {
                                    app.repo.setArt(pkg, type, a.url)
                                    state.toast = "${type.label} updated"
                                }
                            }
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (type == ArtType.Logo) Color(0xFF2A3038) else Deck.PanelRaised),
                    ) {
                        AsyncImage(
                            model = a.thumb, contentDescription = null,
                            contentScale = if (type == ArtType.Logo) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().then(if (type == ArtType.Logo) Modifier.padding(10.dp) else Modifier),
                        )
                        if (a.url == current) {
                            Icon(
                                Icons.Default.CheckCircle, "Current", tint = Deck.Accent,
                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                                    .background(Color.White, RoundedCornerShape(10.dp)),
                            )
                        }
                        if (a.author != null) {
                            Text(
                                a.author, fontSize = if (portrait) 11.sp else 9.sp, color = Color.White.copy(alpha = 0.8f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.BottomStart)
                                    .background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                if (source == ArtSource.SteamGridDb && !exhausted && assets.size >= com.godeck.launcher.data.SteamGridDb.PAGE_SIZE * (page + 1)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            DeckButton("Load more", onClick = { loadMore() })
                        }
                    }
                }
            }
        }
    }
}

/** The artwork sites GoDeck can search. */
private enum class ArtSource(val label: String) { SteamGridDb("SteamGridDB"), Igdb("IGDB") }

/** A game found on either site; [id] is that site's game id. */
private data class ArtMatch(val id: String, val name: String, val releaseDate: Long?)

/** One picture to choose from. */
private data class ArtPick(val key: String, val url: String, val thumb: String, val author: String?)

private fun SgdbGame.toMatch() = ArtMatch(id.toString(), name, release_date)
private fun IgdbGame.toMatch() = ArtMatch(id.toString(), name, first_release_date)
private fun SgdbAsset.toPick() = ArtPick(id.toString(), url, thumb, author?.name)

@Composable
private fun SourceTabs(source: ArtSource, onPick: (ArtSource) -> Unit) {
    Row(Modifier.focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ArtSource.entries.forEach { s ->
            CapsTab(s.label, selected = s == source, solidSelected = true, onClick = { onPick(s) })
        }
    }
}

@Composable
private fun MatchChip(m: ArtMatch, selected: Boolean, onClick: () -> Unit) {
    val year = m.releaseDate?.let {
        java.util.Calendar.getInstance().apply { timeInMillis = it * 1000 }.get(java.util.Calendar.YEAR).toString()
    }
    CapsTab(
        label = m.name + (year?.let { " ($it)" } ?: ""),
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun NoKey(source: ArtSource, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            if (source == ArtSource.Igdb) "IGDB Client ID and Secret needed" else "SteamGridDB API key needed",
            fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (source == ArtSource.Igdb)
                "Register a free app at dev.twitch.tv › Console › Applications, then paste its Client ID and Secret in Settings › Artwork."
            else "Get a free key at steamgriddb.com › Preferences › API, then paste it in Settings › Artwork.",
            fontSize = 14.sp, color = Deck.TextMuted,
        )
        Spacer(Modifier.height(16.dp))
        DeckButton("Open Settings", accent = true, onClick = onSettings)
    }
}
