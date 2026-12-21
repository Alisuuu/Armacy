package dev.omalauncher.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import com.rk.theme.OmarchyTokens

object Palette {
    val current: Any get() = this
    val background: Color get() = OmarchyTokens.VoidBg
    val surface: Color get() = OmarchyTokens.WindowBg
    val overlay: Color get() = OmarchyTokens.PanelBg
    val border: Color get() = OmarchyTokens.BorderSubtle
    val foreground: Color get() = OmarchyTokens.TextPrimary
    val muted: Color get() = OmarchyTokens.TextMuted
    val secondary: Color get() = OmarchyTokens.TextSecondary
    val accent: Color get() = OmarchyTokens.Blue
    val green: Color get() = OmarchyTokens.Green
    val cyan: Color get() = OmarchyTokens.Cyan
    val mauve: Color get() = OmarchyTokens.Mauve
    val yellow: Color get() = OmarchyTokens.Yellow
    val red: Color get() = OmarchyTokens.Red

    fun byName(name: String): Int? {
        val c =
            when (name.trim().lowercase()) {
                "accent", "blue" -> accent
                "green", "ok", "success" -> green
                "cyan" -> cyan
                "mauve", "purple" -> mauve
                "yellow", "amber", "warn", "warning" -> yellow
                "orange" -> Color(0xFFFF9E64)
                "red", "error", "danger" -> red
                "muted", "dim" -> muted
                "secondary", "sublight" -> secondary
                "foreground", "primary", "light" -> foreground
                "background", "surface" -> surface
                "overlay" -> overlay
                "border" -> border
                "transparent" -> Color.Transparent
                else -> null
            }
        return c?.toArgb()
    }
}

object LauncherStyle {
    var cornerScale: Float = 0f
    val font: FontFamily = FontFamily.Monospace
}
