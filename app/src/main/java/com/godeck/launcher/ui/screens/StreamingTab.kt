package com.godeck.launcher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.GoDeckApp
import com.godeck.launcher.R
import com.godeck.launcher.data.CloudService
import com.godeck.launcher.data.CloudSignIn
import com.godeck.launcher.data.XboxCloud
import com.godeck.launcher.ui.AppState
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.OptionItem
import com.godeck.launcher.ui.OptionsMenu
import com.godeck.launcher.ui.appName
import com.godeck.launcher.ui.components.QrCode
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay

private val WarnColor = Color(0xFFE8A33D)

/** Card blurb for each service on the sign-in list. */
private fun blurb(svc: CloudService) = when (svc.id) {
    XboxCloud.ID -> "Game Pass Ultimate's cloud library, free-to-play games, and games you own that stream."
    else -> "Your GeForce NOW library: games you own on Steam, Epic, Xbox and more."
}

/** The service's logo. */
@Composable
fun ServiceLogo(svc: String, size: Dp) {
    Image(
        painterResource(if (svc == XboxCloud.ID) R.drawable.badge_xbox_cloud else R.drawable.badge_geforce_now),
        contentDescription = null,
        modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4)),
    )
}

/**
 * The Library's Streaming tab. No service signed in: the services to sign in to. Signing in: the
 * code to enter on the service's site. Otherwise: who's signed in where, then [grid] with the games.
 * [filter] is the service the grid is narrowed to (null: all).
 */
@Composable
fun ColumnScope.StreamingTab(
    gameCount: Int,
    filtered: Boolean,
    filter: String?,
    onFilter: (String?) -> Unit,
    grid: @Composable ColumnScope.() -> Unit,
) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val services = app.repo.cloud
    val accounts = services.map { it.account.collectAsState().value }
    val signIns = services.map { it.signIn.collectAsState().value }
    val syncing = services.map { it.syncing.collectAsState().value }
    val errors = services.map { it.error.collectAsState().value }

    val signingIn = services.indices.firstOrNull { signIns[it] != CloudSignIn.Idle }
    // Cancelling the code goes back to where you were.
    androidx.activity.compose.BackHandler(enabled = signingIn != null) { signingIn?.let { services[it].cancelSignIn() } }
    LaunchedEffect(accounts) { services.forEachIndexed { i, s -> if (accounts[i] != null) s.refreshIfStale() } }

    val bottom = com.godeck.launcher.ui.bottomBarSpace()
    when {
        signingIn != null -> Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottom), Alignment.Center) {
            SignInPanel(services[signingIn], signIns[signingIn])
        }
        accounts.all { it == null } -> Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottom), Alignment.Center) {
            ServicePicker(errors.firstOrNull { it != null })
        }
        else -> {
            val portrait = LocalDeviceUi.current.portrait
            val statusOf = { i: Int ->
                when {
                    syncing[i] -> "Updating…"
                    errors[i] != null -> errors[i]!!
                    else -> accounts[i]!!.name
                }
            }
            // Phone style upright: one compact pill of logos; tapping a logo expands it with its details.
            if (portrait) ServicePill(
                services.indices.filter { accounts[it] != null }.map { i ->
                    PillEntry(services[i], statusOf(i), warn = errors[i] != null && !syncing[i])
                },
                filter,
                canAdd = accounts.any { it == null },
                onMenu = { state.openCloudServiceMenu(app, it, filter, onFilter) },
                onAdd = { state.openAddService(app) },
            )
            // One chip per signed-in service (tap for its menu), then one to add the others.
            else Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).focusGroup()
                    .padding(horizontal = if (portrait) 16.dp else 34.dp).padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                services.forEachIndexed { i, svc ->
                    if (accounts[i] == null) return@forEachIndexed
                    ServiceChip(
                        svc.id, svc.name, statusOf(i), warn = errors[i] != null && !syncing[i],
                        selected = filter == svc.id,
                    ) { state.openCloudServiceMenu(app, svc, filter, onFilter) }
                }
                if (accounts.any { it == null }) AddChip { state.openAddService(app) }
            }
            if (gameCount == 0 && !filtered) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottom), Alignment.Center) {
                    val anySyncing = syncing.any { it }
                    Text(
                        when {
                            anySyncing -> "Loading your games…"
                            filter != null -> "No games from ${services.first { it.id == filter }.name}. Tap it above to show all services again."
                            else -> "No games to stream yet. Add games to your library on the service (or connect a store there), then refresh."
                        },
                        color = Deck.TextMuted, fontSize = 15.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 520.dp).padding(horizontal = 24.dp),
                    )
                }
            } else grid()
        }
    }
}

private class PillEntry(val svc: CloudService, val status: String, val warn: Boolean)

/**
 * The signed-in services as one pill of logos (and a + to add another). Tapping a logo expands it
 * with the service's name and account; tapping those opens its menu, tapping the logo again folds it.
 */
