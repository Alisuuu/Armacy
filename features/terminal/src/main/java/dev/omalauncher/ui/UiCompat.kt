package dev.omalauncher.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.theme.Palette

val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Palette.foreground)

object TextSize {
    val Small = 10.sp
    val Body = 12.sp
    val Title = 15.sp
}

val NerdSymbols: FontFamily = FontFamily.Monospace

const val RepeatDelay = 400L
const val RepeatInterval = 60L

val activateKeys: Set<Key> = setOf(Key.Enter, Key.Spacebar, Key.NumPadEnter)

class ScreenShape(val radius: Float = 0f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius, radius)))
}

val LocalScreenShape = staticCompositionLocalOf { ScreenShape(0f) }

val CornerMaskOverlap: Dp = 0.dp

fun screenRing(size: Size, width: Float, overlap: Float, shape: ScreenShape, scope: DrawScope): Path? = null

fun Modifier.frame(width: Dp = 1.dp, color: Color = Palette.border, bg: Color = Palette.surface): Modifier =
    this.border(width, color, RoundedCornerShape(0.dp))

fun Modifier.holdsKeys(): Modifier = this
fun Modifier.keyActivated(
    onTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    ring: Boolean = false,
    radius: () -> Float = { 0f },
): Modifier = this

fun Modifier.keyStepped(vertical: Boolean = false, onStep: (Int, Boolean) -> Boolean): Modifier = this
fun Modifier.leavesUpDown(): Modifier = this
