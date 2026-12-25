package com.godeck.launcher.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Smartphone
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.CloudSync
import com.godeck.launcher.data.DeviceStyle
import com.godeck.launcher.data.SyncState
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.components.deckFocus
import com.godeck.launcher.ui.components.rememberFocusState
import com.godeck.launcher.ui.theme.Deck
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Whether the first-launch setup still has to be shown on this device. */
object Onboarding {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("onboarding", Context.MODE_PRIVATE)

    /** GoDeck had saved data when this launch started (checked before anything is written). */
    private var hadData = false

    fun noteExistingData(ctx: Context) {
        val prefsDir = java.io.File(ctx.applicationInfo.dataDir, "shared_prefs")
        hadData = prefsDir.list().orEmpty().any { it != "onboarding.xml" } || ctx.filesDir.list().orEmpty().isNotEmpty()
    }

    fun needed(ctx: Context): Boolean {
        val p = prefs(ctx)
        if (p.getBoolean("done", false)) return false
        // Updated from a version without the setup, and already used: don't ask again.
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (info.firstInstallTime != info.lastUpdateTime && hadData) {
            finish(ctx)
            return false
        }
        return true
    }

    fun finish(ctx: Context) = prefs(ctx).edit().putBoolean("done", true).apply()
}

/**
 * Shown once, on the first launch: sign in to Google (to restore synced data), then pick the
 * device style. Both can be changed later in Settings.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val state = com.godeck.launcher.ui.LocalAppState.current
    var step by rememberSaveable { mutableStateOf(0) }
    // Back goes to the previous step; on the first there's nothing behind the setup.
    BackHandler { if (step > 0) step-- }
    Box(
        Modifier.fillMaxSize().background(Deck.Bg)
            .onFocusChanged { state.hasFocus = it.hasFocus }
            .verticalScroll(rememberScrollState()).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "onboarding") { s ->
            when (s) {
                0 -> GoogleStep(onNext = { step = 1 })
                else -> StyleStep(onDone)
            }
        }
    }
}

@Composable
private fun StepTitle(step: Int, title: String, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("STEP ${step + 1} OF 2", fontSize = 12.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold, color = Deck.TextMuted)
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            body, fontSize = 15.sp, color = Deck.TextSoft, textAlign = TextAlign.Center, lineHeight = 21.sp,
            modifier = Modifier.widthIn(max = 560.dp),
        )
    }
}

@Composable
private fun GoogleStep(onNext: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val sync by app.sync.state.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var signingIn by remember { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        scope.launch {
            runCatching { app.sync.completeSignIn(r.data) }
                .onFailure { error = "Google sign-in didn't finish: ${CloudSync.describe(it)}" }
            signingIn = false
        }
    }
    fun signIn() {
        error = null
        signingIn = true
        scope.launch {
            runCatching { app.sync.beginSignIn() }
                .onSuccess { pi -> if (pi != null) consent.launch(IntentSenderRequest.Builder(pi.intentSender).build()) else signingIn = false }
                .onFailure { error = "Google sign-in failed: ${CloudSync.describe(it)}"; signingIn = false }
        }
    }
    val signedIn = sync as? SyncState.SignedIn
    // Signed in just now: move on once it's had a moment to show.
    LaunchedEffect(signedIn != null && signingIn) {
        if (signedIn != null && signingIn) { delay(1200); onNext() }
    }
    val first = remember { FocusRequester() }
    val epoch = com.godeck.launcher.ui.LocalAppState.current.focusEpoch
    LaunchedEffect(epoch) { runCatching { first.requestFocus() } }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StepTitle(
            0, "Welcome to GoDeck",
            "Sign in with Google to bring back your settings, collections, favourites, artwork and streaming " +
                "logins from another device, and keep them backed up. They're kept in a private GoDeck folder " +
                "in your Google Drive.",
        )
        Spacer(Modifier.height(28.dp))
        if (signedIn != null) {
            Text("Signed in as ${signedIn.email}", fontSize = 15.sp, color = Color.White)
            Spacer(Modifier.height(16.dp))
            WideButton("Continue", Modifier.focusRequester(first), primary = true, onClick = onNext)
        } else {
            WideButton(
                if (signingIn) "Signing in…" else "Sign in with Google", Modifier.focusRequester(first),
                primary = true, icon = { Icon(Icons.Default.Cloud, null, tint = it, modifier = Modifier.size(22.dp)) },
            ) { if (!signingIn) signIn() }
            Spacer(Modifier.height(12.dp))
            WideButton("Not now", onClick = onNext)
        }
        error?.let {
            Spacer(Modifier.height(14.dp))
            Text(it, fontSize = 13.sp, color = Color(0xFFE8A33D), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("You can sign in later in Settings › Account & Sync.", fontSize = 12.sp, color = Deck.TextMuted)
    }
}

@Composable
private fun StyleStep(onDone: () -> Unit) {
    val app = LocalApp.current
    val current = app.settings.state.collectAsState().value.deviceStyle
    val portrait = LocalDeviceUi.current.portrait
    val first = remember { FocusRequester() }
    val epoch = com.godeck.launcher.ui.LocalAppState.current.focusEpoch
    // Turning the device swaps which button comes first: select it again.
    LaunchedEffect(epoch, portrait) { runCatching { first.requestFocus() } }
    fun choose(d: DeviceStyle) {
        app.settings.update { it.copy(deviceStyle = d) }
        onDone()
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        StepTitle(1, "How will you use GoDeck?", "Pick the style that fits your device. You can change it any time in Settings › System.")
        Spacer(Modifier.height(28.dp))
        val handheld = @Composable { m: Modifier ->
            StyleCard(
                "Handheld", "Landscape with controller hints, for gaming handhelds.",
                current == DeviceStyle.Handheld, if (portrait) m else m.focusRequester(first),
                icon = { c, size -> HandheldIcon(c, size) },
            ) { choose(DeviceStyle.Handheld) }
        }
        val phone = @Composable { m: Modifier ->
            StyleCard(
                "Phone", "Rotates with your phone, keeps clear of the camera and adds a touch dock.",
                // Upright, Phone is on top and starts selected; sideways, Handheld (on the left) does.
                current == DeviceStyle.Phone, if (portrait) m.focusRequester(first) else m,
                icon = { c, size -> Icon(Icons.Default.Smartphone, null, tint = c, modifier = Modifier.size(size)) },
            ) { choose(DeviceStyle.Phone) }
        }
        if (portrait) Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            phone(Modifier.fillMaxWidth())
            handheld(Modifier.fillMaxWidth())
        } else Row(Modifier.widthIn(max = 760.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            handheld(Modifier.weight(1f))
            phone(Modifier.weight(1f))
        }
    }
}

/** One of the two big style buttons. */
@Composable
private fun StyleCard(
    title: String,
    body: String,
    current: Boolean,
    modifier: Modifier,
    icon: @Composable (Color, Dp) -> Unit,
    onClick: () -> Unit,
) {
    val (src, focused) = rememberFocusState()
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .heightIn(min = 230.dp)
            .background(if (focused) Color.White else Deck.PanelRaised, shape)
            .border(BorderStroke(2.dp, if (current && !focused) Deck.AccentButton else Color.Transparent), shape)
            .deckFocus(shape, scaleOnFocus = 1.03f, ring = false, interactionSource = src, onClick = onClick)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(if (focused) Color.Black else Color.White, 84.dp)
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = if (focused) Color.Black else Color.White)
        Spacer(Modifier.height(6.dp))
        Text(
            body, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 19.sp,
            color = if (focused) Color.Black.copy(alpha = 0.65f) else Deck.TextSoft,
        )
    }
}

