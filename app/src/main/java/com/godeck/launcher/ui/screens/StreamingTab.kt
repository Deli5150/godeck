package com.godeck.launcher.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.GfnSignIn
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.components.QrCode
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay

/** NVIDIA's brand green, for the GeForce NOW card. */
private val NvidiaGreen = Color(0xFF76B900)
private val WarnColor = Color(0xFFE8A33D)

/**
 * The Library's Streaming tab. Signed out: the cloud services to sign in to. Signing in: the code
 * to enter on NVIDIA's site. Signed in: who's signed in, then [grid] with the library's games.
 */
@Composable
fun ColumnScope.StreamingTab(gameCount: Int, filtered: Boolean, grid: @Composable ColumnScope.() -> Unit) {
    val app = LocalApp.current
    val gfn = app.repo.gfn
    val account by gfn.account.collectAsState()
    val signIn by gfn.signIn.collectAsState()
    val syncing by gfn.syncing.collectAsState()
    val error by gfn.error.collectAsState()

    // Cancelling the code goes back to the list of services.
    androidx.activity.compose.BackHandler(enabled = signIn != GfnSignIn.Idle) { gfn.cancelSignIn() }
    LaunchedEffect(account) { if (account != null) gfn.refreshIfStale() }

    val bottom = com.godeck.launcher.ui.bottomBarSpace()
    when {
        signIn != GfnSignIn.Idle -> Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottom), Alignment.Center) {
            SignInPanel(signIn)
        }
        account == null -> Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottom), Alignment.Center) {
            ServicePicker(error)
        }
        else -> {
            val portrait = LocalDeviceUi.current.portrait
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (portrait) 16.dp else 34.dp).padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Cloud, null, tint = NvidiaGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("GEFORCE NOW", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color.White)
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        syncing -> "Updating your library…"
                        error != null -> error!!
                        else -> "Signed in as ${account!!.name}"
                    },
                    fontSize = 12.sp, color = if (error != null && !syncing) WarnColor else Deck.TextMuted, maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }
            if (gameCount == 0 && !filtered) {
                Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = bottom), Alignment.Center) {
                    Text(
                        if (syncing) "Loading your GeForce NOW library…"
                        else "Your GeForce NOW library is empty. Add games to it in GeForce NOW (or connect a store there), then press Y › Refresh library.",
                        color = Deck.TextMuted, fontSize = 15.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 520.dp).padding(horizontal = 24.dp),
                    )
                }
            } else grid()
        }
    }
}

@Composable
private fun ServicePicker(error: String?) {
    val app = LocalApp.current
    val state = LocalAppState.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val portrait = LocalDeviceUi.current.portrait
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Stream games from the cloud", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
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
            ServiceCard(
                "GeForce NOW", "NVIDIA", "Your GeForce NOW library: games you own on Steam, Epic, Xbox and more.",
                Icons.Default.Cloud, NvidiaGreen, action = "Sign in",
                modifier = Modifier.focusRequester(first),
            ) { app.repo.gfn.startSignIn() }
            ServiceCard(
                "Xbox Cloud Gaming", "Microsoft", "Coming in a later update.",
                Icons.Default.SportsEsports, Color(0xFF107C10), action = null,
            ) { state.toast = "Xbox Cloud Gaming is coming in a later update" }
        }
        if (portrait) Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) { cards() }
        else Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(18.dp)) { cards() }
    }
}

@Composable
private fun ServiceCard(
    name: String,
    maker: String,
    blurb: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    action: String?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val (src, focused) = rememberFocusState()
    val enabled = action != null
    Column(
        modifier
            .width(300.dp)
            .background(if (focused) Deck.Hover else Deck.PanelRaised, RoundedCornerShape(4.dp))
            .deckFocus(RoundedCornerShape(4.dp), scaleOnFocus = 1.03f, interactionSource = src, onClick = onClick)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(color.copy(alpha = if (enabled) 1f else 0.4f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (enabled) Color.White else Deck.TextMuted)
                Text(maker.uppercase(), fontSize = 11.sp, letterSpacing = 1.sp, color = Deck.TextMuted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(blurb, fontSize = 13.sp, lineHeight = 18.sp, color = Deck.TextSoft, minLines = 2)
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.height(32.dp).background(
                when {
                    !enabled -> Color.Transparent
                    focused -> Color.White
                    else -> Deck.AccentButton
                },
                RoundedCornerShape(2.dp),
            ).padding(horizontal = if (enabled) 16.dp else 0.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                action ?: "COMING SOON", fontSize = if (enabled) 13.sp else 11.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = if (enabled) 0.sp else 1.sp,
                color = when { !enabled -> Deck.TextDim; focused -> Color.Black; else -> Color.White },
            )
        }
    }
}

@Composable
private fun SignInPanel(s: GfnSignIn) {
    val app = LocalApp.current
    val gfn = app.repo.gfn
    val ctx = LocalContext.current
    val primary = remember { FocusRequester() }
    LaunchedEffect(s::class) { runCatching { primary.requestFocus() } }
    val portrait = LocalDeviceUi.current.portrait
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Sign in to GeForce NOW", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(16.dp))
        when (s) {
            GfnSignIn.Idle, GfnSignIn.Starting -> {
                Text("Getting a sign-in code from NVIDIA…", fontSize = 15.sp, color = Deck.TextMuted)
                Spacer(Modifier.height(18.dp))
                LinkButton("Cancel", small = true, modifier = Modifier.focusRequester(primary)) { gfn.cancelSignIn() }
            }
            is GfnSignIn.Failed -> {
                Text(s.message, fontSize = 15.sp, color = WarnColor, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinkButton("Try again", small = true, modifier = Modifier.focusRequester(primary)) { gfn.startSignIn() }
                    LinkButton("Back", small = true) { gfn.cancelSignIn() }
                }
            }
            is GfnSignIn.Code -> {
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(s.code) { while (true) { delay(1000); now = System.currentTimeMillis() } }
                val left = ((s.expiresAt - now) / 1000).coerceAtLeast(0)
                val steps = @Composable {
                    Column(Modifier.widthIn(max = 380.dp)) {
                        Text("On your phone or computer, go to", fontSize = 14.sp, color = Deck.TextMuted)
                        Text(s.url.removePrefix("https://"), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Text("sign in to your NVIDIA account and enter", fontSize = 14.sp, color = Deck.TextMuted)
                        Text(
                            s.code.chunked(4).joinToString(" "), fontSize = 34.sp, fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = Color.White,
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
                            LinkButton("Cancel", small = true) { gfn.cancelSignIn() }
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
