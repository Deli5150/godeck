package com.godeck.launcher.ui.screens

import com.godeck.launcher.ui.theme.skinBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.GoDeckApp
import com.godeck.launcher.data.community.ArtSource
import com.godeck.launcher.data.community.DEFAULT_FLAIRS
import com.godeck.launcher.data.community.SourceType
import com.godeck.launcher.ui.AppState
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.TextPrompt
import com.godeck.launcher.ui.components.ActionRow
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.launch

// ====================================================================== shared source actions

private fun cleanValue(v: String) = v.trim().removePrefix("/").removePrefix("r/").trim('/')

private fun AppState.promptSource(type: SourceType, initial: String = "", onDone: (String) -> Unit) {
    prompt = TextPrompt(title = type.label, initial = initial, placeholder = type.hint, confirm = "Save") { onDone(cleanValue(it)) }
}

/** Edit a source: its value, and for subreddits also the flair filter. */
fun AppState.editSource(app: GoDeckApp, pkg: String, s: ArtSource) {
    fun replace(new: ArtSource) {
        val list = app.extras.flow(pkg).value.sources.orEmpty()
        app.extras.setSources(pkg, list.map { if (it == s) new else it })
    }
    val index = app.extras.flow(pkg).value.sources.orEmpty().indexOf(s)
    if (s.type == SourceType.Steam) {
        closeOverlays(); push(Screen.SourcePicker(pkg, SourceType.Steam, index))
        return
    }
    if (s.type != SourceType.Subreddit) {
        promptSource(s.type, s.value) { v -> replace(s.copy(value = v)) }
        return
    }
    options = OptionsMenu(
        "Edit ${s.label}",
        listOf(
            OptionItem("Change subreddit…") { closeOverlays(); push(Screen.SourcePicker(pkg, SourceType.Subreddit, index)) },
            OptionItem("Flair filter…") {
                prompt = TextPrompt(
                    title = "Flairs to include (comma-separated)", initial = s.flair,
                    placeholder = "Blank = every image post", confirm = "Save",
                ) { v -> replace(s.copy(flair = v.trim())) }
            },
            OptionItem("Reset flair filter") { closeOverlays(); replace(s.copy(flair = DEFAULT_FLAIRS)) },
            OptionItem("Cancel", groupStart = true) { closeOverlays() },
        ),
    )
}

/** Remove a source, after confirming. */
fun AppState.removeSource(app: GoDeckApp, pkg: String, s: ArtSource) {
    options = OptionsMenu(
        "Remove ${s.label}?",
        listOf(
            OptionItem("Remove") {
                closeOverlays()
                val list = app.extras.flow(pkg).value.sources.orEmpty()
                app.extras.setSources(pkg, list - s)
                toast = "Removed ${s.label}"
            },
            OptionItem("Cancel", groupStart = true) { closeOverlays() },
        ),
    )
}

fun AppState.toggleSource(app: GoDeckApp, pkg: String, s: ArtSource) {
    val list = app.extras.flow(pkg).value.sources.orEmpty()
    app.extras.setSources(pkg, list.map { if (it == s) s.copy(enabled = !s.enabled) else it })
}

/** All actions for one source (Y on a source chip in the Artwork tab). */
fun AppState.sourceMenu(app: GoDeckApp, pkg: String, s: ArtSource) {
    options = OptionsMenu(
        s.label,
        listOf(
            OptionItem("Edit…") { editSource(app, pkg, s) },
            OptionItem(if (s.enabled) "Turn off" else "Turn on") { closeOverlays(); toggleSource(app, pkg, s) },
            OptionItem("Remove…") { removeSource(app, pkg, s) },
            OptionItem("All sources…", groupStart = true) { closeOverlays(); push(Screen.ArtSources(pkg)) },
            OptionItem("Cancel", groupStart = true) { closeOverlays() },
        ),
    )
}

// ====================================================================== screen

