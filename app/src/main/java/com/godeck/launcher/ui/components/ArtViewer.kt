package com.godeck.launcher.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.godeck.launcher.data.ArtType
import com.godeck.launcher.data.community.ArtItem
import com.godeck.launcher.data.community.ArtKind
import com.godeck.launcher.data.community.MediaSaver
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.requestSoon
import kotlinx.coroutines.launch

/**
 * Full-screen viewer for community artwork, with the same controls as the Media viewer:
 * D-pad pages, Y hides/shows the UI, Start opens actions (save, use as background, share…).
 */
@Composable
fun ArtViewer(items: List<ArtItem>, index: Int, pkg: String, onIndex: (Int) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = rememberCoroutineScope()
    val item = items[index]

    val focus = remember { FocusRequester() }
    LaunchedEffect(state.overlayOpen) { if (!state.overlayOpen) focus.requestSoon() }
    BackHandler { onClose() }

    var chrome by remember { mutableStateOf(true) }
    var fullFailed by remember { mutableStateOf(false) }
    val retryFull = remember { arrayOf<() -> Unit>({}) }
    LaunchedEffect(index) { fullFailed = false }
    fun tap() { if (fullFailed) retryFull[0]() else chrome = !chrome }
    LaunchedEffect(chrome) { state.immersive = !chrome }
    DisposableEffect(Unit) { onDispose { state.immersive = false } }

    fun start(intent: Intent) {
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { state.toast = "No app can open this" }
    }
    fun save() {
        state.toast = "Saving…"
        scope.launch {
            MediaSaver.save(ctx, item)
                .onSuccess { state.toast = "Saved to your gallery (GoDeck album)" }
                .onFailure { state.toast = "Couldn't save: ${it.message}" }
        }
    }
    fun useAsBackground() {
        app.repo.setArt(pkg, ArtType.Hero, item.url)
        state.toast = "Background updated"
    }
    fun share() = start(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.permalink ?: item.url),
            "Share",
        ),
    )
    fun details() {
        state.toast = listOfNotNull(item.author?.let { "By $it" }, item.source).joinToString(" · ")
    }
    // Everything you can do with this picture: shown as buttons on screen, and in the Start menu.
    val what = when (item.kind) { ArtKind.Image -> "image"; ArtKind.Gif -> "GIF"; ArtKind.Video -> "video" }
    val actions = buildList {
        add(ViewerAction(Icons.Default.Download, "Save") { save() })
        if (item.kind == ArtKind.Image) add(ViewerAction(Icons.Default.Wallpaper, "Use as background") { useAsBackground() })
        add(ViewerAction(Icons.Default.Share, "Share") { share() })
        item.permalink?.let { link ->
            add(ViewerAction(Icons.AutoMirrored.Filled.OpenInNew, "Original post") { start(Intent(Intent.ACTION_VIEW, Uri.parse(link))) })
        }
        add(ViewerAction(Icons.Default.Info, "Details") { details() })
    }
    fun openOptions() {
        state.options = OptionsMenu(
            item.title.take(60).ifBlank { item.source },
            actions.map { a ->
                OptionItem(if (a.label == "Save") "Save $what to gallery" else a.label) { state.closeOverlays(); a.onClick() }
            } + OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
        )
    }
    // While open, the viewer has the whole screen (no top bar or dock).
    DisposableEffect(Unit) { state.viewerOpen = true; onDispose { state.viewerOpen = false } }

    GamepadHandler { btn ->
        when (btn) {
            Btn.Start -> { openOptions(); true }
            Btn.Y -> { chrome = !chrome; true }
            else -> false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.key) {
                    Key.DirectionLeft -> { onIndex((index - 1).coerceAtLeast(0)); true }
                    Key.DirectionRight -> { onIndex((index + 1).coerceAtMost(items.lastIndex)); true }
                    Key.DirectionCenter, Key.Enter -> { if (fullFailed) retryFull[0](); true }
                    Key.DirectionUp, Key.DirectionDown -> true
                    else -> false
                }
            }
            .focusable()
            // Touch: swipe left/right for the next/previous picture, tap to hide/show the UI.
            .pointerInput(index, items.size) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        if (total < -60.dp.toPx()) onIndex((index + 1).coerceAtMost(items.lastIndex))
                        else if (total > 60.dp.toPx()) onIndex((index - 1).coerceAtLeast(0))
                    },
                ) { change, dx -> change.consume(); total += dx }
            }
            .pointerInput(Unit) { detectTapGestures { tap() } },
    ) {
        when (item.kind) {
            ArtKind.Video -> AndroidView(
                factory = { c ->
                    VideoView(c).apply {
                        setOnPreparedListener { mp -> mp.isLooping = true; start() }
                    }
                },
                update = { v -> if (v.tag != item.url) { v.tag = item.url; v.setVideoURI(Uri.parse(item.url)) } },
                modifier = Modifier.align(Alignment.Center).fillMaxSize(),
            )
            else -> {
                var loading by remember(item.url) { mutableStateOf(true) }
                var failed by remember(item.url) { mutableStateOf(false) }
                var attempt by remember(item.url) { mutableStateOf(0) }
                retryFull[0] = { failed = false; loading = true; attempt++ }
                androidx.compose.runtime.SideEffect { fullFailed = failed && !loading }
                // Show the small preview instantly, then the full-size image over it.
                AsyncImage(model = com.godeck.launcher.ui.screens.staticImage(item.thumbUrl), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                val request = remember(item.url, attempt) {
                    coil3.request.ImageRequest.Builder(ctx).data(item.url)
                        .apply { if (attempt > 0) diskCachePolicy(coil3.request.CachePolicy.WRITE_ONLY) }
                        .build()
                }
                AsyncImage(
                    model = request, contentDescription = item.title, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { loading = false; failed = false },
                    onError = { failed = true },
                )
                // Retry a few times by itself; after that, A or a tap retries.
                LaunchedEffect(failed, attempt) {
                    if (!failed) return@LaunchedEffect
                    if (attempt < 3) {
                        kotlinx.coroutines.delay(600L * (attempt + 1))
                        failed = false; attempt++
                    } else loading = false
                }
                if (failed && !loading) {
                    Text(
                        if (com.godeck.launcher.ui.LocalDeviceUi.current.touch) "Couldn't load the full image · tap to retry"
                        else "Couldn't load the full image · press A or tap to retry",
                        color = Color.White, fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = Color.White, strokeWidth = 2.dp)
            }
        }
        // Phone style: Back and every action as on-screen buttons. Handheld: details and a ⋮ menu.
        if (chrome && com.godeck.launcher.ui.LocalDeviceUi.current.phone) ViewerChrome(
            title = item.title.ifBlank { item.source },
            subtitle = listOfNotNull(item.author, item.source, "${index + 1} / ${items.size}").joinToString(" · "),
            actions = actions,
            onBack = onClose,
        ) else if (chrome) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 50.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(item.title, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(item.author, item.source, "${index + 1} / ${items.size}").joinToString(" · "),
                    color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                )
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 52.dp, end = 20.dp)
                    .size(44.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .clickable { openOptions() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.MoreVert, "Options", tint = Color.White) }
        }
    }
}
