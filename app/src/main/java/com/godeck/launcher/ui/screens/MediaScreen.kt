package com.godeck.launcher.ui.screens

import com.godeck.launcher.ui.theme.skinBackdrop
import android.Manifest
import com.godeck.launcher.data.MediaAlbum
import com.godeck.launcher.data.MediaLibrary
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalDeviceUi
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.width
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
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
import com.godeck.launcher.ui.theme.Icon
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
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.ui.requestSoon
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import com.godeck.launcher.ui.components.ViewerAction
import com.godeck.launcher.ui.components.ViewerChrome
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

/** The photos and videos in [album], newest first. */
private fun queryMedia(ctx: Context, album: MediaAlbum): List<MediaItem> {
    val out = ArrayList<MediaItem>()
    val sources = listOf(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI to false,
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI to true,
    )
    val (sel, args) = MediaLibrary.selection(album)
    for ((base, video) in sources) {
        val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DISPLAY_NAME)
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
    val app = LocalApp.current
    val state = LocalAppState.current
    val ui = LocalDeviceUi.current
    val settings by app.settings.state.collectAsState()
    val album = MediaAlbum.from(settings.mediaAlbum, ui.phone)
    var granted by remember { mutableStateOf(hasMediaPermission(ctx)) }
    var reload by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasMediaPermission(ctx); reload++
    }
    // Permission may have been granted in Android's settings while GoDeck was in the background.
    LifecycleResumeEffect(Unit) {
        val now = hasMediaPermission(ctx)
        if (now != granted) { granted = now; reload++ }
        onPauseOrDispose { }
    }
    val items by produceState(emptyList<MediaItem>(), granted, reload, album) {
        value = if (granted) withContext(Dispatchers.IO) { queryMedia(ctx, album) } else emptyList()
    }
    val scope = rememberCoroutineScope()

    fun chooseAlbum() {
        scope.launch {
            val albums = withContext(Dispatchers.IO) { MediaLibrary.albums(ctx) }
            fun pick(a: MediaAlbum) = OptionItem(if (a.key == album.key) "${a.label}  ✓" else a.label) {
                state.closeOverlays()
                app.settings.update { it.copy(mediaAlbum = a.key) }
            }
            state.options = OptionsMenu(
                "Show",
                buildList {
                    add(pick(MediaAlbum.All))
                    add(pick(MediaAlbum.Screenshots))
                    albums.forEachIndexed { i, info ->
                        val item = pick(info.album)
                        add(item.copy(label = "${item.label} (${info.count})", groupStart = i == 0))
                    }
                    add(OptionItem("Cancel", groupStart = true) { state.closeOverlays() })
                },
            )
        }
    }
    fun chooseGallery(then: (String) -> Unit) {
        val apps = MediaLibrary.galleryApps(ctx)
        when (apps.size) {
            0 -> state.toast = "No gallery app found"
            1 -> then(apps[0].pkg)
            else -> state.options = OptionsMenu(
                "Choose your gallery app",
                apps.map { g ->
                    OptionItem(if (g.pkg == settings.galleryApp) "${g.label}  ✓" else g.label) {
                        state.closeOverlays()
                        app.settings.update { it.copy(galleryApp = g.pkg) }
                        then(g.pkg)
                    }
                } + OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
            )
        }
    }
    fun openGallery() {
        val saved = settings.galleryApp
        if (saved.isNotBlank() && MediaLibrary.open(ctx, saved)) return
        chooseGallery { pkg -> if (!MediaLibrary.open(ctx, pkg)) state.toast = "Couldn't open that app" }
    }
    fun mediaMenu() {
        state.options = OptionsMenu(
            "Media",
            listOf(
                OptionItem("Show: ${album.label}…") { chooseAlbum() },
                OptionItem("Open gallery app") { state.closeOverlays(); openGallery() },
                OptionItem("Change gallery app…") { chooseGallery { state.toast = "Gallery app saved" } },
                OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
            ),
        )
    }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val side = if (ui.portrait) 10.dp else 27.dp
    // While the viewer is open it owns focus; don't let the grid grab it back after a popup closes.
    val memory = rememberFocusMemory("media", items.firstOrNull()?.let { "m:${it.uri}" } ?: "grant", enabled = viewing == null)

    if (viewing != null) {
        ScreenHints(Hint(Glyph.Options, "Options"), Hint(Glyph.Y, "Hide UI"), Hint(Glyph.B, "Back"))
    } else {
        ScreenHints(Hint(Glyph.Options, "Album & gallery"), Hint(Glyph.A, "View"), Hint(Glyph.B, "Back"))
        GamepadHandler { btn -> if (btn == Btn.Start) { mediaMenu(); true } else false }
    }

    Box(Modifier.fillMaxSize().skinBackdrop()) {
      Column(Modifier.fillMaxSize().padding(top = com.godeck.launcher.ui.topBarSpace(), bottom = com.godeck.launcher.ui.bottomBarSpace())) {
        // Which album is shown, and a shortcut to the phone's own gallery app.
        if (granted) Row(
            Modifier.fillMaxWidth().padding(start = side, end = side, top = 12.dp).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                DeckButton("${album.label}  ▾", modifier = Modifier.remembered(memory, "album"), onClick = { chooseAlbum() })
            }
            Spacer(Modifier.width(10.dp))
            DeckButton("Open gallery", modifier = Modifier.remembered(memory, "gallery"), onClick = { openGallery() })
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
        when {
            !granted -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    if (ui.phone) "Allow access to your photos and videos" else "Allow access to your screenshots",
                    fontSize = 18.sp, color = Color.White, fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                DeckButton("Allow", accent = true, modifier = Modifier.remembered(memory, "grant"), onClick = {
                    launcher.launch(
                        if (Build.VERSION.SDK_INT >= 34) mediaPermissions() + Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                        else mediaPermissions(),
                    )
                })
            }
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (album == MediaAlbum.Screenshots) "No screenshots yet. They'll show up here once you take some."
                    else "Nothing in ${album.label}.",
                    color = Deck.TextMuted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().focusRestorer().focusGroup(),
                contentPadding = PaddingValues(start = side, end = side, top = 14.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(if (ui.portrait) 6.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (ui.portrait) 6.dp else 12.dp),
            ) {
                items(items, key = { it.uri.toString() }) { m ->
                    val i = items.indexOf(m)
                    Box(
                        Modifier
                            .aspectRatio(if (ui.portrait) 1f else 16f / 9f)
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

        }
      }

        viewing?.let { idx ->
            if (idx > items.lastIndex) {
                // The last item was deleted.
                LaunchedEffect(items.size) { viewing = if (items.isEmpty()) null else items.lastIndex }
            } else {
                Viewer(
                    items, idx,
                    onIndex = { viewing = it },
                    onClose = { viewing = null },
                    onDeleted = { reload++ },
                )
            }
        }
    }
}

@Composable
private fun Thumb(m: MediaItem) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, m.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(m.uri, Size(480, 270), null).asImageBitmap() }.getOrNull()
        }
    }
    bmp?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
}

