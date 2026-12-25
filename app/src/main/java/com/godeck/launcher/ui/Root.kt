package com.godeck.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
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
import com.godeck.launcher.ui.screens.LogoPositionScreen
import com.godeck.launcher.ui.screens.ArtSourcesScreen
import com.godeck.launcher.ui.screens.SourcePickerScreen
import com.godeck.launcher.ui.screens.SettingsScreen
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay

@Composable
fun DeckRoot() {
    val app = LocalApp.current
    val state = LocalAppState.current
    val settings by app.settings.state.collectAsState()
    val phone = settings.deviceStyle == com.godeck.launcher.data.DeviceStyle.Phone
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val ui = DeviceUi(
        phone = phone,
        touch = phone && !(settings.controllerUi && state.controllerActive),
        portrait = config.screenHeightDp > config.screenWidthDp,
    )
    // Phone style: screens draw right to the edges of the display. Only the top bar is pushed below
    // a cut-out at the top (its background still fills the band), and a cut-out on a side or at the
    // bottom (landscape) gets a strip in the app's background colour.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cutout = WindowInsets.displayCutout
    // Phone style upright: the top band doubles as a status row (time, connection, battery), so it's
    // always at least tall enough for that even without a cut-out. Sideways there's no separate
    // status row (the slim top bar shows the time and battery itself), so only a real cut-out at
    // the top pushes it down.
    val cutoutTop = with(density) { cutout.getTop(density).toDp() }
    val topInset = when {
        !phone -> 0.dp
        ui.portrait -> maxOf(cutoutTop, 26.dp)
        else -> cutoutTop
    }
    // Phone style sideways: keep the bars' ends out of the screen's rounded corners. Android reports
    // each corner's radius; work out how far in a bar's content must sit at its height from the edge.
    val view = androidx.compose.ui.platform.LocalView.current
    val sides = cutout.union(WindowInsets.navigationBars)
    val leftPad = sides.getLeft(density, androidx.compose.ui.unit.LayoutDirection.Ltr).toFloat()
    val rightPad = sides.getRight(density, androidx.compose.ui.unit.LayoutDirection.Ltr).toFloat()
    val bottomPad = sides.getBottom(density).toFloat()
    val barEdges = if (phone && !ui.portrait && android.os.Build.VERSION.SDK_INT >= 31) {
        val insets = view.rootWindowInsets
        fun radius(pos: Int) = (insets?.getRoundedCorner(pos)?.radius ?: 0).toFloat()
        // Horizontal distance from the screen's side at which a point [y] px from the top/bottom
        // edge is clear of a corner of radius [r].
        fun clear(r: Float, y: Float): Float =
            if (r <= 0f || y >= r) 0f else r - kotlin.math.sqrt(r * r - (r - y) * (r - y))
        with(density) {
            val margin = 6.dp.toPx()
            val topY = topInset.toPx() + 4.dp.toPx() // top of the profile picture
            val bottomY = bottomPad + 9.dp.toPx() // bottom of the GODECK pill and hints
            fun edge(r: Float, y: Float, sidePad: Float) =
                (if (r > 0f) clear(r, y) + margin - sidePad else 0f).coerceAtLeast(0f).toDp()
            BarEdges(
                topStart = edge(radius(android.view.RoundedCorner.POSITION_TOP_LEFT), topY, leftPad),
                topEnd = edge(radius(android.view.RoundedCorner.POSITION_TOP_RIGHT), topY, rightPad),
                bottomStart = edge(radius(android.view.RoundedCorner.POSITION_BOTTOM_LEFT), bottomY, leftPad),
                bottomEnd = edge(radius(android.view.RoundedCorner.POSITION_BOTTOM_RIGHT), bottomY, rightPad),
            )
        }
    } else BarEdges()
    androidx.compose.runtime.CompositionLocalProvider(
        LocalDeviceUi provides ui,
        LocalTopInset provides topInset,
        LocalBarEdges provides barEdges,
        com.godeck.launcher.ui.components.LocalGlyphStyle provides settings.glyphStyle,
    ) {
        Box(Modifier.fillMaxSize().background(Deck.Bg)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .then(
                        // The navigation bar stays live in phone style (one-swipe Back): keep clear of it too.
                        // Clipped, so nothing scrolls out into the cut-out strip beside the screen.
                        if (phone) Modifier.windowInsetsPadding(
                            cutout.union(WindowInsets.navigationBars)
                                .only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Bottom),
                        ).clipToBounds() else Modifier,
                    ),
            ) {
                // First launch on this device: Google sign-in and the device style, once.
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var onboarding by androidx.compose.runtime.saveable.rememberSaveable {
                    androidx.compose.runtime.mutableStateOf(com.godeck.launcher.ui.screens.Onboarding.needed(ctx))
                }
                androidx.compose.runtime.SideEffect { state.onboarding = onboarding }
                if (onboarding) com.godeck.launcher.ui.screens.OnboardingScreen(onDone = {
                    com.godeck.launcher.ui.screens.Onboarding.finish(ctx)
                    onboarding = false
                }) else DeckRootContent()
            }
            // The strip under the gesture handle continues the bottom bar instead of being an empty band.
            if (phone) {
                val navBottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
                if (navBottom > 0.dp) Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(navBottom)
                        .background(if (state.immersive || (ui.portrait && ui.touch)) Deck.Bg else Deck.BottomBar),
                )
            }
        }
    }
}

