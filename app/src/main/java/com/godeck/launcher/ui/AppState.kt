package com.godeck.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.godeck.launcher.GoDeckApp
import com.godeck.launcher.data.ArtType
import com.godeck.launcher.ui.components.Hint

sealed interface Screen {
    val key: String
    data object Home : Screen { override val key = "home" }
    data class Library(val search: Boolean = false) : Screen { override val key = "library" }
    /** [visit] makes each opening of a game page fresh (top of the page, Play focused), while
     *  coming back to it from a screen opened inside it keeps its state. */
    /** [fromStreaming]: opened from the Library's Streaming tab. */
    data class Detail(val pkg: String, val visit: Long = System.nanoTime(), val fromStreaming: Boolean = false) : Screen { override val key = "detail:$pkg:$visit" }
    data class Artwork(val pkg: String, val type: ArtType = ArtType.Capsule) : Screen { override val key = "art:$pkg" }
    data class Properties(val pkg: String) : Screen { override val key = "props:$pkg" }
    data class LogoPosition(val pkg: String) : Screen { override val key = "logo:$pkg" }
    data class ArtSources(val pkg: String) : Screen { override val key = "sources:$pkg" }
    /** Search for a Steam app or subreddit to add as a source, or to replace source [replace]. */
    data class SourcePicker(
        val pkg: String,
        val type: com.godeck.launcher.data.community.SourceType,
        val replace: Int? = null,
    ) : Screen { override val key = "pick:$pkg:$type:$replace" }
    data object Media : Screen { override val key = "media" }
    data object Settings : Screen { override val key = "settings" }
    data object Profile : Screen { override val key = "profile" }
}

/** A generic popup menu (the "Options" menu for a game, the Power menu, sort pickers…). */
data class OptionsMenu(val title: String, val items: List<OptionItem>)

/** A small popup asking for one line of text (e.g. a collection name). */
data class TextPrompt(
    val title: String,
    val initial: String = "",
    val placeholder: String = "",
    val confirm: String = "Save",
    val onDone: (String) -> Unit,
)

/** Open the SteamDB pane for game [pkg] ([name] seeds "Change game"). */
data class SteamDbRequest(val pkg: String, val name: String)

data class OptionItem(
    val label: String,
    val primary: Boolean = false,
    val groupStart: Boolean = false,
    val submenu: Boolean = false,
    val action: () -> Unit,
)

@Stable
class AppState {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = stack.last()

    var menuOpen by mutableStateOf(false)
    var qamOpen by mutableStateOf(false)
    private var _options by mutableStateOf<OptionsMenu?>(null)
    /** Opening a popup closes the side panels: their focus traps would otherwise keep focus from it. */
    var options: OptionsMenu?
        get() = _options
        set(value) {
            if (value != null) { menuOpen = false; qamOpen = false }
            _options = value
        }
    var toast by mutableStateOf<String?>(null)

    private var _prompt by mutableStateOf<TextPrompt?>(null)
    var prompt: TextPrompt?
        get() = _prompt
        set(value) {
            if (value != null) { menuOpen = false; qamOpen = false; _options = null }
            _prompt = value
        }

    /** Settings section to open next time Settings is shown (e.g. "Updates" from a notification). */
    var settingsJump by mutableStateOf<String?>(null)

    /** Full-screen viewing (e.g. a screenshot with the UI hidden): top and bottom bars are hidden. */
    var immersive by mutableStateOf(false)

    /** A full-screen picture viewer is open: it has its own Back button, so the top bar and dock hide. */
    var viewerOpen by mutableStateOf(false)

    /** Bottom-bar hints published by the current screen. */
    var screenHints by mutableStateOf<List<Hint>>(emptyList())

    /** Bumped whenever an overlay closes so the screen underneath can re-focus its last item. */
    var focusEpoch by mutableIntStateOf(0)

    /** The first-launch setup is showing: the menus, Quick Access and their buttons are off. */
    var onboarding by mutableStateOf(false)

