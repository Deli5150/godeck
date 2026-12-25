package com.godeck.launcher

import android.content.Intent
import android.content.pm.ActivityInfo
import android.view.MotionEvent
import androidx.lifecycle.lifecycleScope
import com.godeck.launcher.data.DeviceStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.godeck.launcher.input.GamepadDispatcher
import com.godeck.launcher.input.LocalGamepad
import com.godeck.launcher.input.keyToBtn
import com.godeck.launcher.ui.AppState
import com.godeck.launcher.ui.DeckRoot
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.theme.GoDeckTheme

class MainActivity : ComponentActivity() {

    private val gamepad = GamepadDispatcher()
    private var appState: AppState? = null
    private val app get() = application as GoDeckApp

    override fun onCreate(savedInstanceState: Bundle?) {
        // Handheld stays landscape; the phone style follows the device's auto-rotate setting. Set
        // before the window exists so a phone held upright opens upright (no landscape flash).
        onboarding = com.godeck.launcher.ui.screens.Onboarding.needed(this)
        applyOrientation(app.settings.value.deviceStyle)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Android's launch screen shows the logo's blue core, exactly where GoDeck's launch
        // animation draws it: drop it instantly (no fade, which would dim the core) so the
        // animation carries straight on from it.
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        hideSystemBars()
        lifecycleScope.launch {
            app.settings.state.map { it.deviceStyle }.distinctUntilChanged().collect { applyOrientation(it); hideSystemBars() }
        }
        pendingOpenUpdates = intent?.action == com.godeck.launcher.data.UpdateNotifier.ACTION_OPEN_UPDATES
        com.godeck.launcher.ui.theme.Deck.palette = com.godeck.launcher.ui.theme.paletteFor(app.settings.value.homeStyle)
        com.godeck.launcher.ui.theme.Skin.current = com.godeck.launcher.ui.theme.Skin.forStyle(app.settings.value.homeStyle)
        val compose = ComposeView(this).apply {
            setContent {
                val state = remember { AppState().also { it.onboarding = onboarding } }.also { appState = it }
                // The first-launch setup turns with the device; afterwards the chosen style decides.
                androidx.compose.runtime.LaunchedEffect(state.onboarding) {
                    if (onboarding != state.onboarding) { onboarding = state.onboarding; applyOrientation(app.settings.value.deviceStyle) }
                }
                androidx.compose.runtime.LaunchedEffect(Unit) { if (pendingOpenUpdates) { pendingOpenUpdates = false; openUpdates(state) } }
                CompositionLocalProvider(
                    LocalGamepad provides gamepad,
                    LocalApp provides app,
                    LocalAppState provides state,
                    // Treat input as controller input even after the screen is touched. Otherwise
                    // Android's "touch mode" makes every clickable unfocusable, and the controller
                    // appears dead until something re-grabs focus.
                    LocalInputModeManager provides AlwaysKeyboard,
                ) {
                    val deviceStyle by app.settings.state.collectAsState()
                    GoDeckTheme(phone = deviceStyle.deviceStyle == DeviceStyle.Phone) {
                        androidx.compose.foundation.layout.Box {
                            DeckRoot()
                            com.godeck.launcher.ui.LaunchAnimation()
                        }
                    }
                }
            }
        }
        setContentView(
            KeyRoot().apply { addView(compose, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) },
        )
        com.godeck.launcher.data.community.RedditWeb.attach(this)
        com.godeck.launcher.data.XboxGamertag.attach(this)
    }

    override fun onDestroy() {
        com.godeck.launcher.data.community.RedditWeb.detach(this)
        com.godeck.launcher.data.XboxGamertag.detach(this)
        super.onDestroy()
    }

    /**
     * While Android is in touch mode, its input pipeline swallows the first D-pad press just
     * to leave touch mode. This root view sees controller keys before that stage and delivers
     * them straight to GoDeck, so the very first press already moves focus.
     */
    private inner class KeyRoot : FrameLayout(this@MainActivity) {
        private val routed = HashSet<Int>()

        override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
            val code = event.keyCode
            val take = when (event.action) {
                KeyEvent.ACTION_DOWN -> isInTouchMode && isControllerKey(event) && !imeVisible()
                KeyEvent.ACTION_UP -> code in routed
                else -> false
            }
            if (!take) return super.dispatchKeyEventPreIme(event)
            if (event.action == KeyEvent.ACTION_DOWN) routed.add(code) else routed.remove(code)
            this@MainActivity.dispatchKeyEvent(event)
            return true
        }

