package com.godeck.launcher.ui.screens

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import coil3.network.httpHeaders
import com.godeck.launcher.data.Game
import com.godeck.launcher.data.community.ArtItem
import com.godeck.launcher.data.community.ArtKind
import com.godeck.launcher.data.community.ArtSource
import com.godeck.launcher.data.community.GameExtras
import com.godeck.launcher.data.community.GameExtrasRepository
import com.godeck.launcher.data.community.HttpError
import com.godeck.launcher.data.community.PlayStore
import com.godeck.launcher.data.community.Reddit
import com.godeck.launcher.data.community.SteamCommunity
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.Screen
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.CapsuleArt
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.formatPlayTime
import com.godeck.launcher.ui.formatSize
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A request that decodes only the first frame. Community "thumbnails" are often multi-megabyte
 * GIFs (Steam doesn't resize animated artwork); animating a grid of them would stall everything.
 */
@Composable
fun staticImage(url: String, attempt: Int = 0): coil3.request.ImageRequest {
    val ctx = LocalContext.current
    return remember(url, attempt) {
        coil3.request.ImageRequest.Builder(ctx).data(url)
            .decoderFactory(coil3.decode.BitmapFactoryDecoder.Factory())
            .memoryCacheKey("static:$url")
            .apply {
                // Steam can't shrink animated artwork, so a "thumbnail" may be an 8 MB GIF. Its
                // first frame sits at the start of the file: fetch only the first 512 KB.
                if ("steamusercontent.com" in url) {
                    httpHeaders(coil3.network.NetworkHeaders.Builder().set("Range", "bytes=0-524287").build())
                    diskCacheKey("partial:$url")
                }
                // A retry skips a cached copy that may be what failed to decode.
                if (attempt > 0) diskCachePolicy(coil3.request.CachePolicy.WRITE_ONLY)
            }
            .build()
    }
}

/** Artwork whose image no longer exists (deleted Reddit posts still listed by the archive). */
object DeadArt { val ids = mutableStateMapOf<String, Boolean>() }

/**
 * One artwork tile's picture, loaded with retries: a failed load tries again by itself a few
 * times (falling back to the full-size image when the small preview is broken). After that the
 * tile shows a retry icon, and selecting it keeps retrying until the picture loads. A picture
 * that's gone for good (HTTP 404/410) is dropped from the grid.
 */
@Composable
private fun ArtTileImage(item: ArtItem, retry: Int, onFailedChange: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var image by remember(item.id) { mutableStateOf<coil3.Image?>(null) }
    LaunchedEffect(item.id, retry) {
        if (image != null) return@LaunchedEffect
        val loader = coil3.SingletonImageLoader.get(ctx)
        onFailedChange(false)
        var attempt = 0
        while (true) {
            val useFull = attempt % 3 == 2 && item.kind == ArtKind.Image && item.url != item.thumbUrl
            val url = if (useFull) item.url else item.thumbUrl
            val req = coil3.request.ImageRequest.Builder(ctx).data(url)
                .decoderFactory(coil3.decode.BitmapFactoryDecoder.Factory())
                .memoryCacheKey("static:$url")
                .size(640, 400)
                .apply {
                    if ("steamusercontent.com" in url) {
                        httpHeaders(coil3.network.NetworkHeaders.Builder().set("Range", "bytes=0-524287").build())
                        diskCacheKey("partial:$url")
                    }
                    if (attempt > 0) diskCachePolicy(coil3.request.CachePolicy.WRITE_ONLY)
                }
                .build()
            when (val r = loader.execute(req)) {
                is coil3.request.SuccessResult -> { image = r.image; onFailedChange(false); return@LaunchedEffect }
                is coil3.request.ErrorResult -> {
                    val code = (r.throwable as? coil3.network.HttpException)?.response?.code
                    // Gone for good (and the full-size copy too, for Reddit): hide the tile.
                    if ((code == 404 || code == 410) && (useFull || item.url == item.thumbUrl || item.kind != ArtKind.Image || "redd.it" in url)) {
                        DeadArt.ids[item.id] = true
                        return@LaunchedEffect
                    }
                }
            }
            attempt++
            if (attempt >= 3 && retry == 0) { onFailedChange(true); return@LaunchedEffect }
            kotlinx.coroutines.delay((400L * attempt).coerceAtMost(3000L))
        }
    }
    image?.let { img ->
        val painter = remember(img) { img.asPainter(ctx) }
        androidx.compose.foundation.Image(painter, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** "10,000,000,000+" → "10B+". */
private fun compactInstalls(s: String): String {
    val n = s.filter { it.isDigit() }.toLongOrNull() ?: return s
    val plus = if (s.trim().endsWith("+")) "+" else ""
    return when {
        n >= 1_000_000_000 -> "${n / 1_000_000_000}B$plus"
        n >= 1_000_000 -> "${n / 1_000_000}M$plus"
        n >= 1_000 -> "${n / 1_000}K$plus"
        else -> s
    }
}

// ====================================================================== Game Info

@Composable
fun GameInfoTab(game: Game, extras: GameExtras, loading: Boolean) {
    val ctx = LocalContext.current
    val play = extras.play
    val date = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    fun open(url: String) = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    val portrait = LocalDeviceUi.current.portrait
    val blurb = play?.description?.ifBlank { null } ?: play?.summary
    val blurbText = blurb ?: if (loading) "Loading store details…" else if (extras.playMissing) "This app isn't listed on Google Play." else "No description available."
    val features: @Composable () -> Unit = {
        play?.genre?.let { Feature(Icons.Default.Category, it) }
        play?.score?.let { Feature(Icons.Default.Star, "%.1f ★ on Google Play".format(it)) }
        play?.installs?.let { Feature(Icons.Default.Download, "${compactInstalls(it)} downloads") }
        play?.contentRating?.let { Feature(Icons.Default.Shield, "Rated $it") }
        play?.inAppPurchases?.let { Feature(Icons.Default.ShoppingCart, "In-app purchases") }
        if (play?.containsAds == true) Feature(Icons.Default.Campaign, "Contains ads")
    }
    if (portrait) {
        // Phone held upright: cover and facts side by side, then the description and features full width.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(110.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { CapsuleArt(game) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(game.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Deck.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Stacked("Developer", play?.developer?.ifBlank { null })
                Stacked("Release date", play?.released)
                Stacked("Last updated", play?.updatedEpochSec?.takeIf { it > 0 }?.let { date.format(Date(it * 1000)) })
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            blurbText, fontSize = 15.sp, lineHeight = 21.sp, color = if (blurb != null) Deck.Text else Deck.TextMuted,
            maxLines = 8, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { features() }
    } else Row(Modifier.fillMaxWidth()) {
        Box(Modifier.width(136.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(2.dp))) { CapsuleArt(game) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                blurbText, fontSize = 15.sp, lineHeight = 21.sp, color = if (blurb != null) Deck.Text else Deck.TextMuted,
                maxLines = 7, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(12.dp))
            Labeled("Developer", play?.developer?.ifBlank { null })
            Labeled("Release Date", play?.released)
            Labeled("Last Updated", play?.updatedEpochSec?.takeIf { it > 0 }?.let { date.format(Date(it * 1000)) })
        }
        Spacer(Modifier.width(18.dp))
        // Feature list (right column), like Big Picture's.
        Column(Modifier.width(210.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { features() }
    }

    // ---------------------------------------------------------------- install status panel
    Spacer(Modifier.height(16.dp))
    val installed = game.versionName
    val latest = play?.version
    val upToDate = latest == null || installed == null || latest == installed || latest.startsWith("Varies")
    val statusAction = {
        if (upToDate) runCatching {
            ctx.startActivity(
                Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${game.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } else open("market://details?id=${game.packageName}")
    }
    val status: @Composable () -> Unit = {
        Icon(
            if (upToDate) Icons.Default.CheckCircle else Icons.Default.SystemUpdate, null,
            tint = if (upToDate) Deck.Accent else Color(0xFFFFC83D), modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (upToDate) "UP TO DATE" else "UPDATE AVAILABLE ($latest)",
            fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    if (portrait) Row(
        Modifier.fillMaxWidth().background(Deck.PanelRaised.copy(alpha = 0.7f), RoundedCornerShape(2.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Version ${installed ?: "—"}", fontSize = 16.sp, color = Deck.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { status() }
        }
        Spacer(Modifier.width(10.dp))
        LinkButton(if (upToDate) "Details" else "Update", small = true) { statusAction() }
    } else Row(
        Modifier.fillMaxWidth().background(Deck.PanelRaised.copy(alpha = 0.7f), RoundedCornerShape(2.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Version ${installed ?: "—"}", fontSize = 17.sp, color = Deck.Text)
        Spacer(Modifier.width(12.dp))
        status()
        Spacer(Modifier.width(14.dp))
        LinkButton(if (upToDate) "Details" else "Update", small = true) { statusAction() }
    }
    Text(
        if (portrait) "${game.packageName}\n${formatSize(game.sizeBytes)} on disk · Installed ${date.format(Date(game.installTime))}"
        else "${game.packageName} · ${formatSize(game.sizeBytes)} on disk · Installed ${date.format(Date(game.installTime))}",
        fontSize = 13.sp, color = Deck.TextMuted, modifier = Modifier.padding(top = 8.dp, start = 2.dp),
    )

    // ---------------------------------------------------------------- links
    Spacer(Modifier.height(18.dp))
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LinkButton("Store Page") { open(PlayStore.pageUrl(game.packageName)) }
        extras.subreddit?.let { sub -> LinkButton("r/$sub") { open(Reddit.subredditUrl(sub)) } }
        extras.steamAppId?.let { id -> LinkButton("Steam Community") { open(SteamCommunity.hubUrl(id)) } }
        play?.website?.let { url -> LinkButton("Website") { open(url) } }
        play?.email?.let { mail ->
            LinkButton("Support") {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mail")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }
    if (play != null) {
        Text(
            "Store details from Google Play.", fontSize = 11.sp, color = Deck.TextDim,
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

/** Label above its value (narrow screens). */
@Composable
private fun Stacked(label: String, value: String?) {
    if (value == null) return
    Column {
        Text(label.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, color = Deck.TextMuted)
        Text(value, fontSize = 14.sp, color = Deck.TextSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Labeled(label: String, value: String?) {
    if (value == null) return
    Row(Modifier.padding(vertical = 1.dp)) {
        Text("$label: ", fontSize = 14.sp, color = Deck.TextMuted)
        Text(value, fontSize = 14.sp, color = Deck.TextSoft)
    }
}

@Composable
private fun Feature(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Deck.TextMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 14.sp, color = Deck.TextSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LinkButton(label: String, small: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Box(
        modifier
            .height(if (small) 34.dp else 44.dp)
            .background(if (focused) Deck.FocusFill else Deck.IconButton, RoundedCornerShape(2.dp))
            .deckFocus(RoundedCornerShape(2.dp), ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = if (small) 14.sp else 16.sp, color = if (focused) Deck.OnFocusFill else Deck.Text)
    }
}

// ====================================================================== Activity

@Composable
fun GameActivityTab(game: Game, extras: GameExtras, loading: Boolean) {
    val date = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    Text("Updates", fontSize = 17.sp, color = Deck.Text, modifier = Modifier.padding(bottom = 10.dp))
    when {
        extras.updates.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.focusGroup()) {
            extras.updates.forEachIndexed { i, u ->
                // Focusable so the controller can step through long notes and the page follows.
                val (src, focused) = rememberFocusState()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(if (focused) Deck.Hover else Deck.PanelRaised, RoundedCornerShape(2.dp))
                        .deckFocus(RoundedCornerShape(2.dp), ring = false, interactionSource = src) {}
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Version ${u.version}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                        if (i == 0) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "LATEST", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color.White,
                                modifier = Modifier.background(Deck.Accent, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (u.dateEpochSec > 0) Text(date.format(Date(u.dateEpochSec * 1000)), fontSize = 13.sp, color = Deck.TextMuted)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(u.notes, fontSize = 14.sp, lineHeight = 20.sp, color = Deck.TextSoft)
                }
            }
            Text(
                "GoDeck keeps the notes for every version it sees on Google Play, so this history grows as the game updates.",
                fontSize = 11.sp, color = Deck.TextDim,
            )
        }
        loading -> Text("Loading update notes…", fontSize = 15.sp, color = Deck.TextMuted, fontStyle = FontStyle.Italic)
        extras.playMissing -> Text("This app isn't on Google Play, so there are no update notes.", fontSize = 15.sp, color = Deck.TextMuted)
        else -> Text("No update notes yet.", fontSize = 15.sp, color = Deck.TextMuted)
    }

    // Play sessions tracked by GoDeck.
    val sessions = game.meta.sessions.sortedByDescending { it.start }
    Spacer(Modifier.height(22.dp))
    Text("Your sessions", fontSize = 17.sp, color = Deck.Text, modifier = Modifier.padding(bottom = 10.dp))
    if (sessions.isEmpty()) {
        Text("Play sessions launched from GoDeck will appear here.", fontSize = 14.sp, color = Deck.TextMuted, fontStyle = FontStyle.Italic)
    } else {
        val fmt = remember { SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()) }
        Column(Modifier.fillMaxWidth().background(Deck.PanelRaised, RoundedCornerShape(2.dp))) {
            sessions.take(10).forEach { s ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(fmt.format(Date(s.start)), fontSize = 14.sp, color = Deck.TextSoft, modifier = Modifier.weight(1f))
                    Text(formatPlayTime(s.durationMs), fontSize = 14.sp, color = Deck.TextMuted)
                }
            }
        }
    }
}

// ====================================================================== Community artwork

/** Loaded artwork for one game, per source, kept while the game page is open. */
@Stable
class ArtFeed(private val repo: GameExtrasRepository, private val scope: CoroutineScope) {
    val items = mutableStateMapOf<String, List<ArtItem>>()
    private val cursors = HashMap<String, String?>()
    val errors = mutableStateMapOf<String, String>()
    var loading by mutableStateOf(false)
        private set
    /** A subreddit Reddit wants a human check for before its site can be read. */
    var verifySub by mutableStateOf<String?>(null)
    private var loadedFor: List<ArtSource>? = null

    /** Loads everything again (after the user passed Reddit's check). */
    fun reload() {
        val s = loadedFor ?: return
        loadedFor = null; verifySub = null
        com.godeck.launcher.data.community.RedditWeb.retryReddit()
        ensure(s)
    }

    fun key(s: ArtSource) = "${s.type}:${s.value}:${s.flair}"

    fun ensure(sources: List<ArtSource>) {
        if (sources == loadedFor) return
        loadedFor = sources
        items.clear(); cursors.clear(); errors.clear(); moreFailed = false
        fetch(sources, first = true)
    }

    fun hasMore(sources: List<ArtSource>) = sources.any { cursors[key(it)] != null }

    /** The last automatic "next batch" failed: offer a Load more button instead. */
    var moreFailed by mutableStateOf(false)
        private set

    fun more(sources: List<ArtSource>) = fetch(sources.filter { cursors[key(it)] != null }, first = false)

    private fun fetch(sources: List<ArtSource>, first: Boolean) {
        if (sources.isEmpty() || loading) return
        loading = true
        scope.launch {
            sources.map { s ->
                async {
                    val k = key(s)
                    runCatching { repo.loadArt(s, if (first) null else cursors[k]) }
                        .onSuccess { page ->
                            items[k] = (items[k].orEmpty() + page.items).distinctBy { it.id }
                            cursors[k] = page.next
                            errors.remove(k)
                            if (!first) moreFailed = false
                        }
                        .onFailure { e ->
                            // A later batch that failed can be tried again (with Load more).
                            if (!first) { moreFailed = true; return@onFailure }
                            cursors[k] = null
                            errors[k] = when {
                                e is com.godeck.launcher.data.community.RedditCaptchaException -> {
                                    verifySub = s.value.removePrefix("r/").trim()
                                    "couldn't be loaded: the source asked GoDeck to verify"
                                }
                                // Reddit answers blocked anonymous requests with 403/404/429 alike.
                                s.type == com.godeck.launcher.data.community.SourceType.Subreddit -> {
                                    verifySub = s.value.removePrefix("r/").trim()
                                    "couldn't be loaded right now"
                                }
                                e is HttpError && (e.code == 403 || e.code == 429) -> "blocked GoDeck's request (${e.code})"
                                e is HttpError && e.code == 404 -> "wasn't found"
                                else -> "couldn't be loaded"
                            }
                        }
                }
            }.awaitAll()
            loading = false
        }
    }

    /** Items for [selected] sources, interleaved so no single source dominates the top. */
    fun visible(selected: List<ArtSource>): List<ArtItem> {
        val lists = selected.map { items[key(it)].orEmpty() }
        val out = ArrayList<ArtItem>()
        var i = 0
        while (lists.any { i < it.size }) { lists.forEach { l -> if (i < l.size) out += l[i] }; i++ }
        return out.distinctBy { it.id }.filter { it.id !in DeadArt.ids }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityArtTab(
    pkg: String,
    extras: GameExtras,
    loadingExtras: Boolean,
    feed: ArtFeed,
    tileModifier: (ArtItem) -> Modifier = { Modifier },
    topFocus: androidx.compose.ui.focus.FocusRequester? = null,
    onOpen: (List<ArtItem>, Int) -> Unit,
) {
    val state = LocalAppState.current
    val sources = extras.sources.orEmpty().filter { it.enabled }
    var filter by remember(pkg) { mutableStateOf<String?>(null) }
    val selected = sources.filter { filter == null || feed.key(it) == filter }
    LaunchedEffect(sources) { feed.ensure(sources) }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Text("Community Artwork", fontSize = 17.sp, color = Deck.Text)
        Spacer(Modifier.weight(1f))
        // Sources settings.
        val (src, focused) = rememberFocusState()
        Row(
            Modifier
                .background(if (focused) Deck.FocusFill else Deck.IconButton, RoundedCornerShape(2.dp))
                .deckFocus(RoundedCornerShape(2.dp), ring = false, interactionSource = src) { state.push(Screen.ArtSources(pkg)) }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Settings, null, tint = if (focused) Deck.OnFocusFill else Deck.Text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Sources", fontSize = 14.sp, color = if (focused) Deck.OnFocusFill else Deck.Text)
        }
    }

    if (sources.isEmpty()) {
        Text(
            if (loadingExtras || extras.sources == null) "Finding this game's subreddit and Steam community…"
            else "No artwork sources. Press Sources to add a subreddit, a Steam app or any web page.",
            fontSize = 15.sp, color = Deck.TextMuted,
        )
        return
    }

    // Source filter chips: all sources, or just one. Y on a source chip edits or removes it.
    val app = LocalApp.current
    var chipSource by remember(pkg) { mutableStateOf<ArtSource?>(null) }
    var chipsFocused by remember(pkg) { mutableStateOf(false) }
    com.godeck.launcher.input.GamepadHandler(enabled = chipsFocused && chipSource != null) { btn ->
        val src = chipSource
        if (btn == com.godeck.launcher.input.Btn.Y && src != null) { state.sourceMenu(app, pkg, src); true } else false
    }
    FlowRow(
        Modifier.focusGroup().onFocusChanged { chipsFocused = it.hasFocus }.padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CapsTab("All sources", selected = filter == null, modifier = topFocus?.let { Modifier.focusRequester(it) } ?: Modifier, solidSelected = true, onFocus = { chipSource = null }, onClick = { filter = null })
        sources.forEach { s ->
            CapsTab(
                s.label, selected = filter == feed.key(s), solidSelected = true, count = feed.items[feed.key(s)]?.size,
                onFocus = { chipSource = s },
                onLongClick = { state.sourceMenu(app, pkg, s) },
                onClick = { filter = feed.key(s) },
            )
        }
    }
    Text(
        when {
            LocalDeviceUi.current.touch -> "Long-press a source to edit, turn off or remove it."
            chipsFocused && chipSource != null -> "Press Y to edit, turn off or remove ${chipSource!!.label}."
            else -> "Press Y on a source to edit or remove it."
        },
        fontSize = 12.sp, color = Deck.TextDim, modifier = Modifier.padding(bottom = 12.dp),
    )

    selected.forEach { s -> feed.errors[feed.key(s)]?.let { err ->
        Text("${s.label} $err.", fontSize = 13.sp, color = Color(0xFFFFB36B), modifier = Modifier.padding(bottom = 6.dp))
    } }
    // Runs Reddit's check again in the background, then loads the artwork.
    if (feed.verifySub != null && !feed.loading) {
        com.godeck.launcher.ui.components.DeckButton("Verify on source", accent = true, modifier = Modifier.padding(bottom = 10.dp), onClick = { feed.reload() })
    }

    val list = feed.visible(selected)
    if (list.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            if (feed.loading) CircularProgressIndicator(Modifier.size(26.dp), color = Deck.Accent, strokeWidth = 2.dp)
            else Text("No artwork found in these sources.", fontSize = 15.sp, color = Deck.TextMuted)
        }
        return
    }
    // Four equal columns, built as plain rows so every tile gets exactly a quarter of the width.
    Column(Modifier.fillMaxWidth().focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val cols = if (LocalDeviceUi.current.portrait) 2 else 4
        list.withIndex().chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (i, item) ->
                    var broken by remember(item.id) { mutableStateOf(false) }
                    var retry by remember(item.id) { mutableStateOf(0) }
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(16f / 10f)
                            .then(tileModifier(item))
                            .deckFocus(RoundedCornerShape(2.dp), scaleOnFocus = 1.04f) {
                                // A tile that couldn't load retries instead of opening.
                                if (broken) { broken = false; retry++ } else onOpen(list, i)
                            }
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (Deck.Light) Deck.PanelField else Deck.PanelRaised),
                    ) {
                        ArtTileImage(item, retry) { broken = it }
                        if (broken) {
                            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Refresh, null, tint = Deck.TextSoft, modifier = Modifier.size(30.dp))
                                Text("Couldn't load · select to retry", fontSize = 11.sp, color = Deck.TextMuted)
                            }
                        }
                        if (item.kind != ArtKind.Image) {
                            Icon(
                                if (item.kind == ArtKind.Video) Icons.Default.PlayCircle else Icons.Default.Gif, null,
                                tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp)
                                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(13.dp)),
                            )
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (feed.hasMore(selected) || feed.loading) {
        // The next batch loads by itself as the end of the grid comes into view (a little
        // ahead of it). Load more is only the fallback when that failed.
        val view = androidx.compose.ui.platform.LocalView.current
        var nearEnd by remember { mutableStateOf(false) }
        LaunchedEffect(nearEnd, feed.loading, feed.moreFailed, list.size) {
            if (nearEnd && !feed.loading && !feed.moreFailed) feed.more(selected)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp).onGloballyPositioned { c ->
                nearEnd = c.positionInWindow().y < view.height + 900f
            },
            horizontalArrangement = Arrangement.Center,
        ) {
            if (feed.loading) CircularProgressIndicator(Modifier.size(24.dp), color = Deck.Accent, strokeWidth = 2.dp)
            else if (feed.moreFailed) LinkButton("Load more") { feed.more(selected) }
        }
    }
}