    /** Whether any GoDeck element currently holds focus (kept up to date by the root layout). */
    var hasFocus = false

    /** A text box is being typed in: nothing may move focus away from it (see rememberFocusMemory). */
    var textEditing = false

    /** The last input came from a controller (cleared by the next touch). */
    var controllerActive by mutableStateOf(false)

    /** "Update available" pop-up on Home. */
    var updatePopup by mutableStateOf<com.godeck.launcher.data.ReleaseInfo?>(null)

    /** SteamDB plugin pane for a game page. */
    var steamDb by mutableStateOf<SteamDbRequest?>(null)
    /** The pane's own Back (e.g. from its search or web view back to the stats); false = close it. */
    var steamDbBack: (() -> Boolean)? = null

    val overlayOpen: Boolean get() = menuOpen || qamOpen || options != null || prompt != null || updatePopup != null || steamDb != null

    fun push(s: Screen) {
        closeOverlays()
        if (stack.last() != s) stack.add(s)
    }

    /** Go to a top-level destination from the main menu. */
    /**
     * Set when Home is chosen from the side menu: Home then starts at the beginning (scrolled to
     * the top, most recently played game selected). Every other way back keeps your place.
     */
    var homeResetPending by mutableStateOf(false)

    /** Home from the side menu: back to the start of Home. */
    fun goHomeFromMenu() {
        homeResetPending = true
        navigateRoot(Screen.Home)
    }

    fun navigateRoot(s: Screen) {
        closeOverlays()
        stack.clear()
        stack.add(Screen.Home)
        if (s != Screen.Home) stack.add(s)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Profile picture tap: straight to Settings › Profile. */
    /** Your gaming profile (the picture at the top right). */
    fun openProfile() {
        closeOverlays()
        if (stack.lastOrNull() != Screen.Profile) push(Screen.Profile)
    }

    /** Name and picture, in Settings. */
    fun editProfile() {
        settingsJump = "Profile"
        navigateRoot(Screen.Settings)
    }

    fun closeOverlays() {
        val was = overlayOpen
        menuOpen = false; qamOpen = false; options = null; prompt = null; updatePopup = null; steamDb = null
        if (was) focusEpoch++
    }

    /** Handles B / Back. Returns false only when there is nothing left to close. */
    fun back(): Boolean = when {
        prompt != null -> { prompt = null; focusEpoch++; true }
        updatePopup != null -> { updatePopup = null; focusEpoch++; true }
        steamDb != null -> { if (steamDbBack?.invoke() != true) { steamDb = null; focusEpoch++ }; true }
        options != null -> { options = null; focusEpoch++; true }
        menuOpen -> { menuOpen = false; focusEpoch++; true }
        qamOpen -> { qamOpen = false; focusEpoch++; true }
        else -> pop()
    }

    fun toggleMenu() {
        val open = !menuOpen
        options = null; qamOpen = false
        menuOpen = open
        if (!open) focusEpoch++
    }

    fun toggleQam() {
        val open = !qamOpen
        options = null; menuOpen = false
        qamOpen = open
        if (!open) focusEpoch++
    }
}

val LocalAppState = compositionLocalOf<AppState> { error("no AppState") }

/**
 * How the UI should adapt to the device. [phone]: the Phone device style is on. [touch]: show the
 * touch dock instead of controller button hints (phone style, and no controller in use or the
 * controller UI is turned off). [portrait]: the screen is taller than wide.
 */
data class DeviceUi(val phone: Boolean = false, val touch: Boolean = false, val portrait: Boolean = false)

val LocalDeviceUi = compositionLocalOf { DeviceUi() }

/** Phone style: height of the camera cut-out band at the top, which the top bar extends over. */
val LocalTopInset = compositionLocalOf { 0.dp }

/**
 * Phone style sideways: how far in from each end the top and bottom bars must keep their content
 * so nothing (like the profile picture) sits in the screen's rounded corners. Measured from the
 * bar's own edge; the bars use the larger of this and their usual padding.
 */
data class BarEdges(
    val topStart: androidx.compose.ui.unit.Dp = 0.dp,
    val topEnd: androidx.compose.ui.unit.Dp = 0.dp,
    val bottomStart: androidx.compose.ui.unit.Dp = 0.dp,
    val bottomEnd: androidx.compose.ui.unit.Dp = 0.dp,
)

val LocalBarEdges = compositionLocalOf { BarEdges() }

/** Space the top bar takes (plus any cut-out band above it); screens start their content below it. */
@Composable
fun topBarSpace(): androidx.compose.ui.unit.Dp =
    (if (LocalDeviceUi.current.let { it.phone && it.portrait }) PHONE_TOP_BAR.dp else 40.dp) + LocalTopInset.current

/** Phone style held upright: the top bar row is taller, for bigger search and profile buttons. */
const val PHONE_TOP_BAR = 52

/** Height of the bottom bar: the taller touch dock (phone style), or the controller hint bar. */
const val DOCK_HEIGHT = 56

/** Phone style upright: the floating dock and the gaps around it. */
const val FLOATING_DOCK_HEIGHT = 56
/** Width of each of the floating dock's three buttons. */
const val FLOATING_DOCK_BUTTON = 72
const val FLOATING_DOCK_SIDE = 16
const val FLOATING_DOCK_GAP_TOP = 6
const val FLOATING_DOCK_GAP_BOTTOM = 10

@Composable
fun bottomBarSpace(): androidx.compose.ui.unit.Dp = LocalDeviceUi.current.let {
    when {
        it.touch && it.portrait -> (FLOATING_DOCK_HEIGHT + FLOATING_DOCK_GAP_TOP + FLOATING_DOCK_GAP_BOTTOM).dp
        it.touch -> DOCK_HEIGHT.dp
        else -> 40.dp
    }
}
val LocalApp = compositionLocalOf<GoDeckApp> { error("no app") }

// ------------------------------------------------------------------ focus memory

/**
 * Remembers which item on a screen had focus (by a stable string key, saved across
 * navigation) and puts focus back there when the screen is re-entered or an overlay closes.
 */
@Stable
class FocusMemory(initialKey: String?) {
    var key by mutableStateOf(initialKey)
    private val requesters = HashMap<String, FocusRequester>()