@Composable
private fun ServicePill(
    entries: List<PillEntry>,
    filter: String?,
    canAdd: Boolean,
    onMenu: (CloudService) -> Unit,
    onAdd: () -> Unit,
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .background(Deck.PanelRaised, RoundedCornerShape(22.dp))
                .padding(4.dp)
                .animateContentSize()
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (e in entries) {
                val open = expanded == e.svc.id
                val selected = filter == e.svc.id
                Row(
                    Modifier
                        .height(36.dp)
                        .background(
                            when { selected -> Deck.AccentButton; open -> Deck.Ink.copy(alpha = 0.08f); else -> Color.Transparent },
                            RoundedCornerShape(18.dp),
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillButton(onClick = { expanded = if (open) null else e.svc.id }) {
                        Box {
                            ServiceLogo(e.svc.id, 26.dp)
                            if (e.warn) Box(
                                Modifier.align(Alignment.TopEnd).size(9.dp)
                                    .background(WarnColor, androidx.compose.foundation.shape.CircleShape),
                            )
                        }
                    }
                    if (open) PillButton(onClick = { onMenu(e.svc) }) { focused ->
                        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                e.svc.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                                color = if (focused) Deck.OnFocusFill else Deck.Text,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                e.status, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = when { focused -> Deck.OnFocusFill.copy(alpha = 0.6f); e.warn -> WarnColor; else -> Deck.TextMuted },
                                modifier = Modifier.widthIn(max = 150.dp),
                            )
                        }
                    }
                }
            }
            if (canAdd) PillButton(onClick = onAdd) { focused ->
                Icon(Icons.Default.Add, "Add service", tint = if (focused) Deck.OnFocusFill else Deck.TextMuted, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun PillButton(onClick: () -> Unit, content: @Composable (focused: Boolean) -> Unit) {
    val (src, focused) = rememberFocusState()
    Box(
        Modifier
            .height(36.dp)
            .widthIn(min = 36.dp)
            .background(if (focused) Deck.FocusFill else Color.Transparent, RoundedCornerShape(18.dp))
            .deckFocus(RoundedCornerShape(18.dp), ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.CenterStart,
    ) { content(focused) }
}

@Composable
private fun ServiceChip(svc: String, name: String, status: String, warn: Boolean, selected: Boolean, onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Row(
        Modifier
            .height(36.dp)
            .background(
                when { focused -> Deck.FocusFill; selected -> Deck.AccentButton; else -> Deck.PanelRaised },
                RoundedCornerShape(18.dp),
            )
            .deckFocus(RoundedCornerShape(18.dp), ring = false, interactionSource = src, onClick = onClick)
            .padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ServiceLogo(svc, 24.dp)
        Spacer(Modifier.width(8.dp))
        Text(name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (focused) Deck.OnFocusFill else Deck.Text, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Text(
            status, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = when { focused -> Deck.OnFocusFill.copy(alpha = 0.6f); warn -> WarnColor; else -> Deck.TextMuted },
            modifier = Modifier.widthIn(max = 260.dp),
        )
    }
}

@Composable
private fun AddChip(onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Row(
        Modifier
            .height(36.dp)
            .background(if (focused) Deck.FocusFill else Color.Transparent, RoundedCornerShape(18.dp))
            .deckFocus(RoundedCornerShape(18.dp), ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) Deck.OnFocusFill else Deck.TextMuted
        Icon(Icons.Default.Add, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Add service", fontSize = 13.sp, color = c)
    }
}

/** A signed-in service's menu: refresh, show only its games, open its app, sign out. */
fun AppState.openCloudServiceMenu(app: GoDeckApp, svc: CloudService, filter: String?, onFilter: (String?) -> Unit) {
    val signedIn = app.repo.cloud.count { it.account.value != null }
    options = OptionsMenu(
        svc.name,
        listOfNotNull(
            OptionItem("Refresh games") { closeOverlays(); svc.refreshLibrary(); toast = "Updating your ${svc.name} games…" },
            when {
                filter == svc.id -> OptionItem("Show all services") { closeOverlays(); onFilter(null) }
                signedIn > 1 -> OptionItem("Show only ${svc.name}") { closeOverlays(); onFilter(svc.id) }
                else -> null
            },
            svc.appPackage()?.let { OptionItem("Open ${appName(svc)}") { closeOverlays(); svc.openApp() } },
            OptionItem("Sign out") {
                options = OptionsMenu(
                    "Sign out of ${svc.name}?",
                    listOf(
                        OptionItem("Sign out") {
                            closeOverlays(); svc.signOut(); toast = "Signed out of ${svc.name}"
                            if (filter == svc.id) onFilter(null)
                        },
                        OptionItem("Cancel", groupStart = true) { closeOverlays() },
                    ),
                )
            },
            OptionItem("Cancel", groupStart = true) { closeOverlays() },
        ),
    )
}

/** The services not signed in yet. */
fun AppState.openAddService(app: GoDeckApp) {
    options = OptionsMenu(
        "Add a streaming service",
        app.repo.cloud.filter { it.account.value == null }.map { svc ->
            OptionItem("Sign in to ${svc.name}") { closeOverlays(); svc.startSignIn() }
        } + OptionItem("Cancel", groupStart = true) { closeOverlays() },
    )
}

@Composable
private fun ServicePicker(error: String?) {
    val app = LocalApp.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val portrait = LocalDeviceUi.current.portrait
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Stream games from the cloud", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Deck.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            "Sign in to a streaming service and your library shows up here, ready to stream.",
            fontSize = 14.sp, color = Deck.TextMuted, textAlign = TextAlign.Center,
        )
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error, fontSize = 13.sp, color = WarnColor, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(22.dp))
        val cards = @Composable {
            app.repo.cloud.forEachIndexed { i, svc ->
                ServiceCard(
                    svc, blurb(svc),
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                ) { svc.startSignIn() }
            }
        }
        if (portrait) Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) { cards() }
        else Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(18.dp)) { cards() }
    }
}

