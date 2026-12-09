package com.godeck.launcher

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
        setContent {
            val state = remember { AppState() }.also { appState = it }
            CompositionLocalProvider(
                LocalGamepad provides gamepad,
                LocalApp provides app,
                LocalAppState provides state,
            ) {
                GoDeckTheme { DeckRoot() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        app.repo.onLauncherResumed()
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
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
}