        private fun imeVisible(): Boolean =
            ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }

    private fun isControllerKey(e: KeyEvent): Boolean {
        val code = e.keyCode
        if (code == KeyEvent.KEYCODE_BACK) return false
        if (KeyEvent.isGamepadButton(code)) return true
        if (code in DPAD_KEYS) return true
        val src = e.source
        return src and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            src and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        app.repo.onLauncherResumed()
        app.updater.onResumed()
        app.sync.onResumed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /** Pressing Home while GoDeck is already in front toggles the main menu, like a guide button. */
    private var pendingOpenUpdates = false

    /** From the update notification: straight to Settings › Updates. */
    private fun openUpdates(s: AppState) {
        s.closeOverlays()
        s.settingsJump = "Updates"
        s.navigateRoot(com.godeck.launcher.ui.Screen.Settings)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == com.godeck.launcher.data.UpdateNotifier.ACTION_OPEN_UPDATES) {
            appState?.let { openUpdates(it) }
            return
        }
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            val s = appState ?: return
            if (hasWindowFocus()) s.toggleMenu() else s.closeOverlays()
        }
    }

    /** The first-launch setup is showing (it can be used upright or sideways in either style). */
    private var onboarding = false

    private fun applyOrientation(style: DeviceStyle) {
        requestedOrientation = if (onboarding) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else when (style) {
            DeviceStyle.Handheld -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            DeviceStyle.Phone -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }

    // ---------------------------------------------------------------- controller vs touch

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        appState?.let { if (it.controllerActive) it.controllerActive = false }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.isFromSource(InputDevice.SOURCE_JOYSTICK) || ev.isFromSource(InputDevice.SOURCE_GAMEPAD)) {
            appState?.let { if (!it.controllerActive) it.controllerActive = true }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    /**
     * Handheld: fully immersive. Phone style: only the status bar is hidden (GoDeck draws its own
     * status row). The navigation bar stays live, transparent and drawn over, so an edge swipe goes
     * straight back inside GoDeck instead of first having to reveal the hidden system bars.
     */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (app.settings.value.deviceStyle == DeviceStyle.Phone) {
                hide(WindowInsetsCompat.Type.statusBars())
                show(WindowInsetsCompat.Type.navigationBars())
            } else {
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    private var consumedDown = HashSet<Int>()

    // ---------------------------------------------------------------- physical Back button

    /** Gesture-navigation "back" is injected by System UI as a virtual hard key. */
    private fun isBackButton(e: KeyEvent): Boolean =
        !(e.deviceId == KeyCharacterMap.VIRTUAL_KEYBOARD && e.flags and KeyEvent.FLAG_VIRTUAL_HARD_KEY != 0)

    /** The device's Back button opens quick access; with any panel or popup open, it closes it. */
    private fun onBackButton() {
        val s = appState ?: return
        if (s.overlayOpen && !s.qamOpen) s.back() else s.toggleQam()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val state = appState
        if (state != null && event.action == KeyEvent.ACTION_DOWN && !state.controllerActive && isControllerKey(event)) {
            state.controllerActive = true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK && app.settings.value.backOpensMenus && isBackButton(event) &&
            state?.onboarding != true
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) onBackButton()
            return true
        }
        // A controller press with nothing focused (e.g. right after launch or returning from a
        // game) puts focus back where it was instead of being lost.
        if (state != null && event.action == KeyEvent.ACTION_DOWN && !state.hasFocus &&
            (event.keyCode in DPAD_KEYS || event.keyCode == KeyEvent.KEYCODE_BUTTON_A)
        ) {
            state.focusEpoch++
            consumedDown.add(event.keyCode)
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && (event.keyCode in DPAD_KEYS || event.keyCode == KeyEvent.KEYCODE_BUTTON_A) &&
            consumedDown.remove(event.keyCode)
        ) return true

        when (event.keyCode) {
            // A acts as "confirm": Compose treats DPAD_CENTER as a click on the focused element.
            KeyEvent.KEYCODE_BUTTON_A -> return super.dispatchKeyEvent(
                KeyEvent(
                    event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_DPAD_CENTER,
                    event.repeatCount, event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
                ),
            )
            // B acts as back. Handle on release so a held B doesn't spam.
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> {
                if (event.action == KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed()
                return true
            }
        }
        // First-launch setup: only the D-pad, A and B (above) do anything.
        if (state?.onboarding == true) return super.dispatchKeyEvent(event)
        val btn = keyToBtn(event.keyCode) ?: return super.dispatchKeyEvent(event)
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0) return event.keyCode in consumedDown
                val handled = gamepad.dispatch(btn)
                if (handled) consumedDown.add(event.keyCode)
                handled || super.dispatchKeyEvent(event)
            }
            KeyEvent.ACTION_UP -> {
                if (consumedDown.remove(event.keyCode)) true else super.dispatchKeyEvent(event)
            }
            else -> super.dispatchKeyEvent(event)
        }
    }

    private companion object {
        val DPAD_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
private object AlwaysKeyboard : InputModeManager {
    override val inputMode: InputMode get() = InputMode.Keyboard
    override fun requestInputMode(inputMode: InputMode): Boolean = inputMode == InputMode.Keyboard
}
