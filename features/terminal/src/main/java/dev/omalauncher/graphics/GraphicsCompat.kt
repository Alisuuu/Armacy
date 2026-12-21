package dev.omalauncher.graphics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import dev.omalauncher.widgets.runtime.PixelArt

object PixelsNative {
    fun frostBlur(px: IntArray, w: Int, h: Int, radius: Int): Boolean = false
}

class PixelPainter(private val art: PixelArt) : Painter() {
    override val intrinsicSize: Size
        get() = Size(art.width.toFloat().coerceAtLeast(1f), art.height.toFloat().coerceAtLeast(1f))

    override fun DrawScope.onDraw() {
        val cols = art.width.coerceAtLeast(1)
        val rows = art.height.coerceAtLeast(1)
        val cw = size.width / cols
        val ch = size.height / rows
        art.rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, chPixel ->
                if (chPixel != '.' && chPixel != ' ') {
                    drawRect(Color.White, Offset(x * cw, y * ch), Size(cw, ch))
                }
            }
        }
    }
}

fun pixelTile(art: PixelArt, side: Int, bg: Int, palette: Map<Char, Int>): Bitmap? {
    val bmp = Bitmap.createBitmap(side.coerceAtLeast(1), side.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(bg)
    val paint = Paint()
    val cols = art.width.coerceAtLeast(1)
    val cw = side.toFloat() / cols
    val ch = side.toFloat() / art.height.coerceAtLeast(1)
    art.rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, chPixel ->
            val col = palette[chPixel]
            if (col != null) {
                paint.color = col
                c.drawRect(x * cw, y * ch, (x + 1) * cw, (y + 1) * ch, paint)
            }
        }
    }
    return bmp
}
