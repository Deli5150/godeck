package com.godeck.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.LogoPlacement
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.requestSoon
import com.godeck.launcher.ui.theme.Deck

private const val MoveStep = 0.08f
private const val ScaleStep = 0.1f

/**
 * Live editor for where a game's logo sits on its hero. D-pad moves, L1/R1 resize, Y cycles
 * Steam-style pinned positions, X resets, A saves, B cancels.
 */
@Composable
fun LogoPositionScreen(pkg: String) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val all by app.repo.apps.collectAsState()
    val game = all.firstOrNull { it.packageName == pkg } ?: return

    val saved = game.meta.logoPlacement
    var x by rememberSaveable { mutableStateOf(saved.x) }
    var y by rememberSaveable { mutableStateOf(saved.y) }
    var scale by rememberSaveable { mutableStateOf(saved.scale) }
    var preset by rememberSaveable { mutableIntStateOf(0) }
    val placement = LogoPlacement(x, y, scale)

    fun move(dx: Float, dy: Float) {
        x = (x + dx).coerceIn(-1f, 1f); y = (y + dy).coerceIn(-1f, 1f); preset = -1
    }
    fun resize(d: Float) { scale = (scale + d).coerceIn(0.4f, 1.6f) }
    fun apply(p: LogoPlacement) { x = p.x; y = p.y; scale = p.scale }
    fun save() {
        app.repo.setLogoPlacement(pkg, placement)
        state.toast = "Logo position saved"
        state.pop()
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestSoon() }

    ScreenHints(
        Hint(Glyph.L1, "Smaller"), Hint(Glyph.R1, "Larger"), Hint(Glyph.Y, "Presets"),
        Hint(Glyph.X, "Reset"), Hint(Glyph.A, "Save"), Hint(Glyph.B, "Cancel"),
    )
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1, Btn.L2 -> { resize(-ScaleStep); true }
            Btn.R1, Btn.R2 -> { resize(ScaleStep); true }
            Btn.Y -> {
                preset = (preset + 1) % LogoPlacement.Presets.size
                apply(LogoPlacement.Presets[preset].second)
                state.toast = LogoPlacement.Presets[preset].first
                true
            }
            Btn.X -> { apply(LogoPlacement.Default); preset = 0; true }
            else -> false
        }
    }

    Column(Modifier.fillMaxSize().background(Deck.Bg)) {
        // The real hero, at the size it appears on the game page.
        DetailHero(
            game, placement,
            Modifier
                .focusRequester(focus)
                .onKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (it.key) {
                        Key.DirectionLeft -> { move(-MoveStep, 0f); true }
                        Key.DirectionRight -> { move(MoveStep, 0f); true }
                        Key.DirectionUp -> { move(0f, -MoveStep); true }
                        Key.DirectionDown -> { move(0f, MoveStep); true }
                        Key.DirectionCenter, Key.Enter -> { save(); true }
                        else -> false
                    }
                }
                .focusable()
                .border(1.dp, Deck.Accent.copy(alpha = 0.6f)),
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 27.dp, vertical = 18.dp)) {
            Text("Adjust logo position", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(
                "Move the logo with the D-pad or left stick. L1 and R1 change its size, Y cycles preset " +
                    "positions, X resets. Press A to save or B to cancel.",
                fontSize = 14.sp, color = Deck.TextSoft, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(14.dp))
            // Touch controls for the same actions.
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                DeckButton("◀", onClick = { move(-MoveStep, 0f) })
                DeckButton("▲", onClick = { move(0f, -MoveStep) })
                DeckButton("▼", onClick = { move(0f, MoveStep) })
                DeckButton("▶", onClick = { move(MoveStep, 0f) })
                Spacer(Modifier.width(10.dp))
                DeckButton("Smaller", onClick = { resize(-ScaleStep) })
                DeckButton("Larger", onClick = { resize(ScaleStep) })
                Spacer(Modifier.width(10.dp))
                DeckButton("Reset", onClick = { apply(LogoPlacement.Default) })
                DeckButton("Save", accent = true, onClick = { save() })
            }
        }
    }
}
