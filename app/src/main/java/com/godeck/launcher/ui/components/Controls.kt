package com.godeck.launcher.ui.components

import com.godeck.launcher.ui.theme.Skin
import com.godeck.launcher.ui.theme.skinRow
import com.godeck.launcher.ui.theme.skinRowText
import com.godeck.launcher.ui.theme.skinButtonFill
import com.godeck.launcher.ui.theme.skinButtonText
import com.godeck.launcher.ui.theme.pulseBorder
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.ui.theme.Deck

/** Pill toggle: blue track when on. */
@Composable
fun DeckSwitch(checked: Boolean, focused: Boolean = false) {
    val track by animateColorAsState(if (checked) Deck.Accent else Color(0xFF545A63), label = "track")
    val x by animateDpAsState(if (checked) 20.dp else 2.dp, label = "knob")
    Box(
        Modifier
            .size(width = 40.dp, height = 20.dp)
            .then(if (focused) Modifier.border(1.5.dp, Deck.FocusRing, CircleShape) else Modifier)
            .background(track, CircleShape),
    ) {
        Box(
            Modifier
                .offset(x = x, y = 2.dp)
                .size(16.dp)
                .background(Color.White, CircleShape),
        )
    }
}

/** Base settings row: title + optional description on the left, [trailing] on the right. */
@Composable
fun SettingRow(
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (focused: Boolean) -> Unit = {},
) {
    val (src, focused) = rememberFocusState()
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .skinRow(focused, steamShape = RoundedCornerShape(3.dp))
                .then(if (onClick != null) Modifier.clickable(src, null, onClick = onClick) else Modifier)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, color = skinRowText(focused, Deck.Text), fontWeight = FontWeight.Medium)
                if (description != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(description, fontSize = 12.sp, color = skinRowText(focused, Deck.TextMuted).let { if (focused && it != Color.White) it.copy(alpha = 0.7f) else it }, lineHeight = 16.sp)
                }
            }
            Spacer(Modifier.width(16.dp))
            trailing(focused)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Deck.Ink.copy(alpha = 0.06f)))
    }
}

@Composable
fun ToggleRow(title: String, description: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(title, description, onClick = { onChange(!checked) }) { f -> DeckSwitch(checked, f) }

@Composable
fun ActionRow(title: String, description: String? = null, button: String, onClick: () -> Unit) =
    SettingRow(title, description, onClick = onClick) { f -> DeckButton(button, focusedOverride = f) }

/** Grey rectangular button; [focusedOverride] lets a parent row drive the highlight. */
@Composable
fun DeckButton(
    label: String,
    modifier: Modifier = Modifier,
    focusedOverride: Boolean? = null,
    accent: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val (src, focusedSelf) = rememberFocusState()
    val focused = focusedOverride ?: focusedSelf
    Box(
        modifier
            .height(32.dp)
            .then(if (focused && Skin.current == Skin.Switch) Modifier.pulseBorder(Skin.current.buttonShape) else Modifier)
            .clip(Skin.current.buttonShape)
            .background(
                when {
                    focused -> if (Skin.current == Skin.SteamDeck) Color.White else skinButtonFill()
                    accent -> Deck.AccentButton
                    else -> Deck.IconButton
                },
            )
            .then(if (onClick != null) Modifier.clickable(src, null, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (!focused) (if (accent) Color.White else Deck.Text) else if (Skin.current == Skin.SteamDeck) Color.Black else skinButtonText())
    }
}

/**
 * A controller-friendly text field. It's a plain focusable box until you press A; then it
 * switches into an editable field and raises the on-screen keyboard. Done/Enter/Back exits.
 */
@Composable
fun DeckTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    height: Dp = 37.dp,
    secret: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    startEditing: Boolean = false,
    onDone: () -> Unit = {},
    boxRequester: FocusRequester = remember { FocusRequester() },
) {
    var editing by remember { mutableStateOf(startEditing) }
    val fieldRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val (src, focused) = rememberFocusState()
    var fieldFocused by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    fun finish() {
        editing = false
        keyboard?.hide()
        onDone()
        // The box only becomes focusable again after the next recomposition, so retry briefly
        // instead of letting focus drop (which would send it back to the screen's default item).
        scope.launch {
            for (attempt in 0 until 10) {
                withFrameNanos { }
                if (runCatching { boxRequester.requestFocus() }.getOrDefault(false)) break
            }
        }
    }

    androidx.activity.compose.BackHandler(enabled = editing) { finish() }

    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(3.dp))
            .background(Deck.PanelField)
            .then(if (focused || fieldFocused) Modifier.border(1.5.dp, Deck.FocusRing, RoundedCornerShape(3.dp)) else Modifier)
            .focusRequester(boxRequester)
            .then(if (!editing) Modifier.clickable(src, null) { editing = true } else Modifier)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading(); Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (editing) {
                // Per edit session: the field's first onFocusChanged (before it has focus) must not
                // be mistaken for "focus lost", or a second edit would close the moment it opens.
                var hadFieldFocus by remember { mutableStateOf(false) }
                val appState = com.godeck.launcher.ui.LocalAppState.current
                androidx.compose.runtime.DisposableEffect(Unit) {
                    appState.textEditing = true
                    onDispose { appState.textEditing = false }
                }
                LaunchedEffect(Unit) {
                    for (attempt in 0 until 10) {
                        if (runCatching { fieldRequester.requestFocus() }.getOrDefault(false)) break
                        withFrameNanos { }
                    }
                    keyboard?.show()
                }
                // Start editing with the cursor at the end of the existing text.
                var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
                if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
                BasicTextField(
                    value = field,
                    onValueChange = { field = it; onValueChange(it.text) },
                    singleLine = true,
                    textStyle = TextStyle(color = Deck.Text, fontSize = 15.sp),
                    cursorBrush = SolidColor(Deck.Accent),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { finish() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(fieldRequester)
                        .onFocusChanged {
                            // onFocusChanged also fires once when the field first appears, before it
                            // has focus. Only leave edit mode when focus is lost after being gained.
                            if (it.isFocused) hadFieldFocus = true
                            else if (hadFieldFocus && editing) { editing = false; hadFieldFocus = false }
                            fieldFocused = it.isFocused
                        }
                        .onPreviewKeyEvent {
                            val exit = it.key == Key.Back || it.key == Key.ButtonB || it.key == Key.Escape ||
                                it.key == Key.DirectionUp || it.key == Key.DirectionDown
                            if (exit && it.type == KeyEventType.KeyUp) { finish(); true } else exit
                        },
                )
            }
            if (value.isEmpty() && !editing) {
                Text(placeholder, color = Deck.TextMuted, fontSize = 15.sp, fontStyle = FontStyle.Italic)
            } else if (!editing) {
                Text(
                    if (secret) "•".repeat(value.length.coerceAtMost(32)) else value,
                    color = Deck.Text, fontSize = 15.sp, maxLines = 1,
                )
            } else if (value.isEmpty()) {
                Text(placeholder, color = Deck.TextDim, fontSize = 15.sp, fontStyle = FontStyle.Italic)
            }
        }
    }
}
