package com.godeck.launcher.data

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale

/**
 * Everything the UI needs to draw an app without SteamGridDB artwork, prepared once on a
 * background thread so scrolling never rasterises icons or runs live blurs.
 */
class IconArt(
    val icon: ImageBitmap,
    /** Heavily blurred copy of the icon, made by down- then up-scaling (much cheaper than a blur effect). */
    val backdrop: ImageBitmap,
    /** Moody brand colour sampled from the icon, used to tint generated covers. */
    val tint: Color,
) {
    companion object {
        val Fallback = Color(0xFF3D4450)

        fun from(d: Drawable): IconArt {
            val bmp = d.toBitmap(192, 192, Bitmap.Config.ARGB_8888)
            val tiny = bmp.scale(12, 12, filter = true)
            val backdrop = blurred(bmp.scale(BLUR_SIZE, BLUR_SIZE, filter = true))
            return IconArt(bmp.asImageBitmap(), backdrop.asImageBitmap(), sampleTint(tiny))
        }

        private const val BLUR_SIZE = 32

        /**
         * Three box-blur passes (≈ a Gaussian) on a tiny bitmap. The result is smooth enough to
         * be stretched over a whole cover with bilinear filtering and costs well under a millisecond.
         */
        private fun blurred(src: Bitmap): Bitmap {
            val w = src.width; val h = src.height
            var px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
            var tmp = IntArray(w * h)
            val r = 4
            repeat(3) {
                boxPass(px, tmp, w, h, r, horizontal = true)
                boxPass(tmp, px, w, h, r, horizontal = false)
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }

        private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
            val lines = if (horizontal) h else w
            val len = if (horizontal) w else h
            val span = 2 * r + 1
            for (line in 0 until lines) {
                fun at(i: Int): Int {
                    val c = i.coerceIn(0, len - 1)
                    return if (horizontal) src[line * w + c] else src[c * w + line]
                }
                var a = 0; var rr = 0; var g = 0; var b = 0
                for (i in -r..r) { val p = at(i); a += p ushr 24; rr += p shr 16 and 0xFF; g += p shr 8 and 0xFF; b += p and 0xFF }
                for (i in 0 until len) {
                    val out = (a / span shl 24) or (rr / span shl 16) or (g / span shl 8) or (b / span)
                    if (horizontal) dst[line * w + i] = out else dst[i * w + line] = out
                    val add = at(i + r + 1); val sub = at(i - r)
                    a += (add ushr 24) - (sub ushr 24)
                    rr += (add shr 16 and 0xFF) - (sub shr 16 and 0xFF)
                    g += (add shr 8 and 0xFF) - (sub shr 8 and 0xFF)
                    b += (add and 0xFF) - (sub and 0xFF)
                }
            }
        }

        private fun sampleTint(bmp: Bitmap): Color {
            var best = 0; var bestScore = -1f
            var r = 0L; var g = 0L; var b = 0L; var n = 0
            val hsv = FloatArray(3)
            for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
                val c = bmp.getPixel(x, y)
                if (android.graphics.Color.alpha(c) < 200) continue
                android.graphics.Color.colorToHSV(c, hsv)
                val score = hsv[1] * hsv[2]
                if (score > bestScore) { bestScore = score; best = c }
                r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c); n++
            }
            val chosen = when {
                bestScore > 0.25f -> Color(best)
                n > 0 -> Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
                else -> Fallback
            }
            // Keep it moody so white text stays readable.
            return lerp(chosen, Color.Black, 0.45f)
        }
    }
}
