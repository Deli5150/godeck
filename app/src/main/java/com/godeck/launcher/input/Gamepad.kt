package com.godeck.launcher.input

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** Face/shoulder/system buttons that screens can react to. A and B are handled as select/back. */
enum class Btn { X, Y, L1, R1, L2, R2, Start, Select, Mode }

fun keyToBtn(code: Int): Btn? = when (code) {
    KeyEvent.KEYCODE_BUTTON_X -> Btn.X
    KeyEvent.KEYCODE_BUTTON_Y -> Btn.Y
    KeyEvent.KEYCODE_BUTTON_L1 -> Btn.L1
    KeyEvent.KEYCODE_BUTTON_R1 -> Btn.R1
    KeyEvent.KEYCODE_BUTTON_L2 -> Btn.L2
    KeyEvent.KEYCODE_BUTTON_R2 -> Btn.R2
    KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> Btn.Start
    KeyEvent.KEYCODE_BUTTON_SELECT -> Btn.Select
    KeyEvent.KEYCODE_BUTTON_MODE -> Btn.Mode
    // Keyboard fallbacks so the UI is drivable from a keyboard / emulator too.
    // (No letter keys here: they'd be swallowed while typing in a text field.)
    KeyEvent.KEYCODE_PAGE_UP -> Btn.L1
    KeyEvent.KEYCODE_PAGE_DOWN -> Btn.R1
    KeyEvent.KEYCODE_F1 -> Btn.Mode
    KeyEvent.KEYCODE_F2 -> Btn.Select
    else -> null
}

/**
 * A stack of button handlers. The most recently registered (top-most UI layer) gets the
 * first chance to consume a press; anything unhandled falls through to the layers below.
 */
class GamepadDispatcher {
    private val handlers = ArrayList<Handler>()

    class Handler(var enabled: () -> Boolean, var onButton: (Btn) -> Boolean)

    fun register(h: Handler) { handlers.add(h) }
    fun unregister(h: Handler) { handlers.remove(h) }

    fun dispatch(btn: Btn): Boolean {
        for (h in handlers.asReversed().toList()) {
            if (h.enabled() && h.onButton(btn)) return true
        }
        return false
    }
}

val LocalGamepad = compositionLocalOf { GamepadDispatcher() }

/** Registers [onButton] while this composable is in the composition. Return true to consume. */
@Composable
fun GamepadHandler(enabled: Boolean = true, onButton: (Btn) -> Boolean) {
    val dispatcher = LocalGamepad.current
    val currentOnButton by rememberUpdatedState(onButton)
    val currentEnabled by rememberUpdatedState(enabled)
    DisposableEffect(dispatcher) {
        val h = GamepadDispatcher.Handler({ currentEnabled }, { currentOnButton(it) })
        dispatcher.register(h)
        onDispose { dispatcher.unregister(h) }
    }
}
