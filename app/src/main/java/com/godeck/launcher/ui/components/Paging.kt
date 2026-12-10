package com.godeck.launcher.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val PageEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Big Picture-style paging for a vertically scrolling screen: focusing the lower section scrolls
 * the whole page so that section's header sits just under the top bar, and focusing the top
 * section scrolls back to the top.
 */
@Stable
class PageScroller(val scroll: ScrollState, private val scope: CoroutineScope, private val topInsetPx: Int) {
    /** Content y of the lower section's header, measured by [pageAnchor]. */
    var anchorPx by mutableIntStateOf(0)
    val targetPx: Int get() = (anchorPx - topInsetPx).coerceAtLeast(0)

    private var job: kotlinx.coroutines.Job? = null

    // Focus changes also trigger Compose's own "bring into view" scroll, which would cancel ours.
    // Starting a couple of frames later lets that settle so the page always lands where intended.
    fun toTop() {
        job?.cancel()
        job = scope.launch {
            kotlinx.coroutines.delay(40)
            if (scroll.value != 0) scroll.animateScrollTo(0, tween(420, easing = PageEasing))
        }
    }

    fun toSection() {
        job?.cancel()
        job = scope.launch {
            kotlinx.coroutines.delay(40)
            if (scroll.value < targetPx) scroll.animateScrollTo(targetPx, tween(420, easing = PageEasing))
        }
    }

    /** 0 at the top, 1 once the lower section is paged in (for dimming the hero). */
    val progress: Float get() = if (targetPx == 0) 0f else (scroll.value.toFloat() / targetPx).coerceIn(0f, 1f)
}

@Composable
fun rememberPageScroller(topInset: Dp = 52.dp): PageScroller {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val inset = with(LocalDensity.current) { (topInset + com.godeck.launcher.ui.LocalTopInset.current).roundToPx() }
    return remember(scroll, inset) { PageScroller(scroll, scope, inset) }
}

/** Marks the lower section's header (a direct child of the scrolling column). */
fun Modifier.pageAnchor(p: PageScroller): Modifier =
    onGloballyPositioned { p.anchorPx = it.positionInParent().y.toInt() }

/** Focus anywhere inside this element pages down to the lower section. */
fun Modifier.pageLower(p: PageScroller): Modifier = onFocusChanged { if (it.hasFocus) p.toSection() }

/** Focus anywhere inside this element pages back to the top. */
fun Modifier.pageUpper(p: PageScroller): Modifier = onFocusChanged { if (it.hasFocus) p.toTop() }

/** Height of the window in dp (accounts for GoDeck's pinned density). */
@Composable
fun windowHeight(): Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

/** Dark band behind the top bar that fades in as the page scrolls, so scrolled content doesn't show through. */
@Composable
fun androidx.compose.foundation.layout.BoxScope.PageTopScrim(p: PageScroller) {
    androidx.compose.foundation.layout.Box(
        Modifier
            .align(androidx.compose.ui.Alignment.TopCenter)
            .then(Modifier.fillMaxWidth())
            .height(64.dp + com.godeck.launcher.ui.LocalTopInset.current)
            .graphicsLayer { alpha = (p.scroll.value / 80f).coerceIn(0f, 1f) }
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to com.godeck.launcher.ui.theme.Deck.Bg,
                    0.7f to com.godeck.launcher.ui.theme.Deck.Bg,
                    1f to androidx.compose.ui.graphics.Color.Transparent,
                ),
            ),
    )
}

