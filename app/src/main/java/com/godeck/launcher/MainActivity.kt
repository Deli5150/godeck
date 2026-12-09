package com.godeck.launcher

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        hideSystemBars()
        val compose = ComposeView(this).apply {
            setContent {
                val state = remember { AppState() }.also { appState = it }
                CompositionLocalProvider(
                    LocalGamepad provides gamepad,
                    LocalApp provides app,
                    LocalAppState provides state,
                    // Treat input as controller input even after the screen is touched. Otherwise
                    // Android's "touch mode" makes every clickable unfocusable, and the controller
                    // appears dead until something re-grabs focus.
                    LocalInputModeManager provides AlwaysKeyboard,
                ) {
                    GoDeckTheme { DeckRoot() }
                }
            }
        }
        setContentView(
            KeyRoot().apply { addView(compose, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) },
        )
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
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            val s = appState ?: return
            if (hasWindowFocus()) s.toggleMenu() else s.closeOverlays()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private var consumedDown = HashSet<Int>()

    // ---------------------------------------------------------------- physical Back button

    private val handler = Handler(Looper.getMainLooper())
    private var pendingMenu: Runnable? = null

    /** Gesture-navigation "back" is injected by System UI as a virtual hard key. */
    private fun isBackButton(e: KeyEvent): Boolean =
        !(e.deviceId == KeyCharacterMap.VIRTUAL_KEYBOARD && e.flags and KeyEvent.FLAG_VIRTUAL_HARD_KEY != 0)

    /** Press: main menu. Double-press: quick access. With a panel open, Back closes it. */
    private fun onBackButton() {
        val s = appState ?: return
        val pending = pendingMenu
        if (pending != null) {
            handler.removeCallbacks(pending)
            pendingMenu = null
            if (!s.qamOpen) s.toggleQam()
            return
        }
        if (s.overlayOpen) {
            s.back()
            return
        }
        val r = Runnable { pendingMenu = null; if (!s.overlayOpen) s.toggleMenu() }
        pendingMenu = r
        handler.postDelayed(r, DOUBLE_PRESS_MS)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val state = appState
        if (event.keyCode == KeyEvent.KEYCODE_BACK && app.settings.value.backOpensMenus && isBackButton(event)) {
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
        const val DOUBLE_PRESS_MS = 300L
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