    fun requester(key: String): FocusRequester = requesters.getOrPut(key) { FocusRequester() }

    fun tryRestore(fallback: String?): Boolean {
        for (k in listOfNotNull(key, fallback)) {
            val r = requesters[k] ?: continue
            if (runCatching { r.requestFocus() }.getOrDefault(false)) return true
        }
        return false
    }
}

@Composable
fun rememberFocusMemory(screenKey: String, fallback: String?, enabled: Boolean = true): FocusMemory {
    var saved by rememberSaveable(screenKey) { mutableStateOf<String?>(null) }
    val memory = remember(screenKey) { FocusMemory(saved) }
    // Mirror into saveable state so it survives this screen leaving the stack temporarily.
    LaunchedEffect(memory.key) { saved = memory.key }
    val app = LocalAppState.current
    LaunchedEffect(app.focusEpoch, app.overlayOpen, fallback, enabled) {
        if (app.overlayOpen || !enabled) return@LaunchedEffect
        // Lazy items may need a frame or two to be composed and attached.
        repeat(30) {
            withFrameNanos { }
            // Typing in a search box filters the list, which changes the fallback; restoring
            // focus then would pull it out of the box mid-word.
            if (app.textEditing) return@LaunchedEffect
            if (memory.tryRestore(fallback)) return@LaunchedEffect
        }
    }
    return memory
}

fun Modifier.remembered(memory: FocusMemory, key: String): Modifier =
    this.focusRequester(memory.requester(key)).onFocusChanged { if (it.isFocused) memory.key = key }
