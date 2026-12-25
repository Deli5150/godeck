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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.godeck.launcher.data.community.ArtSource
import com.godeck.launcher.data.community.SourceMatch
import com.godeck.launcher.data.community.SourceSearch
import com.godeck.launcher.data.community.SourceType
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Type a name, pick a match: Steam games (from the Steam store) or subreddits (largest first,
 * adult subreddits left out). Adds a new source, or replaces source [replace] when editing.
 */
@Composable
fun SourcePickerScreen(pkg: String, type: SourceType, replace: Int?) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg } ?: return
    val extras by app.extras.flow(pkg).collectAsState()
    val existing = replace?.let { extras.sources?.getOrNull(it) }

    var query by rememberSaveable { mutableStateOf(existing?.value ?: game.name) }
    var results by remember { mutableStateOf<List<SourceMatch>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Search as you type (debounced so every keystroke doesn't hit the network).
    LaunchedEffect(query) {
        delay(350)
        loading = true; error = null
        results = runCatching {
            withContext(Dispatchers.IO) {
                if (type == SourceType.Steam) SourceSearch.steam(query) else SourceSearch.subreddits(query)
            }
        }.onFailure { error = "Search didn't respond. Check your connection." }.getOrDefault(emptyList())
        loading = false
    }

    fun choose(value: String) {
        val list = extras.sources.orEmpty()
        val updated = if (replace != null && replace in list.indices) {
            list.mapIndexed { i, s -> if (i == replace) s.copy(value = value) else s }
        } else {
            list + ArtSource(type, value)
        }
        app.extras.setSources(pkg, updated)
        val label = if (type == SourceType.Subreddit) "r/$value" else "Steam app $value"
        state.toast = if (replace != null) "Changed to $label" else "Added $label"
        state.pop()
    }

    val noun = if (type == SourceType.Steam) "Steam game" else "subreddit"
    ScreenHints(Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))

    Column(
        Modifier
            .fillMaxSize()
            .skinBackdrop()
            .padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())
            .verticalScroll(rememberScrollState())
            .padding(start = 27.dp, end = 27.dp, top = 12.dp, bottom = 20.dp)
            .focusGroup(),
    ) {
        Text(
            (if (replace != null) "Change " else "Add ") + if (type == SourceType.Steam) "Steam Community source" else "subreddit source",
            fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White,
        )
        Text(game.name, fontSize = 13.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(12.dp))
        DeckTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search for a $noun",
            modifier = Modifier.fillMaxWidth(),
            startEditing = true,
            leading = { Icon(Icons.Default.Search, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (type == SourceType.Steam) "Matches from the Steam store. Pick the game whose community artwork you want."
            else "Subreddits whose name starts with what you type (spaces are ignored), largest first. Adult subreddits are hidden.",
            fontSize = 12.sp, color = Deck.TextDim, modifier = Modifier.padding(bottom = 10.dp),
        )

        when {
            loading && results.isEmpty() -> Box(Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = Deck.Accent, strokeWidth = 2.dp)
            }
            error != null -> Text(error!!, fontSize = 14.sp, color = Color(0xFFFFB36B))
            results.isEmpty() -> Text("No ${noun}s match \"$query\".", fontSize = 14.sp, color = Deck.TextMuted)
        }
        results.forEach { m -> MatchRow(m, type, current = m.value.equals(existing?.value, true)) { choose(m.value) } }

        // Manual entry, e.g. a subreddit the search doesn't know yet or an exact Steam app ID.
        val typed = query.trim().removePrefix("r/").trim('/')
        if (typed.isNotEmpty() && results.none { it.value.equals(typed, true) }) {
            val ok = type != SourceType.Steam || typed.all { it.isDigit() }
            if (ok) MatchRow(
                SourceMatch(typed, if (type == SourceType.Subreddit) "Use r/$typed as typed" else "Use Steam app $typed", "Not checked", null),
                type, current = false,
            ) { choose(typed) }
        }
    }
}

@Composable
private fun MatchRow(m: SourceMatch, type: SourceType, current: Boolean, onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .background(if (focused) Deck.Hover else Deck.PanelRaised.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
            .deckFocus(RoundedCornerShape(3.dp), ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (type == SourceType.Steam) {
            Box(Modifier.width(92.dp).height(35.dp).clip(RoundedCornerShape(2.dp)).background(Deck.IconButton)) {
                m.image?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
        } else {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Deck.IconButton), contentAlignment = Alignment.Center) {
                if (m.image != null) AsyncImage(model = m.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Text("r/", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(m.subtitle, fontSize = 12.sp, color = Deck.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (current) Text("CURRENT", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Deck.Accent)
    }
}