@Composable
private fun ServiceCard(svc: CloudService, blurb: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val (src, focused) = rememberFocusState()
    Column(
        modifier
            .width(300.dp)
            .background(if (focused) Deck.Hover else Deck.PanelRaised, RoundedCornerShape(4.dp))
            .deckFocus(RoundedCornerShape(4.dp), scaleOnFocus = 1.03f, interactionSource = src, onClick = onClick)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ServiceLogo(svc.id, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(svc.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Deck.Text)
                Text(svc.maker.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, color = Deck.TextMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(blurb, fontSize = 13.sp, lineHeight = 18.sp, color = Deck.TextSoft, minLines = 2)
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.height(32.dp).background(if (focused) Deck.FocusFill else Deck.AccentButton, RoundedCornerShape(2.dp))
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Sign in", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (focused) Deck.OnFocusFill else Color.White)
        }
    }
}

@Composable
private fun SignInPanel(svc: CloudService, s: CloudSignIn) {
    val ctx = LocalContext.current
    val primary = remember { FocusRequester() }
    LaunchedEffect(s::class) { runCatching { primary.requestFocus() } }
    val portrait = LocalDeviceUi.current.portrait
    val company = svc.maker
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ServiceLogo(svc.id, 30.dp)
            Spacer(Modifier.width(12.dp))
            Text("Sign in to ${svc.name}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Deck.Text)
        }
        Spacer(Modifier.height(16.dp))
        when (s) {
            CloudSignIn.Idle, CloudSignIn.Starting -> {
                Text("Getting a sign-in code from $company…", fontSize = 15.sp, color = Deck.TextMuted)
                Spacer(Modifier.height(18.dp))
                LinkButton("Cancel", small = true, modifier = Modifier.focusRequester(primary)) { svc.cancelSignIn() }
            }
            is CloudSignIn.Failed -> {
                Text(s.message, fontSize = 15.sp, color = WarnColor, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinkButton("Try again", small = true, modifier = Modifier.focusRequester(primary)) { svc.startSignIn() }
                    LinkButton("Back", small = true) { svc.cancelSignIn() }
                }
            }
            is CloudSignIn.Code -> {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(s.code) { while (true) { delay(1000); now = System.currentTimeMillis() } }
                val left = ((s.expiresAt - now) / 1000).coerceAtLeast(0)
                val steps = @Composable {
                    Column(Modifier.widthIn(max = 380.dp)) {
                        Text("On your phone or computer, go to", fontSize = 14.sp, color = Deck.TextMuted)
                        Text(s.url.removePrefix("https://"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Deck.Text)
                        Spacer(Modifier.height(12.dp))
                        Text("enter this code and sign in to your ${svc.accountKind}", fontSize = 14.sp, color = Deck.TextMuted)
                        Text(
                            // Digits in groups of four; letter codes (Microsoft's) as they are.
                            if (s.code.all(Char::isDigit)) s.code.chunked(4).joinToString(" ") else s.code,
                            fontSize = 34.sp, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = Deck.Text,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Or scan the code with your phone's camera. Waiting for you to sign in · code expires in %d:%02d".format(left / 60, left % 60),
                            fontSize = 12.sp, lineHeight = 16.sp, color = Deck.TextDim,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LinkButton("Sign in on this device", small = true, modifier = Modifier.focusRequester(primary)) {
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.qrUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }
                            LinkButton("Cancel", small = true) { svc.cancelSignIn() }
                        }
                    }
                }
                if (portrait) {
                    QrCode(s.qrUrl, 170.dp)
                    Spacer(Modifier.height(18.dp))
                    steps()
                } else Row(verticalAlignment = Alignment.CenterVertically) {
                    QrCode(s.qrUrl, 190.dp)
                    Spacer(Modifier.width(28.dp))
                    steps()
                }
            }
        }
    }
}
