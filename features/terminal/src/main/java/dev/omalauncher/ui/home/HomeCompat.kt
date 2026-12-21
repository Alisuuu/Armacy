package dev.omalauncher.ui.home

import androidx.compose.runtime.staticCompositionLocalOf
import dev.omalauncher.widgets.runtime.WidgetInstance

class TerminalTiles {
    fun focused(tile: TileField) {}
    fun unfocused(tile: TileField) {}
}

class TileField(val inst: WidgetInstance, val clear: () -> Unit)

val LocalOffscreen = staticCompositionLocalOf { false }