@Composable
private fun Viewer(items: List<MediaItem>, index: Int, onIndex: (Int) -> Unit, onClose: () -> Unit, onDeleted: () -> Unit) {
    val ctx = LocalContext.current
    val state = LocalAppState.current
    val item = items[index]
    val focus = remember { FocusRequester() }
    // Take focus when opened and back again whenever a popup over the viewer closes.
    LaunchedEffect(state.overlayOpen) { if (!state.overlayOpen) focus.requestSoon() }
    BackHandler { onClose() }

    // A hides everything but the picture; A again brings the UI back.
    var chrome by remember { mutableStateOf(true) }
    LaunchedEffect(chrome) { state.immersive = !chrome }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { state.immersive = false } }

    // Android asks the user before another app's media can be deleted.
    val deleteConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) { state.toast = "Deleted"; onDeleted() }
    }
    fun delete() {
        val uri = item.uri
        if (Build.VERSION.SDK_INT >= 30) {
            val pi = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri))
            deleteConsent.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        } else {
            try {
                ctx.contentResolver.delete(uri, null, null)
                state.toast = "Deleted"; onDeleted()
            } catch (e: android.app.RecoverableSecurityException) {
                deleteConsent.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } catch (e: Exception) {
                state.toast = "Couldn't delete: ${e.message}"
            }
        }
    }
    fun start(intent: Intent) {
        runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { state.toast = "No app can handle this" }
    }
    val mime = if (item.isVideo) "video/*" else "image/*"
    fun share() = start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, item.uri), "Share"))
    fun openWith() = start(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, mime), "Open with"))
    fun openInGallery() {
        val app = ctx.applicationContext as com.godeck.launcher.GoDeckApp
        val pkg = app.settings.value.galleryApp.ifBlank { null } ?: MediaLibrary.galleryApps(ctx).singleOrNull()?.pkg
        // No single gallery chosen yet: let Android ask.
        if (pkg == null) openWith() else start(Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, mime).setPackage(pkg))
    }
    fun setWallpaper() = start(
        Intent.createChooser(Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(item.uri, mime).putExtra("mimeType", mime), "Set as"),
    )
    fun details() {
        val date = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(item.date * 1000))
        state.toast = "${item.name} · $date"
    }
    fun confirmDelete() {
        state.options = OptionsMenu(
            "Delete this ${if (item.isVideo) "video" else "picture"}?",
            listOf(
                OptionItem("Delete") { state.closeOverlays(); delete() },
                OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
            ),
        )
    }
    // Everything you can do with this picture: shown as buttons on screen, and in the Start menu.
    val actions = buildList {
        add(ViewerAction(Icons.Default.Share, "Share") { share() })
        add(ViewerAction(Icons.Default.PhotoLibrary, "Open in gallery") { openInGallery() })
        add(ViewerAction(Icons.AutoMirrored.Filled.OpenInNew, "Open with…") { openWith() })
        if (!item.isVideo) add(ViewerAction(Icons.Default.Wallpaper, "Set as wallpaper") { setWallpaper() })
        add(ViewerAction(Icons.Default.Info, "Details") { details() })
        add(ViewerAction(Icons.Default.Delete, "Delete") { confirmDelete() })
    }
    fun openOptions() {
        state.options = OptionsMenu(
            item.name.ifBlank { "Picture" },
            actions.mapIndexed { i, a ->
                OptionItem(a.label, groupStart = a.label == "Delete") {
                    if (a.label == "Delete") a.onClick() else { state.closeOverlays(); a.onClick() }
                }
            } + OptionItem("Cancel", groupStart = true) { state.closeOverlays() },
        )
    }
    // While open, the viewer has the whole screen (no top bar or dock).
    androidx.compose.runtime.DisposableEffect(Unit) { state.viewerOpen = true; onDispose { state.viewerOpen = false } }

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
                    Key.DirectionCenter, Key.Enter -> true
                    Key.DirectionUp, Key.DirectionDown -> true
                    else -> false
                }
            }
            .focusable()
            // Tapping the picture toggles the UI too.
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
        AsyncImage(model = item.uri, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        // Phone style: Back and every action as on-screen buttons. Handheld: counter and a ⋮ menu.
        if (chrome && LocalDeviceUi.current.phone) {
            val date = java.text.DateFormat.getDateInstance().format(java.util.Date(item.date * 1000))
            ViewerChrome(
                title = item.name.ifBlank { "Picture" },
                subtitle = "$date · ${index + 1} / ${items.size}",
                actions = actions,
                onBack = onClose,
            )
        } else if (chrome) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 52.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text("${index + 1} / ${items.size}", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 52.dp, end = 20.dp)
                    .size(44.dp)
                    .background(Color.Black.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape)
                    .clickable { openOptions() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.MoreVert, "Options", tint = Color.White)
            }
        }
    }
}
