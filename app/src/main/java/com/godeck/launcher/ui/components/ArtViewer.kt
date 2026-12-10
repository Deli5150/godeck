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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
 * D-pad pages, A hides/shows the UI, Start opens actions (save, use as background, share…).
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
    fun openOptions() {
        val what = when (item.kind) { ArtKind.Image -> "image"; ArtKind.Gif -> "GIF"; ArtKind.Video -> "video" }
        state.options = OptionsMenu(
            item.title.take(60).ifBlank { item.source },
            buildList {
                add(OptionItem("Save $what to gallery") { state.closeOverlays(); save() })
                if (item.kind == ArtKind.Image) add(OptionItem("Use as game background") {
                    state.closeOverlays()
                    app.repo.setArt(pkg, ArtType.Hero, item.url)
                    state.toast = "Background updated"
                })
                add(OptionItem("Share…") {
                    state.closeOverlays()
                    start(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, item.permalink ?: item.url),
                            "Share",
                        ),
                    )
                })
                item.permalink?.let { link ->
                    add(OptionItem("Open original post") { state.closeOverlays(); start(Intent(Intent.ACTION_VIEW, Uri.parse(link))) })
                }
                add(OptionItem("Details") {
                    state.closeOverlays()
                    state.toast = listOfNotNull(item.author?.let { "By $it" }, item.source).joinToString(" · ")
                })
                add(OptionItem("Cancel", groupStart = true) { state.closeOverlays() })
            },
        )
    }

    GamepadHandler { btn -> if (btn == Btn.Start) { openOptions(); true } else false }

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
                    Key.DirectionCenter, Key.Enter -> { chrome = !chrome; true }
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
            .pointerInput(Unit) { detectTapGestures { chrome = !chrome } },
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
                // Show the small preview instantly, then the full-size image over it.
                AsyncImage(model = com.godeck.launcher.ui.screens.staticImage(item.thumbUrl), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                AsyncImage(
                    model = item.url, contentDescription = item.title, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { loading = false }, onError = { loading = false },
                )
                if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = Color.White, strokeWidth = 2.dp)
            }
        }
        if (chrome) {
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
