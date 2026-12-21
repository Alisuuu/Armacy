package com.rk.theme

import androidx.annotation.Keep
import androidx.compose.material3.ColorScheme
import com.google.gson.JsonArray
import java.util.Properties

@Keep
data class ThemeHolder(
    val id: String,
    val name: String,
    val inheritBase: Boolean,
    val lightScheme: ColorScheme,
    val darkScheme: ColorScheme,
    val lightTerminalColors: Properties,
    val darkTerminalColors: Properties,
    val lightTokenColors: JsonArray,
    val darkTokenColors: JsonArray,
    val backgrounds: List<String> = emptyList(),
    val cornerRadiusDp: Int = 0,
    val borderWidthDp: Int = 1,
    val extraConfigs: List<String> = emptyList(),
    val defaultWallpaperRes: Int? = null,
    val defaultOpacityPercent: Int? = null,
    val defaultBlurDp: Int? = null,
)
