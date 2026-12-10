package com.godeck.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Played once per app start (not when returning from a game). */
private var launchPlayed = false

/** dp per logo unit: the logo is drawn in a 100-unit box, sized to match Android's launch screen. */
private const val UNIT_DP = 1.707f

/**
 * GoDeck's launch animation. It picks up from Android's launch screen, which shows only the logo's
 * blue core: the white ring sweeps in from the top, round to the left and under, and stops on the
 * right, completing the logo. Then the logo lifts away into the app.
 */
@Composable
fun LaunchAnimation() {
    var visible by remember { mutableStateOf(!launchPlayed) }
    if (!visible) return
    val sweep = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val zoom = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        launchPlayed = true
        delay(120)
        // From the top (-90°) counter-clockwise through 270° to the right side, settling gently.
        sweep.animateTo(270f, tween(720, easing = CubicBezierEasing(0.45f, 0f, 0.15f, 1f)))
        delay(260)
        launch { zoom.animateTo(1.18f, tween(320, easing = FastOutSlowInEasing)) }
        fade.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
        visible = false
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Deck.Bg)
            // Swallow touches while it plays.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }) {
            val u = UNIT_DP.dp.toPx()
            val c = center
            val ringR = 33 * u
            val stroke = 14 * u
            if (sweep.value > 0f) {
                drawArc(
                    color = Color.White,
                    startAngle = -90f,
                    sweepAngle = -sweep.value,
                    useCenter = false,
                    topLeft = Offset(c.x - ringR, c.y - ringR),
                    size = Size(ringR * 2, ringR * 2),
                    style = Stroke(width = stroke),
                )
            }
            drawCircle(Color(0xFF1A9FFF), radius = 17 * u, center = c)
        }
    }
}