/** Per-game list of community artwork sources (gear button on the Artwork tab). */
@Composable
fun ArtSourcesScreen(pkg: String) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = rememberCoroutineScope()
    val all by app.repo.apps.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg } ?: return
    val extras by app.extras.flow(pkg).collectAsState()
    val sources = extras.sources.orEmpty()
    val memory = rememberFocusMemory("sources:$pkg", "add")

    ScreenHints(Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))

    fun addSource() {
        state.options = OptionsMenu(
            "Add a source",
            SourceType.entries.map { t ->
                OptionItem(t.label) {
                    if (t == SourceType.Web) {
                        state.promptSource(t) { v ->
                            val list = app.extras.flow(pkg).value.sources.orEmpty()
                            app.extras.setSources(pkg, list + ArtSource(t, v))
                        }
                    } else {
                        // Steam games and subreddits: search by name and pick from a list.
                        state.closeOverlays()
                        state.push(Screen.SourcePicker(pkg, t))
                    }
                }
            } + OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .skinBackdrop()
            .padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())
            .verticalScroll(rememberScrollState())
            .padding(start = 27.dp, end = 27.dp, top = 12.dp, bottom = 20.dp)
            .focusGroup(),
    ) {
        Text("Artwork sources", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(game.name, fontSize = 13.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(6.dp))
        Text(
            "Community artwork on the game page comes from these places. Subreddits show image, GIF and video " +
                "posts whose flair matches the filter; Steam shows the community's top-rated artwork; a web page " +
                "or RSS feed shows the images it links to.",
            fontSize = 14.sp, color = Deck.TextSoft, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(10.dp))

        if (sources.isEmpty()) {
            Text(
                if (extras.sources == null) "Still detecting sources…" else "No sources yet.",
                fontSize = 14.sp, color = Deck.TextMuted, modifier = Modifier.padding(12.dp),
            )
        }
        sources.forEachIndexed { i, s -> SourceRow(s, Modifier.remembered(memory, "src:$i"), pkg) }

        Spacer(Modifier.height(8.dp))
        Box(Modifier.remembered(memory, "add")) {
            ActionRow("Add source", "A subreddit, a Steam app, or any web page or RSS feed with images.", "Add") { addSource() }
        }
        ActionRow("Detect again", "Look up this game's subreddit and Steam community automatically.", "Detect") {
            scope.launch { app.extras.redetect(pkg, game.name); state.toast = "Sources updated" }
        }
        if (sources.any { it.type == SourceType.Subreddit }) {
            Text(
                "Subreddit artwork loads through the Arctic Shift Reddit archive, so no Reddit account is needed.",
                fontSize = 12.sp, color = Deck.TextDim, lineHeight = 17.sp, modifier = Modifier.padding(start = 12.dp, top = 8.dp),
            )
        }
    }
}

/** One source: name and details, with On/Off, Edit and Remove buttons. */
@Composable
private fun SourceRow(s: ArtSource, firstButton: Modifier, pkg: String) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val detail = buildString {
        append(s.type.label)
        if (s.type == SourceType.Subreddit) append(if (s.flair.isBlank()) " · every image post" else " · flairs: ${s.flair}")
    }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Deck.PanelRaised.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(s.label, fontSize = 15.sp, color = if (s.enabled) Color.White else Deck.TextMuted, fontWeight = FontWeight.Medium)
                Text(detail, fontSize = 12.sp, color = Deck.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Box(firstButton) { LinkButton(if (s.enabled) "On" else "Off", small = true) { state.toggleSource(app, pkg, s) } }
            Spacer(Modifier.width(8.dp))
            LinkButton("Edit", small = true) { state.editSource(app, pkg, s) }
            Spacer(Modifier.width(8.dp))
            LinkButton("Remove", small = true) { state.removeSource(app, pkg, s) }
        }
        Spacer(Modifier.height(8.dp))
    }
}
