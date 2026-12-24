package com.rk.terminal

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rk.App.Companion.themeManager
import com.rk.events.AppEvent
import com.rk.events.Events
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.settings.Settings
import com.rk.theme.DYNAMIC_THEME_ID
import com.rk.theme.OmarchyTokens
import com.rk.theme.currentTheme
import com.rk.utils.isDarkTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun OmarchyQuickSwitcherDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val isDark = isDarkTheme(context)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        themeManager.indexLocalThemes()
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0=Temas, 1=Wallpapers, 2=Ajustes
    var query by remember { mutableStateOf("") }
    var bgOpacity by remember { mutableStateOf(Settings.terminal_bg_opacity.toFloat()) }
    var bgBlur by remember { mutableStateOf(Settings.terminal_bg_blur.toFloat()) }
    var selectedWallpaper by remember { mutableStateOf(Settings.theme_wallpaper) }

    val activeTheme = currentTheme.value
    val backgrounds = activeTheme.backgrounds

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val maxDialogHeight = (config.screenHeightDp * 0.88f).dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = OmarchyTokens.DialogShape,
            color = OmarchyTokens.VoidBg.copy(alpha = 0.94f),
            border = OmarchyTokens.windowBorder(true),
            modifier =
                Modifier.fillMaxWidth(if (isLandscape) 0.72f else 0.92f)
                    .heightIn(max = maxDialogHeight),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(OmarchyTokens.BarBg)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "OMARCHY // STYLE",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = OmarchyTokens.Cyan,
                    )
                    Text(
                        text = "[ESC]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OmarchyTokens.TextMuted,
                        modifier = Modifier.clickable(onClick = onDismiss),
                    )
                }

                // Tabs
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(OmarchyTokens.BarBg)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        stringResource(strings.omarchy_tab_themes),
                        stringResource(strings.omarchy_tab_wallpapers, backgrounds.size),
                        stringResource(strings.omarchy_tab_settings),
                    ).forEachIndexed { idx, label ->
                        val selected = activeTab == idx
                        Surface(
                            shape = OmarchyTokens.TagShape,
                            color = if (selected) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, if (selected) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle),
                            modifier = Modifier.clickable { activeTab = idx },
                        ) {
                            Text(
                                text = label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = OmarchyTokens.BorderSubtle)

                when (activeTab) {
                    0 -> {
                        // Theme Hero Preview using its PNG wallpaper
                        val activeScheme = if (isDark) activeTheme.darkScheme else activeTheme.lightScheme
                        Box(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .height(94.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
                        ) {
                            Image(
                                painter = painterResource(activeTheme.defaultWallpaperRes ?: drawables.armacy_wallpaper),
                                contentDescription = activeTheme.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier =
                                    Modifier.fillMaxSize()
                                        .background(
                                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                                            ),
                                        ),
                            )
                            Row(
                                modifier =
                                    Modifier.align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeTheme.name,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "ATIVO · ${activeTheme.id}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.5.sp,
                                        color = OmarchyTokens.Cyan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(
                                        activeScheme.background,
                                        activeScheme.primary,
                                        activeScheme.secondary,
                                        activeScheme.tertiary,
                                    ).forEach { c ->
                                        Box(
                                            modifier =
                                                Modifier.size(11.dp)
                                                    .clip(CircleShape)
                                                    .background(c)
                                                    .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                                        )
                                    }
                                }
                            }
                        }

                        // Search bar
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .background(OmarchyTokens.WindowBg)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "> ",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = OmarchyTokens.Cyan,
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = stringResource(strings.omarchy_filter_themes_hint),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        color = OmarchyTokens.TextMuted,
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle =
                                        TextStyle(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp,
                                            color = OmarchyTokens.TextPrimary,
                                        ),
                                    cursorBrush = SolidColor(OmarchyTokens.Cyan),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        HorizontalDivider(color = OmarchyTokens.BorderSubtle)

                        val filteredThemes =
                            remember(query, themeManager.loadedThemes.size) {
                                val q = query.trim()
                                if (q.isEmpty()) themeManager.loadedThemes.toList()
                                else themeManager.loadedThemes.filter { it.name.contains(q, ignoreCase = true) || it.id.contains(q, ignoreCase = true) }
                            }

                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(filteredThemes.chunked(2), key = { idx, row -> "${row.first().id}_$idx" }) { _, rowThemes ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowThemes.forEach { theme ->
                                        val isSelected = Settings.theme != DYNAMIC_THEME_ID && activeTheme.id == theme.id
                                        val scheme = if (isDark) theme.darkScheme else theme.lightScheme
                                        val cardShape = RoundedCornerShape(10.dp)
                                        Surface(
                                            shape = cardShape,
                                            color = if (isSelected) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                                            border =
                                                BorderStroke(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = if (isSelected) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle,
                                                ),
                                            modifier =
                                                Modifier.weight(1f)
                                                    .clip(cardShape)
                                                    .clickable {
                                                        val old = currentTheme.value
                                                        Settings.theme = theme.id
                                                        Settings.theme_wallpaper = ""
                                                        selectedWallpaper = ""
                                                        theme.defaultOpacityPercent?.let {
                                                            Settings.terminal_bg_opacity = it
                                                            bgOpacity = it.toFloat()
                                                        }
                                                        theme.defaultBlurDp?.let {
                                                            Settings.terminal_bg_blur = it
                                                            bgBlur = it.toFloat()
                                                        }
                                                        themeManager.syncCurrentOmarchyState(theme.id, null)
                                                        scope.launch { Events.publish(AppEvent.ThemeChanged(theme, old)) }
                                                    },
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                Box(
                                                    modifier =
                                                        Modifier.fillMaxWidth()
                                                            .height(62.dp),
                                                ) {
                                                    Image(
                                                        painter = painterResource(theme.defaultWallpaperRes ?: drawables.armacy_wallpaper),
                                                        contentDescription = theme.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                    if (isSelected) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = OmarchyTokens.Cyan,
                                                            modifier =
                                                                Modifier.align(Alignment.TopEnd)
                                                                    .padding(6.dp)
                                                                    .size(18.dp),
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Text(
                                                                    text = "✓",
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color.Black,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                Column(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    Text(
                                                        text = theme.name,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                        color = if (isSelected) OmarchyTokens.Cyan else OmarchyTokens.TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            listOf(
                                                                scheme.background,
                                                                scheme.primary,
                                                                scheme.secondary,
                                                                scheme.tertiary,
                                                            ).forEach { c ->
                                                                Box(
                                                                    modifier =
                                                                        Modifier.size(9.dp)
                                                                            .clip(CircleShape)
                                                                            .background(c)
                                                                            .border(0.8.dp, OmarchyTokens.BorderInactive, CircleShape),
                                                                )
                                                            }
                                                        }
                                                        if (theme.backgrounds.isNotEmpty()) {
                                                            Text(
                                                                text = "${theme.backgrounds.size}wp",
                                                                fontFamily = FontFamily.Monospace,
                                                                fontSize = 9.5.sp,
                                                                color = OmarchyTokens.TextMuted,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (rowThemes.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        if (backgrounds.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(strings.omarchy_default_wp_msg),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.TextMuted,
                                )
                            }
                        } else {
                            // Next wallpaper quick action
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .background(OmarchyTokens.PanelBg)
                                        .clickable {
                                            val currentIdx = backgrounds.indexOf(selectedWallpaper).takeIf { it >= 0 } ?: 0
                                            val nextPath = backgrounds[(currentIdx + 1) % backgrounds.size]
                                            selectedWallpaper = nextPath
                                            Settings.theme_wallpaper = nextPath
                                            themeManager.syncCurrentOmarchyState(activeTheme.id, nextPath)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(strings.omarchy_next_wallpaper),
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.Cyan,
                                )
                                Text(
                                    text = stringResource(strings.omarchy_images_count, backgrounds.size),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = OmarchyTokens.TextMuted,
                                )
                            }
                            HorizontalDivider(color = OmarchyTokens.BorderSubtle)

                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                                contentPadding = PaddingValues(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                itemsIndexed(backgrounds, key = { idx, p -> "${p}_$idx" }) { index, path ->
                                    val isSel = selectedWallpaper == path || (selectedWallpaper.isBlank() && index == 0)
                                    val thumb by rememberQuickThumb(path)
                                    Surface(
                                        shape = OmarchyTokens.WindowShape,
                                        color = OmarchyTokens.WindowBg,
                                        border = OmarchyTokens.windowBorder(isSel),
                                        modifier =
                                            Modifier.fillMaxWidth().clickable {
                                                selectedWallpaper = path
                                                Settings.theme_wallpaper = path
                                                themeManager.syncCurrentOmarchyState(activeTheme.id, path)
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier =
                                                    Modifier.size(width = 72.dp, height = 44.dp)
                                                        .background(OmarchyTokens.PanelBg)
                                                        .border(1.dp, OmarchyTokens.BorderInactive)
                                            ) {
                                                if (thumb != null) {
                                                    Image(
                                                        bitmap = thumb!!.asImageBitmap(),
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = File(path).name,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                color = if (isSel) OmarchyTokens.Cyan else OmarchyTokens.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (isSel) {
                                                Text(
                                                    text = stringResource(strings.omarchy_badge_active),
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = OmarchyTokens.Green,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(strings.omarchy_bg_opacity),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.TextPrimary,
                                )
                                Text(
                                    text = "${bgOpacity.toInt()}%",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                )
                            }
                            Slider(
                                value = bgOpacity,
                                onValueChange = {
                                    bgOpacity = it
                                    Settings.terminal_bg_opacity = it.toInt()
                                },
                                valueRange = 20f..100f,
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(strings.omarchy_bg_blur),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.TextPrimary,
                                )
                                Text(
                                    text = "${bgBlur.toInt()} dp",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                )
                            }
                            Slider(
                                value = bgBlur,
                                onValueChange = {
                                    bgBlur = it
                                    Settings.terminal_bg_blur = it.toInt()
                                },
                                valueRange = 0f..24f,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberQuickThumb(path: String): androidx.compose.runtime.State<Bitmap?> {
    return produceState<Bitmap?>(initialValue = null, key1 = path) {
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(path)
                    if (!f.isFile) return@runCatching null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, opts)
                    var sample = 1
                    while (opts.outWidth / sample > 220 || opts.outHeight / sample > 160) sample *= 2
                    BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
                }.getOrNull()
            }
    }
}
