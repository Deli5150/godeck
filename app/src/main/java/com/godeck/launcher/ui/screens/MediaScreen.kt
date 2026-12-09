package com.godeck.launcher.ui.screens

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.rememberFocusMemory
import com.godeck.launcher.ui.remembered
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class MediaItem(val uri: Uri, val isVideo: Boolean, val date: Long, val name: String)

private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

private fun hasMediaPermission(ctx: Context): Boolean = mediaPermissions().any {
    ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
} || (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(
    ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
) == PackageManager.PERMISSION_GRANTED)

/** Screenshots and screen recordings, newest first. */
private fun queryMedia(ctx: Context): List<MediaItem> {
    val out = ArrayList<MediaItem>()
    val sources = listOf(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false,
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true,
    )
    for ((base, video) in sources) {
        val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DISPLAY_NAME)
        val sel = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("%Screenshots%", "%Screen record%")
        runCatching {
            ctx.contentResolver.query(base, proj, sel, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    out += MediaItem(
                        ContentUris.withAppendedId(base, c.getLong(0)), video, c.getLong(1), c.getString(2) ?: "",
                    )
                }
            }
        }
    }
    return out.sortedByDescending { it.date }
}

@Composable
fun MediaScreen() {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasMediaPermission(ctx)) }
    var reload by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasMediaPermission(ctx); reload++
    }
    val items by produceState(emptyList<MediaItem>(), granted, reload) {
        value = if (granted) withContext(Dispatchers.IO) { queryMedia(ctx) } else emptyList()
    }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val memory = rememberFocusMemory("media", items.firstOrNull()?.let { "m:${it.uri}" } ?: "grant")

    ScreenHints(Hint(Glyph.A, "View"), Hint(Glyph.B, "Back"))

    Box(Modifier.fillMaxSize().background(Deck.Bg)) {
        when {
            !granted -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Allow access to your screenshots", fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                DeckButton("Allow", accent = true, modifier = Modifier.remembered(memory, "grant"), onClick = {
                    launcher.launch(
                        if (Build.VERSION.SDK_INT >= 34) mediaPermissions() + Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                        else mediaPermissions(),
                    )
                })
            }
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No screenshots yet. They'll show up here once you take some.", color = Deck.TextMuted, fontSize = 15.sp)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = 27.dp, end = 27.dp, top = 57.dp, bottom = 60.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.uri.toString() }) { m ->
                    val i = items.indexOf(m)
                    Box(
                        Modifier
                            .aspectRatio(16f / 9f)
                            .remembered(memory, "m:${m.uri}")
                            .deckFocus(RoundedCornerShape(2.dp), scaleOnFocus = 1.02f) {
                                if (m.isVideo) {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, "video/*")
                                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                } else viewing = i
                            }
                            .clip(RoundedCornerShape(2.dp))
                            .background(Deck.PanelRaised),
                    ) {
                        Thumb(m)
                        if (m.isVideo) {
                            Icon(
                                Icons.Default.PlayCircle, null, tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.align(Alignment.Center).size(48.dp),
                            )
                        }
                    }
                }
            }
        }

        viewing?.let { idx -> Viewer(items, idx, onIndex = { viewing = it }, onClose = { viewing = null }) }
    }
}

@Composable
private fun Thumb(m: MediaItem) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, m.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(m.uri, Size(640, 360), null).asImageBitmap() }.getOrNull()
        }
    }
    bmp?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
}

@Composable
private fun Viewer(items: List<MediaItem>, index: Int, onIndex: (Int) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler { onClose() }
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1 -> { onIndex((index - 1).coerceAtLeast(0)); true }
            Btn.R1 -> { onIndex((index + 1).coerceAtMost(items.lastIndex)); true }
            else -> false
        }
    }
    val images = items
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.key) {
                    Key.DirectionLeft -> { onIndex((index - 1).coerceAtLeast(0)); true }
                    Key.DirectionRight -> { onIndex((index + 1).coerceAtMost(images.lastIndex)); true }
                    Key.DirectionUp, Key.DirectionDown -> true
                    else -> false
                }
            }
            .focusable(),
    ) {
        AsyncImage(model = images[index].uri, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 52.dp).fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Text("${index + 1} / ${images.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
    }
}