@Composable
private fun DeckRootContent() {
    val state = LocalAppState.current
    val app = LocalApp.current
    val settings by app.settings.state.collectAsState()
    val ui = LocalDeviceUi.current
    val holder = rememberSaveableStateHolder()
    val gamepad = com.godeck.launcher.input.LocalGamepad.current
    // Menus, Library, game pages and Settings take on the colours of the chosen Home style.
    val palette = com.godeck.launcher.ui.theme.paletteFor(settings.homeStyle)
    val skin = com.godeck.launcher.ui.theme.Skin.forStyle(settings.homeStyle)
    androidx.compose.runtime.SideEffect {
        com.godeck.launcher.ui.theme.Deck.palette = palette
        com.godeck.launcher.ui.theme.Skin.current = skin
    }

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

    // A new version: offer it with a pop-up the next time you're on Home with nothing else open.
    // Once per version each time GoDeck starts, so "Later" doesn't keep bringing it back.
    val update by app.updater.state.collectAsState()
    val offered = remember { mutableSetOf<String>() }
    LaunchedEffect(update, screen, overlay) {
        val r = (update as? com.godeck.launcher.data.UpdateState.Available)?.release ?: return@LaunchedEffect
        if (screen != Screen.Home || overlay || r.tag in offered) return@LaunchedEffect
        kotlinx.coroutines.delay(600) // let Home settle first
        if (state.current == Screen.Home && !state.overlayOpen && offered.add(r.tag)) state.updatePopup = r
    }

    // Overlays fade the screen behind them instead of blurring it: a full-screen blur has to be
    // re-rendered every frame the content animates, which is the main source of menu jank.
    val dim by animateFloatAsState(if (overlay) 0.62f else 0f, tween(180), label = "dim")

    Box(
        Modifier
            .fillMaxSize()
            .background(Deck.Bg)
            .onFocusChanged { state.hasFocus = it.hasFocus },
    ) {
        // ---------------------------------------------------------- screen content
        Box(
            Modifier
                .fillMaxSize()
                // While an overlay is up, focus may not move into the screen underneath.
                // (Setting canFocus here instead would leak onto the screens' own focus groups
                // and make the invisible containers themselves focusable.)
                .focusProperties { onEnter = { if (overlay) cancelFocusChange() } }
                .focusGroup(),
        ) {
            AnimatedContent(
                targetState = screen,
                contentKey = { it.key },
                transitionSpec = {
                    val forward = state.stack.size >= 2 && targetState == state.stack.last() &&
                        initialState in state.stack
                    val enter = fadeIn(tween(200, delayMillis = 40)) +
                        scaleIn(tween(240, easing = EaseOutCubic), initialScale = if (forward) 0.97f else 1.03f)
                    val exit = fadeOut(tween(140)) +
                        scaleOut(tween(200, easing = EaseInCubic), targetScale = if (forward) 1.02f else 0.98f)
                    enter togetherWith exit
                },
                label = "screen",
            ) { s ->
                holder.SaveableStateProvider(s.key) {
                    when (s) {
                        Screen.Home -> HomeScreen()
                        is Screen.Library -> LibraryScreen(s.search)
                        is Screen.Detail -> DetailScreen(s.pkg, s.fromStreaming)
                        is Screen.Artwork -> ArtworkScreen(s.pkg, s.type)
                        is Screen.Properties -> PropertiesScreen(s.pkg)
                        is Screen.LogoPosition -> LogoPositionScreen(s.pkg)
                        is Screen.ArtSources -> ArtSourcesScreen(s.pkg)
                        is Screen.SourcePicker -> SourcePickerScreen(s.pkg, s.type, s.replace)
                        Screen.Media -> MediaScreen()
                        Screen.Settings -> SettingsScreen()
                        Screen.Profile -> com.godeck.launcher.ui.screens.ProfileScreen()
                    }
                }
            }
        }

        // ---------------------------------------------------------- dim layer
        if (dim > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = dim }
                    // A light System UI fades behind pop-ups to pale grey, so their dark titles stay readable.
                    .background(if (Deck.Light) Color(0xFFE9EDF1) else Color.Black)
                    .then(
                        if (overlay) Modifier.clickable(remember { MutableInteractionSource() }, null) { state.back() }
                        else Modifier,
                    ),
            )
        }

        // ---------------------------------------------------------- top bar (always on top)
        val libraryOwnsTopBar = screen is Screen.Library && !overlay
        // Phone style: an open picture viewer has its own Back button and takes the whole screen.
        val viewer = state.viewerOpen && !overlay && ui.phone
        if (!libraryOwnsTopBar && !(state.immersive && !overlay) && !viewer) {
            TopBar(
                settings = settings,
                avatarFile = app.repo.avatarFile,
                scrim = overlay || screen !is Screen.Home && screen !is Screen.Detail || (Deck.Light && screen is Screen.Detail),
                showSearch = !(state.qamOpen || state.options != null),
                onSearch = { state.navigateRoot(Screen.Library(search = true)) },
                onAvatar = { state.openProfile() },
                // Touch-only: D-pad navigation never wanders up into the status bar.
                modifier = Modifier.focusProperties { canFocus = false },
            )
        }

        // ---------------------------------------------------------- overlays
        Box(Modifier.fillMaxSize().padding(top = topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())) {
            AnimatedVisibility(
                state.menuOpen,
                enter = slideInHorizontally(tween(220, easing = EaseOutCubic)) { -it } + fadeIn(tween(120)),
                exit = slideOutHorizontally(tween(170, easing = EaseInCubic)) { -it } + fadeOut(tween(170)),
            ) { MainMenuPanel() }
            AnimatedVisibility(
                state.qamOpen,
                modifier = Modifier.align(Alignment.TopEnd),
                enter = slideInHorizontally(tween(220, easing = EaseOutCubic)) { it } + fadeIn(tween(120)),
                exit = slideOutHorizontally(tween(170, easing = EaseInCubic)) { it } + fadeOut(tween(170)),
            ) { QuickAccessPanel() }
        }
        // Keep the last menu around so it can animate out after `options` is cleared.
        var shownMenu by remember { mutableStateOf<OptionsMenu?>(null) }
        state.options?.let { shownMenu = it }
        AnimatedVisibility(
            state.options != null,
            enter = fadeIn(tween(140)) + scaleIn(tween(200, easing = EaseOutCubic), initialScale = 0.94f),
            exit = fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.97f),
        ) {
            shownMenu?.let { OptionsPopup(it) }
        }
        state.prompt?.let { PromptDialog(it) }
        state.updatePopup?.let { UpdatePopup(it) }
        state.steamDb?.let { SteamDbPane(it) }

        // ---------------------------------------------------------- bottom bar
        val hints = when {
            overlay -> listOf(Hint(Glyph.A, "Select"), Hint(Glyph.B, "Back"))
            else -> state.screenHints
        }
        if (!(state.immersive && !overlay) && ui.touch && !viewer) Box(Modifier.align(Alignment.BottomCenter)) {
            val dockModifier = Modifier.focusProperties { canFocus = false }
            if (ui.portrait) FloatingDock(
                menuOpen = state.menuOpen,
                home = screen == Screen.Home && !state.menuOpen && !state.qamOpen,
                qamOpen = state.qamOpen,
                onMenu = { state.toggleMenu() },
                onHome = { state.navigateRoot(Screen.Home) },
                onQuickAccess = { state.toggleQam() },
                modifier = dockModifier,
            ) else Dock(
                onMenu = { state.toggleMenu() },
                onHome = { state.navigateRoot(Screen.Home) },
                onQuickAccess = { state.toggleQam() },
                modifier = dockModifier,
            )
        }
        if (!(state.immersive && !overlay) && !ui.touch) Box(Modifier.align(Alignment.BottomCenter)) {
            BottomBar(
                hints = hints,
                onMenu = { state.toggleMenu() },
                // Tapping a hint does what the button does (touch users have no controller).
                onHint = { g ->
                    when (g) {
                        Glyph.B -> state.back()
                        Glyph.Options -> gamepad.dispatch(Btn.Start)
                        Glyph.View -> gamepad.dispatch(Btn.Select)
                        Glyph.X -> gamepad.dispatch(Btn.X)
                        Glyph.Y -> gamepad.dispatch(Btn.Y)
                        Glyph.L1 -> gamepad.dispatch(Btn.L1)
                        Glyph.R1 -> gamepad.dispatch(Btn.R1)
                        Glyph.A -> Unit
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
                    .padding(bottom = bottomBarSpace() + 16.dp)
                    .background(Deck.PanelRaised, RoundedCornerShape(4.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(msg, color = Deck.Text, fontSize = 14.sp)
            }
        }
    }
}

/** Phone style, touch: Menu, Home and Quick Access in place of the controller hints. */
@Composable
private fun Dock(onMenu: () -> Unit, onHome: () -> Unit, onQuickAccess: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().height(DOCK_HEIGHT.dp).background(Deck.BottomBar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockButton(Icons.Default.Menu, "Menu", onMenu)
        DockButton(Icons.Default.Home, "Home", onHome)
        DockButton(Icons.Default.MoreHoriz, "Quick access", onQuickAccess)
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.DockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit,
) {
    Box(
        Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        com.godeck.launcher.ui.theme.Icon(icon, label, tint = Deck.Text, modifier = Modifier.size(30.dp))
    }
}

/**
 * Phone style held upright: a One UI-style dock floating above the bottom of the screen, a
 * rounded bar inset from the edges with the current place highlighted.
 */
@Composable
private fun FloatingDock(
    menuOpen: Boolean,
    home: Boolean,
    qamOpen: Boolean,
    onMenu: () -> Unit,
    onHome: () -> Unit,
    onQuickAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(FLOATING_DOCK_HEIGHT.dp / 2)
    // A compact pill in the middle, just wide enough for its three buttons.
    Box(
        modifier.fillMaxWidth()
            .padding(horizontal = FLOATING_DOCK_SIDE.dp)
            .padding(top = FLOATING_DOCK_GAP_TOP.dp, bottom = FLOATING_DOCK_GAP_BOTTOM.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Row(
            Modifier
                .height(FLOATING_DOCK_HEIGHT.dp)
                .shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                // A shade lighter than the screen behind it, so it reads as floating above.
                .background(androidx.compose.ui.graphics.lerp(Deck.PanelRaised, Color.White, 0.06f), shape)
                .border(1.dp, Deck.Ink.copy(alpha = 0.10f), shape)
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
        ) {
            FloatingDockButton(Icons.Default.Menu, "Menu", menuOpen, onMenu)
            FloatingDockButton(Icons.Default.Home, "Home", home, onHome)
            FloatingDockButton(Icons.Default.MoreHoriz, "Quick access", qamOpen, onQuickAccess)
        }
    }
}

@Composable
private fun FloatingDockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, onClick: () -> Unit,
) {
    val bg by androidx.compose.animation.animateColorAsState(
        if (selected) Deck.Ink.copy(alpha = 0.16f) else Color.Transparent, tween(180), label = "dockSel",
    )
    val shape = RoundedCornerShape((FLOATING_DOCK_HEIGHT - 12).dp / 2)
    // Icons only; the label is kept for screen readers.
    Box(
        Modifier.width(FLOATING_DOCK_BUTTON.dp).fillMaxHeight().clip(shape).background(bg, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        com.godeck.launcher.ui.theme.Icon(
            icon, label, tint = if (selected) Deck.Text else Deck.Ink.copy(alpha = 0.72f), modifier = Modifier.size(26.dp),
        )
    }
}

/** Lets a screen publish its bottom-bar hints. */
@Composable
fun ScreenHints(vararg hints: Hint) {
    val state = LocalAppState.current
    val list = hints.toList()
    LaunchedEffect(list) { state.screenHints = list }
}
