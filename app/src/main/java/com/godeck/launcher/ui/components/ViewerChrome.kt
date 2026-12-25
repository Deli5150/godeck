package com.godeck.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.godeck.launcher.ui.theme.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.LocalTopInset
import com.godeck.launcher.ui.theme.Deck

/** One thing you can do with the picture being viewed (also listed in the Start menu). */
data class ViewerAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * On-screen controls for the full-screen picture viewers: a Back button at the top, and the
 * picture's details with every action as a button along the bottom. The buttons are for touch;
 * a controller uses Start for the same actions and B to go back, so they never take focus.
 */
@Composable
fun BoxScope.ViewerChrome(title: String, subtitle: String, actions: List<ViewerAction>, onBack: () -> Unit) {
    val touch = LocalDeviceUi.current.touch
    // Top: Back, over a soft fade so it reads on bright pictures.
    Box(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
            .padding(top = LocalTopInset.current + 10.dp, start = 16.dp, end = 16.dp, bottom = 28.dp),
    ) {
        ViewerButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
    }
    // Bottom: what this is, then the actions (they slide sideways if they don't all fit).
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Black.copy(alpha = 0.7f), 1f to Color.Black.copy(alpha = 0.9f)))
            // Clear of the controller hint bar when it's showing.
            .padding(top = 24.dp, bottom = if (touch) 18.dp else 52.dp),
    ) {
        Text(
            title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp),
        )
        Text(
            subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions.forEach { a -> ActionButton(a) }
        }
    }
}

/** Square icon button in GoDeck's usual style (like the game page's star and gear). */
@Composable
private fun ViewerButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .background(Deck.IconButton.copy(alpha = 0.92f), RoundedCornerShape(2.dp))
            .focusProperties { canFocus = false }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ActionButton(a: ViewerAction) {
    Row(
        Modifier
            .height(40.dp)
            .background(Deck.IconButton.copy(alpha = 0.92f), RoundedCornerShape(2.dp))
            .focusProperties { canFocus = false }
            .clickable(remember { MutableInteractionSource() }, null, onClick = a.onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(a.icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(a.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
