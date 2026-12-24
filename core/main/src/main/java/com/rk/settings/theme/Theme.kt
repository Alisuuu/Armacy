package com.rk.settings.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import com.rk.theme.TuiProgressBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.rk.App.Companion.iconPackManager
import com.rk.App.Companion.themeManager
import com.rk.DefaultScope
import com.rk.activities.settings.SettingsRoutes
import com.rk.components.BottomSheetContent
import com.rk.components.compose.preferences.base.PreferenceTemplate
import com.rk.events.AppEvent
import com.rk.events.Events
import com.rk.icons.pack.currentIconPack
import com.rk.resources.drawables
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.settings.Settings
import com.rk.theme.DYNAMIC_THEME_ID
import com.rk.theme.OmarchyTokens
import com.rk.theme.ThemeHolder
import com.rk.theme.blueberry
import com.rk.theme.currentTheme
import com.rk.utils.isDarkTheme
import com.rk.utils.toast
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ThemeScreen(navController: NavController, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) {
        themeManager.indexLocalThemes()
    }

    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isDark = isDarkTheme(context)
    val showDayNightBottomSheet = remember { mutableStateOf(false) }
    var amoledState by remember { mutableStateOf(Settings.amoled) }
    var showInstallUrlDialog by remember { mutableStateOf(false) }
    var bgOpacity by remember { mutableStateOf(Settings.terminal_bg_opacity.toFloat()) }
    var bgBlur by remember { mutableStateOf(Settings.terminal_bg_blur.toFloat()) }
    var selectedWallpaper by remember { mutableStateOf(Settings.theme_wallpaper) }
    val coroutineScope = rememberCoroutineScope()

    val activeTheme = currentTheme.value
    val activeBackgrounds = activeTheme.backgrounds
    val activeWallpaperPath =
        selectedWallpaper.takeIf { it.isNotBlank() && File(it).isFile }
            ?: activeBackgrounds.firstOrNull { File(it).isFile }

    val pickWallpaperLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    runCatching {
                        val destDir = context.filesDir.resolve("wallpapers").apply { mkdirs() }
                        destDir.listFiles()?.forEach { it.delete() }
                        val destFile = destDir.resolve("custom_wp_${System.currentTimeMillis()}.img")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            destFile.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("Cannot open image")
                        withContext(Dispatchers.Main) {
                            selectedWallpaper = destFile.absolutePath
                            Settings.theme_wallpaper = destFile.absolutePath
                            themeManager.syncCurrentOmarchyState(activeTheme.id, destFile.absolutePath)
                        }
                    }.onFailure { err ->
                        withContext(Dispatchers.Main) {
                            toast(err.localizedMessage ?: strings.omarchy_install_failed.getString())
                        }
                    }
                }
            }
        }

    Column(
        modifier =
            modifier.fillMaxSize()
                .background(OmarchyTokens.VoidBg.copy(alpha = bgOpacity.coerceIn(20f, 100f) / 100f))
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
    ) {
        // Top TUI Bar (padrão SettingsScreen)
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .background(OmarchyTokens.BarBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { navController.popBackStack() },
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = OmarchyTokens.windowBorder(false),
            ) {
                Text(
                    text = "←",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Cyan,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(strings.omarchy_themes_header),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = OmarchyTokens.TextPrimary,
                )
                Text(
                    text =
                        if (Settings.theme == DYNAMIC_THEME_ID) "material you"
                        else activeTheme.name.lowercase(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = OmarchyTokens.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.7f)),
                modifier = Modifier.clickable { navController.navigate(SettingsRoutes.OmarchyStore.route) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ShoppingCart,
                        contentDescription = null,
                        tint = OmarchyTokens.Cyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(strings.omarchy_store_btn),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Cyan,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.6f)),
                modifier = Modifier.clickable { showInstallUrlDialog = true },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = OmarchyTokens.Blue,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(strings.omarchy_url_btn),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Blue,
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        HorizontalDivider(color = OmarchyTokens.BorderSubtle)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live Preview Card
            item {
                SectionHeaderTui(stringResource(strings.omarchy_live_preview))
                Spacer(modifier = Modifier.height(6.dp))
                LiveThemePreviewCard(
                    wallpaperPath = activeWallpaperPath,
                    defaultWallpaperRes = activeTheme.defaultWallpaperRes,
                    opacityPercent = bgOpacity.toInt(),
                    blurDp = bgBlur.toInt(),
                    themeName = if (Settings.theme == DYNAMIC_THEME_ID) "Material You" else activeTheme.name,
                )
            }

            // 2. Wallpaper Gallery + Opacity
            item {
                SectionHeaderTui(stringResource(strings.omarchy_wallpaper_blur))
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (activeBackgrounds.isNotEmpty() || activeTheme.defaultWallpaperRes != null) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (activeTheme.defaultWallpaperRes != null) {
                                    item {
                                        val isDefaultSel = selectedWallpaper.isBlank() && activeBackgrounds.isEmpty()
                                        Surface(
                                            shape = OmarchyTokens.WindowShape,
                                            color = OmarchyTokens.PanelBg,
                                            border = OmarchyTokens.windowBorder(isDefaultSel),
                                            modifier =
                                                Modifier.size(width = 124.dp, height = 82.dp).clickable {
                                                    selectedWallpaper = ""
                                                    Settings.theme_wallpaper = ""
                                                    themeManager.syncCurrentOmarchyState(activeTheme.id, null)
                                                },
                                        ) {
                                            Box(modifier = Modifier.fillMaxSize()) {
                                                Image(
                                                    painter = painterResource(activeTheme.defaultWallpaperRes),
                                                    contentDescription = activeTheme.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                Box(
                                                    modifier =
                                                        Modifier.align(Alignment.BottomCenter)
                                                            .fillMaxWidth()
                                                            .background(Color.Black.copy(alpha = 0.65f))
                                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = activeTheme.name.lowercase(),
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 9.sp,
                                                        color = if (isDefaultSel) OmarchyTokens.Cyan else Color.White,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                itemsIndexed(activeBackgrounds) { index, path ->
                                    val isSelected =
                                        selectedWallpaper == path || (selectedWallpaper.isBlank() && index == 0)
                                    WallpaperThumbnailCard(
                                        path = path,
                                        label = File(path).name,
                                        selected = isSelected,
                                        onClick = {
                                            selectedWallpaper = path
                                            Settings.theme_wallpaper = path
                                            themeManager.syncCurrentOmarchyState(activeTheme.id, path)
                                        },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        } else {
                            Text(
                                text = stringResource(strings.omarchy_default_wp_msg),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.TextMuted,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.7f)),
                                modifier = Modifier.clickable { pickWallpaperLauncher.launch("image/*") },
                            ) {
                                Text(
                                    text = stringResource(strings.omarchy_pick_device_image),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            if (selectedWallpaper.isNotBlank()) {
                                Surface(
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.BorderInactive),
                                    modifier =
                                        Modifier.clickable {
                                            selectedWallpaper = ""
                                            Settings.theme_wallpaper = ""
                                            themeManager.syncCurrentOmarchyState(activeTheme.id, null)
                                        },
                                ) {
                                    Text(
                                        text = stringResource(strings.omarchy_reset_wallpaper),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = OmarchyTokens.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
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

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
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

            // 3. Appearance Controls (Theme Mode + AMOLED)
            item {
                SectionHeaderTui(stringResource(strings.omarchy_mode_contrast))
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val modeLabel =
                            when (Settings.theme_mode) {
                                AppCompatDelegate.MODE_NIGHT_NO -> stringResource(strings.light_mode)
                                AppCompatDelegate.MODE_NIGHT_YES -> stringResource(strings.dark_mode)
                                else -> stringResource(strings.auto_mode)
                            }
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { showDayNightBottomSheet.value = true }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(strings.theme_mode),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OmarchyTokens.TextPrimary,
                                )
                                Text(
                                    text = stringResource(strings.theme_mode_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OmarchyTokens.TextSecondary,
                                )
                            }
                            Surface(
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.BorderInactive),
                            ) {
                                Text(
                                    text = modeLabel.uppercase(),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = OmarchyTokens.BorderSubtle)

                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        amoledState = !amoledState
                                        Settings.amoled = amoledState
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(strings.oled),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OmarchyTokens.TextPrimary,
                                )
                                Text(
                                    text = stringResource(strings.oled_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OmarchyTokens.TextSecondary,
                                )
                            }
                            Switch(
                                checked = amoledState,
                                onCheckedChange = {
                                    amoledState = it
                                    Settings.amoled = it
                                },
                            )
                        }
                    }
                }
            }

            // 4. Themes List with Visual Previews
            item {
                SectionHeaderTui(stringResource(strings.omarchy_installed_themes_hdr, themeManager.loadedThemes.size + 1))
            }

            // Material You Dynamic card
            item {
                val isDynamicSelected = Settings.theme == DYNAMIC_THEME_ID
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(isDynamicSelected),
                    modifier =
                        Modifier.fillMaxWidth().clickable {
                            val oldTheme = currentTheme.value
                            Settings.theme = DYNAMIC_THEME_ID
                            DefaultScope.launch { Events.publish(AppEvent.ThemeChanged(blueberry, oldTheme)) }
                        },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier.size(width = 58.dp, height = 42.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .border(1.dp, MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "M3",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(strings.dynamic_colors),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.TextPrimary,
                            )
                            Text(
                                text = stringResource(strings.dynamic_colors_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = OmarchyTokens.TextSecondary,
                            )
                        }
                        if (isDynamicSelected) {
                            ActiveBadgeTui()
                        }
                    }
                }
            }

            if (isLandscape) {
                val rows = themeManager.loadedThemes.chunked(2)
                itemsIndexed(rows, key = { rowIdx, row -> "${row.first().id}_$rowIdx" }) { _, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { theme ->
                            val isInstalled = themeManager.isInstalled(theme.id)
                            val isSelected = Settings.theme != DYNAMIC_THEME_ID && currentTheme.value.id == theme.id
                            Box(modifier = Modifier.weight(1f)) {
                                ThemePreviewListCard(
                                    theme = theme,
                                    isDark = isDark,
                                    isSelected = isSelected,
                                    isInstalled = isInstalled,
                                    onSelect = {
                                        val oldTheme = currentTheme.value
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
                                        DefaultScope.launch { Events.publish(AppEvent.ThemeChanged(theme, oldTheme)) }
                                    },
                                    onDelete = {
                                        if (currentTheme.value.id == theme.id) {
                                            val oldTheme = currentTheme.value
                                            Settings.theme = blueberry.id
                                            DefaultScope.launch {
                                                Events.publish(AppEvent.ThemeChanged(blueberry, oldTheme))
                                            }
                                        }
                                        themeManager.uninstallTheme(theme)
                                    },
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            } else {
                itemsIndexed(themeManager.loadedThemes, key = { idx, t -> "${t.id}_$idx" }) { _, theme ->
                    val isInstalled = themeManager.isInstalled(theme.id)
                    val isSelected = Settings.theme != DYNAMIC_THEME_ID && currentTheme.value.id == theme.id
                    ThemePreviewListCard(
                        theme = theme,
                        isDark = isDark,
                        isSelected = isSelected,
                        isInstalled = isInstalled,
                        onSelect = {
                            val oldTheme = currentTheme.value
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
                            DefaultScope.launch { Events.publish(AppEvent.ThemeChanged(theme, oldTheme)) }
                        },
                        onDelete = {
                            if (currentTheme.value.id == theme.id) {
                                val oldTheme = currentTheme.value
                                Settings.theme = blueberry.id
                                DefaultScope.launch {
                                    Events.publish(AppEvent.ThemeChanged(blueberry, oldTheme))
                                }
                            }
                            themeManager.uninstallTheme(theme)
                        },
                    )
                }
            }

            // 5. Icon Packs
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeaderTui(stringResource(strings.omarchy_icon_packs_hdr))
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        val oldIconPack = currentIconPack.value
                                        currentIconPack.value = null
                                        Settings.icon_pack = ""
                                        DefaultScope.launch {
                                            Events.publish(AppEvent.IconPackChanged(null, oldIconPack))
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = currentIconPack.value == null, onClick = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Simple Icons (${stringResource(strings.default_option)})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = OmarchyTokens.TextPrimary,
                            )
                        }

                        iconPackManager.localIconPacks.forEach { (id, iconPack) ->
                            HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            val oldIconPack = currentIconPack.value
                                            currentIconPack.value = iconPack
                                            Settings.icon_pack = id
                                            DefaultScope.launch {
                                                Events.publish(AppEvent.IconPackChanged(iconPack, oldIconPack))
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = currentIconPack.value?.manifest?.id == id,
                                    onClick = null,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = iconPack.manifest.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = OmarchyTokens.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        if (currentIconPack.value?.manifest?.id == id) {
                                            val oldIconPack = currentIconPack.value
                                            currentIconPack.value = null
                                            Settings.icon_pack = ""
                                            DefaultScope.launch {
                                                Events.publish(AppEvent.IconPackChanged(null, oldIconPack))
                                            }
                                        }
                                        iconPackManager.uninstallIconPack(id)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = stringResource(strings.delete),
                                        tint = OmarchyTokens.TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (showDayNightBottomSheet.value) {
            DayNightDialog(showBottomSheet = showDayNightBottomSheet, context = LocalContext.current)
        }

        if (showInstallUrlDialog) {
            InstallThemeUrlDialog(
                onDismiss = { showInstallUrlDialog = false },
                onInstalled = { installedId ->
                    showInstallUrlDialog = false
                    val newTheme = themeManager.loadedThemes.find { it.id == installedId }
                    if (newTheme != null) {
                        val oldTheme = currentTheme.value
                        Settings.theme = newTheme.id
                        Settings.theme_wallpaper = ""
                        selectedWallpaper = ""
                        newTheme.defaultOpacityPercent?.let {
                            Settings.terminal_bg_opacity = it
                            bgOpacity = it.toFloat()
                        }
                        newTheme.defaultBlurDp?.let {
                            Settings.terminal_bg_blur = it
                            bgBlur = it.toFloat()
                        }
                        themeManager.syncCurrentOmarchyState(newTheme.id, null)
                        coroutineScope.launch { Events.publish(AppEvent.ThemeChanged(newTheme, oldTheme)) }
                        toast(strings.omarchy_theme_installed_msg.getFilledString(newTheme.name))
                    } else {
                        toast(strings.omarchy_theme_installed_plain.getString())
                    }
                },
            )
        }
    }
}

@Composable
private fun SectionHeaderTui(title: String) {
    Text(
        text = title,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        color = OmarchyTokens.TextMuted,
    )
}

@Composable
private fun ActiveBadgeTui() {
    Surface(
        shape = OmarchyTokens.TagShape,
        color = OmarchyTokens.PanelBg,
        border = BorderStroke(1.dp, OmarchyTokens.Green),
    ) {
        Text(
            text = stringResource(strings.omarchy_badge_active),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = OmarchyTokens.Green,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun LiveThemePreviewCard(
    wallpaperPath: String?,
    defaultWallpaperRes: Int?,
    opacityPercent: Int,
    blurDp: Int,
    themeName: String,
) {
    val bmp by rememberLocalThumbnail(wallpaperPath, maxDim = 720)
    val alpha = opacityPercent.coerceIn(20, 100) / 100f
    val blurMod = if (blurDp > 0) Modifier.fillMaxSize().blur(blurDp.dp) else Modifier.fillMaxSize()

    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.VoidBg,
        border = OmarchyTokens.windowBorder(true),
        modifier = Modifier.fillMaxWidth().height(148.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (bmp != null) {
                Image(
                    bitmap = bmp!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = blurMod,
                )
            } else {
                Image(
                    painter = painterResource(defaultWallpaperRes ?: drawables.armacy_wallpaper),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = blurMod,
                )
            }

            // Simulated terminal window respecting current opacity & OmarchyTokens
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.VoidBg.copy(alpha = alpha),
                border = OmarchyTokens.windowBorder(true),
                modifier =
                    Modifier.align(Alignment.Center)
                        .fillMaxWidth(0.9f)
                        .padding(vertical = 14.dp),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "● $themeName",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Blue,
                        )
                        Text(
                            text = stringResource(strings.omarchy_opacity_label, opacityPercent),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.TextMuted,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "~/armacy $ fastfetch",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Cyan,
                    )
                    Text(
                        text = "shell: ubuntu proot  wm: tiling",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = OmarchyTokens.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(
                            OmarchyTokens.Blue,
                            OmarchyTokens.Cyan,
                            OmarchyTokens.Green,
                            OmarchyTokens.Yellow,
                            OmarchyTokens.Mauve,
                            OmarchyTokens.Red,
                        ).forEach { c ->
                            Box(modifier = Modifier.size(width = 18.dp, height = 8.dp).background(c))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperThumbnailCard(
    path: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bmp by rememberLocalThumbnail(path, maxDim = 280)
    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.PanelBg,
        border = OmarchyTokens.windowBorder(selected),
        modifier = Modifier.size(width = 124.dp, height = 82.dp).clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (bmp != null) {
                Image(
                    bitmap = bmp!!.asImageBitmap(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = label,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = if (selected) OmarchyTokens.Cyan else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ThemePreviewListCard(
    theme: ThemeHolder,
    isDark: Boolean,
    isSelected: Boolean,
    isInstalled: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = if (isDark) theme.darkScheme else theme.lightScheme
    val firstBg = theme.backgrounds.firstOrNull { File(it).isFile }
    val thumb by rememberLocalThumbnail(firstBg, maxDim = 200)

    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(isSelected),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Mini visual preview box (wallpaper or theme colors)
            Box(
                modifier =
                    Modifier.size(width = 62.dp, height = 46.dp)
                        .background(scheme.background)
                        .border(1.dp, scheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier =
                            Modifier.align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(10.dp)
                                .background(scheme.background.copy(alpha = 0.85f))
                    )
                } else if (theme.defaultWallpaperRes != null) {
                    Image(
                        painter = painterResource(theme.defaultWallpaperRes),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier =
                            Modifier.align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(10.dp)
                                .background(scheme.background.copy(alpha = 0.85f))
                    )
                }
                Text(
                    text = ">_",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = scheme.primary,
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = theme.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (theme.backgrounds.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${theme.backgrounds.size} wp",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.Cyan,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        scheme.background,
                        scheme.surfaceContainer,
                        scheme.primary,
                        scheme.secondary,
                        scheme.tertiary,
                        scheme.error,
                    ).forEach { c ->
                        Box(
                            modifier =
                                Modifier.size(13.dp)
                                    .background(c)
                                    .border(1.dp, OmarchyTokens.BorderInactive)
                        )
                    }
                }
                if (theme.extraConfigs.isNotEmpty() || theme.cornerRadiusDp > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val info =
                        buildList {
                            if (theme.cornerRadiusDp > 0) add("r:${theme.cornerRadiusDp}dp")
                            if (theme.borderWidthDp > 1) add("b:${theme.borderWidthDp}dp")
                            addAll(theme.extraConfigs.take(3))
                        }.joinToString(" • ")
                    Text(
                        text = info,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = OmarchyTokens.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isSelected) {
                Spacer(modifier = Modifier.width(6.dp))
                ActiveBadgeTui()
            }

            if (isInstalled) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(strings.delete),
                        tint = OmarchyTokens.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberLocalThumbnail(path: String?, maxDim: Int): androidx.compose.runtime.State<Bitmap?> {
    return produceState<Bitmap?>(initialValue = null, key1 = path) {
        value =
            if (path.isNullOrBlank()) null
            else
                withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(path)
                        if (!file.isFile) return@runCatching null
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.absolutePath, opts)
                        var sample = 1
                        while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                            sample *= 2
                        }
                        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                        BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                    }.getOrNull()
                }
    }
}

@Composable
internal fun InstallThemeUrlDialog(
    onDismiss: () -> Unit,
    onInstalled: (String) -> Unit,
) {
    var urlInput by remember { mutableStateOf("") }
    var isInstalling by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!isInstalling) onDismiss() },
        shape = OmarchyTokens.WindowShape,
        containerColor = OmarchyTokens.WindowBg,
        titleContentColor = OmarchyTokens.TextPrimary,
        textContentColor = OmarchyTokens.TextSecondary,
        title = { Text(text = stringResource(strings.omarchy_install_url_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(strings.omarchy_install_url_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        errorMsg = null
                    },
                    label = { Text(stringResource(strings.omarchy_theme_url_label)) },
                    placeholder = { Text("https://github.com/user/omarchy-theme") },
                    singleLine = true,
                    enabled = !isInstalling,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isInstalling && urlInput.isNotBlank(),
                onClick = {
                    isInstalling = true
                    errorMsg = null
                    scope.launch {
                        val result = themeManager.installThemeFromUrl(urlInput)
                        isInstalling = false
                        result
                            .onSuccess { id -> onInstalled(id) }
                            .onFailure { err -> errorMsg = err.localizedMessage ?: strings.omarchy_install_failed.getString() }
                    }
                },
            ) {
                if (isInstalling) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TuiProgressBar(widthChars = 8, showPercent = false, fontSize = 10.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(strings.omarchy_installing))
                    }
                } else {
                    Text(stringResource(strings.omarchy_install_btn))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isInstalling, onClick = onDismiss) {
                Text(stringResource(strings.cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayNightDialog(showBottomSheet: MutableState<Boolean>, context: Context) {
    val bottomSheetState = rememberModalBottomSheetState()
    val coroutineScope = rememberCoroutineScope()
    var selectedMode by remember { mutableIntStateOf(Settings.theme_mode) }

    val modes =
        listOf(
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
        )
    val modeLabels =
        listOf(
            context.getString(strings.light_mode),
            context.getString(strings.dark_mode),
            context.getString(strings.auto_mode),
        )

    if (showBottomSheet.value) {
        ModalBottomSheet(
            onDismissRequest = { showBottomSheet.value = false },
            sheetState = bottomSheetState,
            shape = OmarchyTokens.WindowShape,
            containerColor = OmarchyTokens.WindowBg,
        ) {
            BottomSheetContent(
                title = { Text(text = stringResource(id = strings.theme_mode)) },
                buttons = {
                    OutlinedButton(
                        onClick = {
                            coroutineScope.launch {
                                bottomSheetState.hide()
                                showBottomSheet.value = false
                            }
                        }
                    ) {
                        Text(text = stringResource(id = strings.cancel))
                    }
                },
            ) {
                LazyColumn {
                    itemsIndexed(modes) { index, mode ->
                        PreferenceTemplate(
                            title = { Text(text = modeLabels[index]) },
                            modifier =
                                Modifier.clickable {
                                    selectedMode = mode
                                    Settings.theme_mode = selectedMode
                                    AppCompatDelegate.setDefaultNightMode(selectedMode)
                                    coroutineScope.launch {
                                        bottomSheetState.hide()
                                        showBottomSheet.value = false
                                    }
                                },
                            startWidget = { RadioButton(selected = selectedMode == mode, onClick = null) },
                            carded = false,
                        )
                    }
                }
            }
        }
    }
}