/** A gaming handheld: a wide body with a screen, a D-pad and face buttons. */
@Composable
private fun HandheldIcon(color: Color, size: Dp) {
    Canvas(Modifier.size(width = size * 1.6f, height = size)) {
        val w = this.size.width
        val h = this.size.height
        val bodyH = h * 0.56f
        val top = (h - bodyH) / 2
        val stroke = h * 0.06f
        // Body.
        drawRoundRect(
            color, Offset(stroke / 2, top), Size(w - stroke, bodyH),
            CornerRadius(bodyH * 0.42f), style = Stroke(stroke),
        )
        // Screen.
        val screenW = w * 0.46f
        val screenH = bodyH * 0.62f
        drawRoundRect(
            color, Offset((w - screenW) / 2, top + (bodyH - screenH) / 2), Size(screenW, screenH),
            CornerRadius(h * 0.04f),
        )
        // D-pad.
        val cy = top + bodyH / 2
        val dx = w * 0.14f
        val arm = bodyH * 0.13f
        val thick = bodyH * 0.1f
        drawRect(color, Offset(dx - arm, cy - thick / 2), Size(arm * 2, thick))
        drawRect(color, Offset(dx - thick / 2, cy - arm), Size(thick, arm * 2))
        // Face buttons.
        val bx = w - dx
        val r = bodyH * 0.055f
        val off = bodyH * 0.12f
        for ((ox, oy) in listOf(0f to -off, 0f to off, -off to 0f, off to 0f)) {
            drawCircle(color, r, Offset(bx + ox, cy + oy))
        }
    }
}

@Composable
private fun WideButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    icon: (@Composable (Color) -> Unit)? = null,
    onClick: () -> Unit,
) {
    val (src, focused) = rememberFocusState()
    val shape = RoundedCornerShape(26.dp)
    val fg = when { focused -> Color.Black; primary -> Color.White; else -> Deck.TextSoft }
    Row(
        modifier
            .widthIn(min = 300.dp)
            .height(52.dp)
            .background(
                when { focused -> Color.White; primary -> Deck.AccentButton; else -> Color.Transparent },
                shape,
            )
            .border(BorderStroke(1.dp, if (primary || focused) Color.Transparent else Deck.TextMuted.copy(alpha = 0.5f)), shape)
            .deckFocus(shape, ring = false, interactionSource = src, onClick = onClick)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { it(fg); Spacer(Modifier.width(10.dp)) }
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}
