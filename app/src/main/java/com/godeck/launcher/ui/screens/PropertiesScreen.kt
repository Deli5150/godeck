package com.godeck.launcher.ui.screens

import com.godeck.launcher.ui.theme.skinBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.ActionRow
import com.godeck.launcher.ui.components.DeckTextField
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.SettingRow
import com.godeck.launcher.ui.components.ToggleRow
import com.godeck.launcher.ui.theme.Deck

@Composable
fun PropertiesScreen(pkg: String) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg } ?: return
    var name by rememberSaveable { mutableStateOf(game.meta.customName ?: "") }

    ScreenHints(Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))

    Column(
        Modifier
            .fillMaxSize()
            .skinBackdrop()
            .padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (com.godeck.launcher.ui.LocalDeviceUi.current.portrait) 16.dp else 120.dp, vertical = 20.dp),
    ) {
        Text("Properties", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(game.label, fontSize = 13.sp, color = Deck.TextMuted)
        Spacer(Modifier.height(16.dp))

        SettingRow("Display name", "Leave empty to use the app's own name.") {
            DeckTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = game.label,
                modifier = Modifier.fillMaxWidth(0.55f),
                onDone = { app.repo.rename(pkg, name) },
            )
        }
        ToggleRow("Show as a game", "Games get full artwork in the Library and appear on Home.", game.isGame) {
            app.repo.setGameOverride(pkg, it)
        }
        ToggleRow("Favorite", null, game.favorite) { app.repo.toggleFavorite(pkg) }
        ToggleRow("Hidden", "Hidden apps don't appear anywhere except Settings › Library.", game.meta.hidden) {
            app.repo.setHidden(pkg, it)
        }
        ActionRow("Artwork", "Choose covers, heroes and logos from SteamGridDB.", "Change…") {
            state.push(Screen.Artwork(pkg))
        }
        ActionRow("Reset artwork", "Go back to the generated cover.", "Reset") { app.repo.resetArt(pkg) }
        Spacer(Modifier.fillMaxWidth().height(40.dp))
    }
}
