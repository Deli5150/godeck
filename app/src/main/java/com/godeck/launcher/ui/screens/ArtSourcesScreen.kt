package com.godeck.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.community.ArtSource
import com.godeck.launcher.data.community.SourceType
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.TextPrompt
import com.godeck.launcher.ui.components.ActionRow
import com.godeck.launcher.ui.components.DeckSwitch
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.SettingRow
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import androidx.compose.foundation.layout.Box
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.launch

/** Per-game list of community artwork sources (gear button on the Artwork tab). */
@Composable
fun ArtSourcesScreen(pkg: String) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = rememberCoroutineScope()
    val all by app.repo.apps.collectAsState()
    val settings by app.settings.state.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg } ?: return
    val extras by app.extras.flow(pkg).collectAsState()
    val sources = extras.sources.orEmpty()
    val memory = rememberFocusMemory("sources:$pkg", "add")

    ScreenHints(Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))

    fun save(list: List<ArtSource>) = app.extras.setSources(pkg, list)
    fun replace(old: ArtSource, new: ArtSource) = save(sources.map { if (it == old) new else it })

    fun promptValue(type: SourceType, initial: String = "", onDone: (String) -> Unit) {
        state.prompt = TextPrompt(title = type.label, initial = initial, placeholder = type.hint, confirm = "Save") { v ->
            onDone(v.trim().removePrefix("r/").removePrefix("/r/").trim('/'))
        }
    }

    fun openSource(s: ArtSource) {
        state.options = OptionsMenu(
            s.label,
            buildList {
                add(OptionItem(if (s.enabled) "Turn off" else "Turn on") { state.closeOverlays(); replace(s, s.copy(enabled = !s.enabled)) })
                add(OptionItem("Edit…") { promptValue(s.type, s.value) { v -> replace(s, s.copy(value = v)) } })
                if (s.type == SourceType.Subreddit) add(OptionItem("Flair filter…") {
                    state.prompt = TextPrompt(
                        title = "Only posts with flair containing", initial = s.flair, placeholder = "e.g. art (blank = all image posts)", confirm = "Save",
                    ) { v -> replace(s, s.copy(flair = v.trim())) }
                })
                add(OptionItem("Remove") { state.closeOverlays(); save(sources - s) })
                add(OptionItem("Cancel", groupStart = true) { state.closeOverlays() })
            },
        )
    }

    fun addSource() {
        state.options = OptionsMenu(
            "Add a source",
            SourceType.entries.map { t ->
                OptionItem(t.label) { promptValue(t) { v -> save(sources + ArtSource(t, v)) } }
            } + OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Deck.Bg)
            .verticalScroll(rememberScrollState())
            .padding(start = 27.dp, end = 27.dp, top = 52.dp, bottom = 60.dp)
            .focusGroup(),
    ) {
        Text("Artwork sources", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(game.name, fontSize = 13.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(6.dp))
        Text(
            "Community artwork on the game page comes from these places. Subreddits show image, GIF and video posts " +
                "whose flair matches the filter (\"art\" by default); Steam shows the community's top-rated artwork; " +
                "a web page or RSS feed shows the images it links to.",
            fontSize = 14.sp, color = Deck.TextSoft, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(10.dp))

        if (sources.isEmpty()) {
            Text(
                if (extras.sources == null) "Still detecting sources…" else "No sources yet.",
                fontSize = 14.sp, color = Deck.TextMuted, modifier = Modifier.padding(12.dp),
            )
        }
        sources.forEach { s ->
            val detail = buildString {
                append(s.type.label)
                if (s.type == SourceType.Subreddit) append(if (s.flair.isBlank()) " · all image posts" else " · flair \"${s.flair}\"")
            }
            SettingRow(s.label, detail, onClick = { openSource(s) }) { f -> DeckSwitch(s.enabled, f) }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.remembered(memory, "add")) {
            ActionRow("Add source", "A subreddit, a Steam app, or any web page or RSS feed with images.", "Add") { addSource() }
        }
        ActionRow("Detect again", "Look up this game's subreddit and Steam community automatically.", "Detect") {
            scope.launch { app.extras.redetect(pkg, game.name); state.toast = "Sources updated" }
        }
        if (settings.redditClientId.isBlank() && sources.any { it.type == SourceType.Subreddit }) {
            ActionRow(
                "Reddit not loading?",
                "Reddit sometimes blocks anonymous requests. Adding a free Reddit app ID in Settings › Artwork fixes that.",
                "Settings",
            ) {
                state.settingsJump = "Artwork"
                state.navigateRoot(Screen.Settings)
            }
        }
    }
}
