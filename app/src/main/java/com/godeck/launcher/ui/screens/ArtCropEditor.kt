package com.godeck.launcher.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.godeck.launcher.ui.requestSoon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.godeck.launcher.data.ArtType
import com.godeck.launcher.input.Btn
import com.godeck.launcher.input.GamepadHandler
import com.godeck.launcher.ui.LocalApp
import com.godeck.launcher.ui.LocalAppState
import com.godeck.launcher.ui.LocalDeviceUi
import com.godeck.launcher.ui.ScreenHints
import com.godeck.launcher.ui.bottomBarSpace
import com.godeck.launcher.ui.components.CapsTab
import com.godeck.launcher.ui.components.DeckButton
import com.godeck.launcher.ui.components.Glyph
import com.godeck.launcher.ui.components.Hint
import com.godeck.launcher.ui.theme.Deck
import com.godeck.launcher.ui.topBarSpace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shape and output size of each artwork slot, and where it's used. */
private data class Slot(val ratio: Float, val outW: Int, val outH: Int, val shape: String, val use: String)

private fun slot(type: ArtType) = when (type) {
    ArtType.Capsule -> Slot(2f / 3f, 600, 900, "2:3 portrait", "Covers in the Library, shelves and Recent Games.")
    ArtType.Wide -> Slot(920f / 430f, 920, 430, "Wide 920×430", "The selected game on Home.")
    ArtType.Hero -> Slot(1920f / 620f, 1920, 620, "Banner 1920×620", "Backgrounds on Home and the game page.")
    ArtType.Logo -> Slot(16f / 9f, 1280, 720, "16:9, transparent", "The title drawn over the hero.")
}

/** Reads the picked picture, scaled down to at most 2048 px on its long side. */
private fun decode(ctx: android.content.Context, uri: Uri): Bitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val long = maxOf(info.size.width, info.size.height)
        if (long > 2048) {
            val k = 2048f / long
            decoder.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
    }
}.getOrNull()

/**
 * Fits an imported picture to an artwork slot: pick the category, then drag and pinch (or D-pad
 * and L1/R1) to frame it. The frame has that category's exact shape; Save crops to it.
 */
