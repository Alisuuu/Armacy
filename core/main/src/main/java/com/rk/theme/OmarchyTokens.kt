package com.rk.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Dynamic TUI design tokens synced from the active Material3/Armacy [ColorScheme].
 * Every Composable reading [OmarchyTokens] automatically recomposes when the user switches themes.
 */
object OmarchyTokens {
    // Core Void & Surface Palette (Black Monochrome Default)
    var VoidBg by mutableStateOf(Color(0xFF000000))
        private set
    var BarBg by mutableStateOf(Color(0xFF050505))
        private set
    var WindowBg by mutableStateOf(Color(0xFF0A0A0A))
        private set
    var PanelBg by mutableStateOf(Color(0xFF0F0F0F))
        private set
    var ElevatedBg by mutableStateOf(Color(0xFF171717))
        private set

    // Tiling Borders
    var BorderInactive by mutableStateOf(Color(0xFF262626))
        private set
    var BorderSubtle by mutableStateOf(Color(0xFF171717))
        private set
    var BorderActive by mutableStateOf(Color(0xFFFFFFFF))
        private set

    // Accents
    var Blue by mutableStateOf(Color(0xFFFFFFFF))
        private set
    var Cyan by mutableStateOf(Color(0xFF737373))
        private set
    var Mauve by mutableStateOf(Color(0xFFA3A3A3))
        private set
    var Green by mutableStateOf(Color(0xFF3DDC68))
        private set
    var Yellow by mutableStateOf(Color(0xFFA3A3A3))
        private set
    var Red by mutableStateOf(Color(0xFFFF4D4D))
        private set
    var Orange by mutableStateOf(Color(0xFFD4D4D4))
        private set

    // Text
    var TextPrimary by mutableStateOf(Color(0xFFF5F5F5))
        private set
    var TextSecondary by mutableStateOf(Color(0xFFA3A3A3))
        private set
    var TextMuted by mutableStateOf(Color(0xFF525252))
        private set

    // TUI Geometry (adapts to theme rounding & border_size, defaults to 0dp / 1dp)
    var WindowShape by mutableStateOf<Shape>(RectangleShape)
        private set
    var ModuleShape by mutableStateOf<Shape>(RectangleShape)
        private set
    var TagShape by mutableStateOf<Shape>(RectangleShape)
        private set
    var DialogShape by mutableStateOf<Shape>(RectangleShape)
        private set
    var BorderWidthDp by mutableStateOf(1)
        private set

    fun windowBorder(active: Boolean = false): BorderStroke =
        BorderStroke(BorderWidthDp.dp, if (active) BorderActive else BorderInactive)

    val SubtleBorder: BorderStroke
        get() = BorderStroke(BorderWidthDp.dp, BorderSubtle)

    fun syncFrom(cs: ColorScheme, holder: ThemeHolder? = null) {
        VoidBg = cs.background
        BarBg = cs.surfaceContainerLow
        WindowBg = cs.surface
        PanelBg = cs.surfaceContainer
        ElevatedBg = cs.surfaceContainerHigh
        BorderInactive = cs.outlineVariant
        BorderSubtle = cs.surfaceVariant
        BorderActive = cs.primary
        Blue = cs.primary
        Cyan = cs.tertiary
        Mauve = cs.secondary
        Yellow = cs.secondary
        Red = cs.error
        TextPrimary = cs.onBackground
        TextSecondary = cs.onSurfaceVariant
        TextMuted = cs.outline

        val radius = (holder?.cornerRadiusDp ?: 0).coerceIn(0, 20)
        val shape: Shape = if (radius == 0) RectangleShape else RoundedCornerShape(radius.dp)
        WindowShape = shape
        ModuleShape = if (radius == 0) RectangleShape else RoundedCornerShape((radius / 2).coerceAtLeast(2).dp)
        TagShape = if (radius == 0) RectangleShape else RoundedCornerShape((radius / 2).coerceAtLeast(2).dp)
        DialogShape = shape
        BorderWidthDp = (holder?.borderWidthDp ?: 1).coerceIn(1, 3)
    }
}
