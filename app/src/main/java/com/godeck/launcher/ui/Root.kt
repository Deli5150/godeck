package com.godeck.launcher.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.components.BottomBar
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.TopBar
import com.godeck.launcher.ui.screens.ArtworkScreen
import com.godeck.launcher.ui.screens.DetailScreen
import com.godeck.launcher.ui.screens.HomeScreen
import com.godeck.launcher.ui.screens.LibraryScreen
import com.godeck.launcher.ui.screens.MediaScreen
import com.godeck.launcher.ui.screens.PropertiesScreen
import com.godeck.launcher.ui.screens.SettingsScreen
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay

@Composable
fun DeckRoot() {
    val state = LocalAppState.current
    val app = LocalApp.current
    val settings by app.settings.state.collectAsState()
    val holder = rememberSaveableStateHolder()

    // Always consume Back: a home launcher must never finish itself.
    BackHandler { state.back() }

    // Global buttons: lowest-priority handler, screens/overlays registered later win.
    GamepadHandler { btn ->
        when (btn) {
            Btn.Mode -> { state.toggleMenu(); true }
            Btn.Select -> { state.toggleQam(); true }
            else -> false
        }
    }

    val overlay = state.overlayOpen
    val screen = state.current

    Box(Modifier.fillMaxSize().background(Deck.Bg)) {
        // ---------------------------------------------------------- screen content
        Box(
            Modifier
                .fillMaxSize()
                .then(if (overlay && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(14.dp) else Modifier)
                // While an overlay is up nothing underneath may take focus.
                .focusProperties { canFocus = !overlay },
        ) {
            Crossfade(targetState = screen, animationSpec = tween(160), label = "screen") { s ->
                holder.SaveableStateProvider(s.key) {
                    when (s) {
                        Screen.Home -> HomeScreen()
                        is Screen.Library -> LibraryScreen(s.search)
                        is Screen.Detail -> DetailScreen(s.pkg)
                        is Screen.Artwork -> ArtworkScreen(s.pkg, s.type)
                        is Screen.Properties -> PropertiesScreen(s.pkg)
                        Screen.Media -> MediaScreen()
                        Screen.Settings -> SettingsScreen()
                    }
                }
            }
        }

        // ---------------------------------------------------------- dim layer
        AnimatedVisibility(overlay, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable(remember { MutableInteractionSource() }, null) { state.back() },
            )
        }

        // ---------------------------------------------------------- top bar (always on top)
        val libraryOwnsTopBar = screen is Screen.Library && !overlay
        if (!libraryOwnsTopBar) {
            TopBar(
                settings = settings,
                avatarFile = app.repo.avatarFile,
                scrim = overlay || screen !is Screen.Home && screen !is Screen.Detail,
                showSearch = !(state.qamOpen || state.options != null),
                onSearch = { state.navigateRoot(Screen.Library(search = true)) },
                onAvatar = { state.toggleQam() },
                // Touch-only: D-pad navigation never wanders up into the status bar.
                modifier = Modifier.focusProperties { canFocus = false },
            )
        }

        // ---------------------------------------------------------- overlays
        Box(Modifier.fillMaxSize().padding(top = 40.dp, bottom = 40.dp)) {
            AnimatedVisibility(
                state.menuOpen,
                enter = slideInHorizontally(tween(180)) { -it },
                exit = slideOutHorizontally(tween(160)) { -it },
            ) { MainMenuPanel() }
            AnimatedVisibility(
                state.qamOpen,
                modifier = Modifier.align(Alignment.TopEnd),
                enter = slideInHorizontally(tween(180)) { it },
                exit = slideOutHorizontally(tween(160)) { it },
            ) { QuickAccessPanel() }
        }
        state.options?.let { OptionsPopup(it) }

        // ---------------------------------------------------------- bottom bar
        val hints = when {
            overlay -> listOf(Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
            else -> state.screenHints
        }
        Box(Modifier.align(Alignment.BottomCenter)) {
            BottomBar(
                hints = hints,
                onMenu = { state.toggleMenu() },
                onHint = { g ->
                    when (g) {
                        Glyph.B -> state.back()
                        else -> Unit
                    }
                },
                modifier = Modifier.focusProperties { canFocus = false },
            )
        }

        // ---------------------------------------------------------- toast
        state.toast?.let { msg ->
            LaunchedEffect(msg) { delay(2800); state.toast = null }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
                    .background(Deck.PanelRaised, RoundedCornerShape(4.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(msg, color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

/** Lets a screen publish its bottom-bar hints. */
@Composable
fun ScreenHints(vararg hints: Hint) {
    val state = LocalAppState.current
    val list = hints.toList()
    LaunchedEffect(list) { state.screenHints = list }
}