@Composable
fun ArtCropEditor(pkg: String, uri: Uri, initialType: ArtType, onClose: (saved: ArtType?) -> Unit) {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val state = LocalAppState.current
    val scope = rememberCoroutineScope()
    val ui = LocalDeviceUi.current
    val bitmap by produceState<Bitmap?>(null, uri) { value = withContext(Dispatchers.IO) { decode(ctx, uri) } }
    var type by remember { mutableStateOf(initialType) }
    val s = slot(type)

    // Picture placement inside the frame, in frame pixels.
    var frame by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var saving by remember { mutableStateOf(false) }

    val bmp = bitmap
    fun minScale(): Float {
        if (bmp == null || frame.width == 0) return 1f
        val sx = frame.width / bmp.width.toFloat()
        val sy = frame.height / bmp.height.toFloat()
        // Logos may sit inside the frame with transparent space around them; the rest must fill it.
        return if (type == ArtType.Logo) minOf(sx, sy) else maxOf(sx, sy)
    }
    fun clamp() {
        if (bmp == null) return
        scale = scale.coerceIn(minScale(), minScale() * 6f)
        val w = bmp.width * scale
        val h = bmp.height * scale
        ox = ox.coerceIn(minOf(0f, frame.width - w), maxOf(0f, frame.width - w))
        oy = oy.coerceIn(minOf(0f, frame.height - h), maxOf(0f, frame.height - h))
    }
    fun reset() {
        if (bmp == null) return
        scale = minScale()
        ox = (frame.width - bmp.width * scale) / 2f
        oy = (frame.height - bmp.height * scale) / 2f
    }
    fun zoom(k: Float) {
        // Zoom around the frame's centre.
        val cx = frame.width / 2f; val cy = frame.height / 2f
        val old = scale
        scale = (scale * k).coerceIn(minScale(), minScale() * 6f)
        val r = scale / old
        ox = cx - (cx - ox) * r; oy = cy - (cy - oy) * r
        clamp()
    }
    fun nudge(dx: Float, dy: Float) { ox += dx * frame.width * 0.05f; oy += dy * frame.height * 0.05f; clamp() }
    LaunchedEffect(bmp, frame, type) { reset() }

    fun save() {
        val b = bmp ?: return
        if (frame.width == 0 || saving) return
        saving = true
        scope.launch {
            val out = withContext(Dispatchers.Default) {
                val result = Bitmap.createBitmap(s.outW, s.outH, Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(result)
                if (type != ArtType.Logo) c.drawColor(android.graphics.Color.BLACK)
                val k = s.outW / frame.width.toFloat()
                val dst = android.graphics.RectF(ox * k, oy * k, (ox + b.width * scale) * k, (oy + b.height * scale) * k)
                c.drawBitmap(b, null, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                result
            }
            val ok = app.repo.importArtBitmap(pkg, type, out)
            state.toast = if (ok) "${type.label} set from your picture" else "Couldn't save that picture"
            saving = false
            if (ok) onClose(type)
        }
    }

    BackHandler { onClose(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestSoon() }
    ScreenHints(Hint(Glyph.L1, "Zoom out"), Hint(Glyph.R1, "Zoom in"), Hint(Glyph.A, "Save"), Hint(Glyph.B, "Cancel"))
    GamepadHandler { btn ->
        when (btn) {
            Btn.L1, Btn.L2 -> { zoom(1f / 1.15f); true }
            Btn.R1, Btn.R2 -> { zoom(1.15f); true }
            Btn.X -> { reset(); true }
            Btn.Y -> { type = ArtType.entries[(type.ordinal + 1) % ArtType.entries.size]; true }
            else -> false
        }
    }

    val side = if (ui.portrait) 16.dp else 27.dp
    Column(
        Modifier
            .fillMaxSize()
            .background(Deck.Bg)
            .padding(top = topBarSpace(), bottom = bottomBarSpace())
            // Controller: the D-pad moves the picture and A saves (the buttons are for touch).
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { nudge(1f, 0f); true }
                    Key.DirectionRight -> { nudge(-1f, 0f); true }
                    Key.DirectionUp -> { nudge(0f, 1f); true }
                    Key.DirectionDown -> { nudge(0f, -1f); true }
                    Key.DirectionCenter, Key.Enter -> { save(); true }
                    else -> false
                }
            }
            .focusRequester(focus)
            .focusable(),
    ) {
        Column(Modifier.padding(horizontal = side, vertical = 10.dp)) {
            Text("Import artwork", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Choose where the picture goes, then frame it.", fontSize = 13.sp, color = Deck.TextMuted)
        }
        // Category tabs (slide sideways when they don't fit).
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = side),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ArtType.entries.forEach { t -> CapsTab(t.label, selected = t == type, solidSelected = true, onClick = { type = t }) }
        }
        Text(
            "${s.shape} · ${s.use}", fontSize = 13.sp, color = Deck.TextSoft,
            modifier = Modifier.padding(horizontal = side, vertical = 10.dp),
        )

        // The frame: exactly the category's shape, as large as fits.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(horizontal = side, vertical = 8.dp), contentAlignment = Alignment.Center) {
            val maxW = maxWidth; val maxH = maxHeight
            val (fw, fh) = if (maxW / maxH > s.ratio) (maxH * s.ratio) to maxH else maxW to (maxW / s.ratio)
            Box(
                Modifier
                    .size(fw, fh)
                    .border(2.dp, Color.White.copy(alpha = 0.85f))
                    .clipToBounds()
                    .onSizeChanged { frame = it }
                    .pointerInput(bmp, type) {
                        detectTransformGestures { centroid, pan, zoomBy, _ ->
                            val old = scale
                            scale = (scale * zoomBy).coerceIn(minScale(), minScale() * 6f)
                            val r = scale / old
                            ox = centroid.x - (centroid.x - ox) * r + pan.x
                            oy = centroid.y - (centroid.y - oy) * r + pan.y
                            clamp()
                        }
                    },
            ) {
                if (bmp == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = Deck.Accent, strokeWidth = 2.dp)
                } else {
                    val img = remember(bmp) { bmp.asImageBitmap() }
                    Canvas(Modifier.fillMaxSize()) {
                        // Logos keep transparency: show a checkerboard behind them.
                        if (type == ArtType.Logo) {
                            val cell = 16.dp.toPx()
                            var y = 0f; var row = 0
                            while (y < size.height) {
                                var x = 0f; var col = 0
                                while (x < size.width) {
                                    drawRect(if ((row + col) % 2 == 0) Color(0xFF2A3038) else Color(0xFF20252C), Offset(x, y), Size(cell, cell))
                                    x += cell; col++
                                }
                                y += cell; row++
                            }
                        }
                        drawImage(
                            img,
                            dstOffset = IntOffset(ox.toInt(), oy.toInt()),
                            dstSize = IntSize((bmp.width * scale).toInt(), (bmp.height * scale).toInt()),
                        )
                    }
                }
            }
        }

        Text(
            if (ui.touch) "Drag to move · pinch to zoom" else "D-pad moves · L1 / R1 zoom · Y changes category · A saves",
            fontSize = 12.sp, color = Deck.TextMuted,
            modifier = Modifier.fillMaxWidth().padding(horizontal = side, vertical = 6.dp),
        )
        // Zoom and reset on the left, Cancel and Save on the right.
        Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            DeckButton("−", onClick = { zoom(1f / 1.15f) })
            Spacer(Modifier.width(8.dp))
            DeckButton("+", onClick = { zoom(1.15f) })
            Spacer(Modifier.width(8.dp))
            DeckButton("Reset", onClick = { reset() })
            Spacer(Modifier.weight(1f))
            DeckButton("Cancel", onClick = { onClose(null) })
            Spacer(Modifier.width(8.dp))
            DeckButton(if (saving) "Saving…" else "Save", accent = true, onClick = { save() })
        }
        Spacer(Modifier.height(4.dp))
    }
}

