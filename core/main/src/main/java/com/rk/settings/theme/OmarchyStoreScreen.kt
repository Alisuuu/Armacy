package com.rk.settings.theme

import android.content.res.Configuration
import android.graphics.Bitmap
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import androidx.navigation.NavController
import com.rk.App.Companion.themeManager
import com.rk.events.AppEvent
import com.rk.events.Events
import com.rk.resources.getFilledString
import com.rk.theme.TuiProgressBar
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.settings.Settings
import com.rk.theme.OmarchyStoreItem
import com.rk.theme.OmarchyThemePreview
import com.rk.theme.OmarchyTokens
import com.rk.theme.currentTheme
import com.rk.utils.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun OmarchyStoreScreen(navController: NavController) {
    var searchQuery by remember { mutableStateOf("") }
    var onlyInstalled by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<OmarchyStoreItem>>(emptyList()) }
    var currentPage by remember { mutableStateOf(1) }
    var hasMore by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var installingId by remember { mutableStateOf<String?>(null) }
    var showUrlDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    LaunchedEffect(searchQuery) {
        isLoading = true
        currentPage = 1
        delay(if (searchQuery.isBlank()) 0L else 350L)
        val fetched = themeManager.fetchOmarchyStoreThemes(searchQuery, page = 1)
        items = fetched
        hasMore = fetched.size >= 40
        isLoading = false
    }

    val visibleItems =
        remember(items, onlyInstalled, themeManager.localThemes.size) {
            if (!onlyInstalled) items else items.filter { themeManager.isInstalled(it.id) }
        }

    Column(
        modifier =
            Modifier.fillMaxSize()
                .background(OmarchyTokens.VoidBg.copy(alpha = Settings.terminal_bg_opacity.coerceIn(20, 100) / 100f))
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
    ) {
        // Top TUI bar (padrão SettingsScreen)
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
                    text = stringResource(strings.omarchy_store_header),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = OmarchyTokens.TextPrimary,
                )
                Text(
                    text =
                        if (hasMore) stringResource(strings.omarchy_store_loaded_more, visibleItems.size)
                        else stringResource(strings.omarchy_store_loaded, visibleItems.size),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = OmarchyTokens.TextMuted,
                )
            }
            Surface(
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.6f)),
                modifier = Modifier.clickable { showUrlDialog = true },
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
                        text = "URL",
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

        // Search + Filter row
        if (isLandscape) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(searchQuery.isNotBlank()),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = OmarchyTokens.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(strings.omarchy_store_search_short),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle =
                                    TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = OmarchyTokens.TextPrimary,
                                    ),
                                cursorBrush = SolidColor(OmarchyTokens.Blue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                FilterChipTui(
                    label = stringResource(strings.omarchy_filter_all),
                    selected = !onlyInstalled,
                    onClick = { onlyInstalled = false },
                )
                FilterChipTui(
                    label = stringResource(strings.omarchy_filter_installed),
                    selected = onlyInstalled,
                    onClick = { onlyInstalled = true },
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(searchQuery.isNotBlank()),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = OmarchyTokens.TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(strings.omarchy_store_search_hint),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle =
                                    TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        color = OmarchyTokens.TextPrimary,
                                    ),
                                cursorBrush = SolidColor(OmarchyTokens.Blue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChipTui(
                        label = stringResource(strings.omarchy_filter_all),
                        selected = !onlyInstalled,
                        onClick = { onlyInstalled = false },
                    )
                    FilterChipTui(
                        label = stringResource(strings.omarchy_filter_installed),
                        selected = onlyInstalled,
                        onClick = { onlyInstalled = true },
                    )
                }
            }
        }

        // Theme list
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TuiProgressBar(widthChars = 18, color = OmarchyTokens.Cyan, showPercent = false)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(strings.omarchy_loading_catalog),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = OmarchyTokens.TextSecondary,
                    )
                }
            }
        } else if (visibleItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(strings.omarchy_no_themes_found),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = OmarchyTokens.TextMuted,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(if (isLandscape) 2 else 1),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(visibleItems, key = { it.repoUrl }) { item ->
                    val isInstalled = themeManager.isInstalled(item.id)
                    val isActive = currentTheme.value.id == item.id
                    val isThisInstalling = installingId == item.id

                    OmarchyStoreCard(
                        item = item,
                        isInstalled = isInstalled,
                        isActive = isActive,
                        isInstalling = isThisInstalling,
                        anyInstalling = installingId != null,
                        onAction = {
                            if (isInstalled && !isActive) {
                                val loaded = themeManager.loadedThemes.find { it.id == item.id }
                                if (loaded != null) {
                                    val oldTheme = currentTheme.value
                                    Settings.theme = loaded.id
                                    Settings.theme_wallpaper = ""
                                    loaded.defaultOpacityPercent?.let { Settings.terminal_bg_opacity = it }
                                    loaded.defaultBlurDp?.let { Settings.terminal_bg_blur = it }
                                    themeManager.syncCurrentOmarchyState(loaded.id, null)
                                    scope.launch { Events.publish(AppEvent.ThemeChanged(loaded, oldTheme)) }
                                    toast(strings.omarchy_theme_applied_msg.getFilledString(loaded.name))
                                    return@OmarchyStoreCard
                                }
                            }
                            installingId = item.id
                            scope.launch {
                                val res = themeManager.installThemeFromUrl(item.repoUrl)
                                installingId = null
                                res
                                    .onSuccess { installedId ->
                                        val newTheme = themeManager.loadedThemes.find { it.id == installedId }
                                        if (newTheme != null) {
                                            val oldTheme = currentTheme.value
                                            Settings.theme = newTheme.id
                                            Settings.theme_wallpaper = ""
                                            newTheme.defaultOpacityPercent?.let { Settings.terminal_bg_opacity = it }
                                            newTheme.defaultBlurDp?.let { Settings.terminal_bg_blur = it }
                                            themeManager.syncCurrentOmarchyState(newTheme.id, null)
                                            Events.publish(AppEvent.ThemeChanged(newTheme, oldTheme))
                                            toast(strings.omarchy_theme_installed_applied.getFilledString(newTheme.name))
                                        } else {
                                            toast(strings.omarchy_theme_installed_msg.getFilledString(item.name))
                                        }
                                    }
                                    .onFailure { err ->
                                        toast(err.localizedMessage ?: strings.omarchy_install_failed.getString())
                                    }
                            }
                        },
                    )
                }
                if (hasMore && !onlyInstalled) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.6f)),
                            modifier =
                                Modifier.fillMaxWidth().clickable(enabled = !isLoadingMore) {
                                    isLoadingMore = true
                                    scope.launch {
                                        val nextPage = currentPage + 1
                                        val more = themeManager.fetchOmarchyStoreThemes(searchQuery, page = nextPage)
                                        if (more.isNotEmpty()) {
                                            val existingUrls = items.mapTo(mutableSetOf()) { it.repoUrl }
                                            items = items + more.filter { it.repoUrl !in existingUrls }
                                            currentPage = nextPage
                                        }
                                        hasMore = more.size >= 40
                                        isLoadingMore = false
                                    }
                                },
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isLoadingMore) {
                                    TuiProgressBar(
                                        widthChars = 12,
                                        color = OmarchyTokens.Cyan,
                                        showPercent = false,
                                        fontSize = 10.sp,
                                    )
                                } else {
                                    Text(
                                        text = stringResource(strings.omarchy_load_more, currentPage + 1),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Cyan,
                                    )
                                }
                            }
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }

    if (showUrlDialog) {
        InstallThemeUrlDialog(
            onDismiss = { showUrlDialog = false },
            onInstalled = { installedId ->
                showUrlDialog = false
                val newTheme = themeManager.loadedThemes.find { it.id == installedId }
                if (newTheme != null) {
                    val oldTheme = currentTheme.value
                    Settings.theme = newTheme.id
                    Settings.theme_wallpaper = ""
                    scope.launch { Events.publish(AppEvent.ThemeChanged(newTheme, oldTheme)) }
                    toast(strings.omarchy_theme_installed_msg.getFilledString(newTheme.name))
                } else {
                    toast(strings.omarchy_theme_installed_plain.getString())
                }
            },
        )
    }
}

@Composable
private fun FilterChipTui(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = OmarchyTokens.TagShape,
        color = if (selected) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
        border = BorderStroke(1.dp, if (selected) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun OmarchyStoreCard(
    item: OmarchyStoreItem,
    isInstalled: Boolean,
    isActive: Boolean,
    isInstalling: Boolean,
    anyInstalling: Boolean,
    onAction: () -> Unit,
) {
    var preview by remember(item.repoUrl) { mutableStateOf<OmarchyThemePreview?>(null) }
    var bitmap by remember(item.repoUrl) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.repoUrl) {
        val p = themeManager.fetchOmarchyThemePreview(item)
        preview = p
        val imgUrl = p.previewImageUrl
        if (!imgUrl.isNullOrBlank()) {
            bitmap = themeManager.loadPreviewBitmap(imgUrl)
        }
    }

    val termBg = parseSafeColor(preview?.background) ?: OmarchyTokens.PanelBg
    val termFg = parseSafeColor(preview?.foreground) ?: OmarchyTokens.TextPrimary
    val termAccent = parseSafeColor(preview?.accent) ?: OmarchyTokens.Cyan

    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(isActive || isInstalled),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Preview banner (Wallpaper + Mini Terminal)
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(132.dp)
                        .background(termBg)
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier =
                            Modifier.fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f))
                    )
                }

                // Mini TUI window preview
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = termBg.copy(alpha = if (bmp != null) 0.84f else 1f),
                    border = BorderStroke(1.dp, termAccent.copy(alpha = 0.75f)),
                    modifier =
                        Modifier.align(Alignment.Center)
                            .fillMaxWidth(0.86f)
                            .padding(vertical = 14.dp),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(
                                text = "●",
                                color = termAccent,
                                fontSize = 9.sp,
                            )
                            Text(
                                text = "${item.name.lowercase()} — zsh",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = termFg.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "~/omarchy $ neofetch",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = termAccent,
                        )
                        Text(
                            text = "os: ubuntu proot  theme: ${item.id}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = termFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val swatches = preview?.palette.orEmpty()
                        if (swatches.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                swatches.take(8).forEach { hex ->
                                    parseSafeColor(hex)?.let { c ->
                                        Box(
                                            modifier =
                                                Modifier.size(width = 16.dp, height = 8.dp)
                                                    .background(c)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Active / Installed badge
                if (isActive || isInstalled) {
                    Surface(
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.BarBg.copy(alpha = 0.9f),
                        border =
                            BorderStroke(
                                1.dp,
                                if (isActive) OmarchyTokens.Green else OmarchyTokens.Cyan,
                            ),
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    ) {
                        Text(
                            text =
                                if (isActive) stringResource(strings.omarchy_badge_active)
                                else stringResource(strings.omarchy_badge_installed),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isActive) OmarchyTokens.Green else OmarchyTokens.Cyan,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = OmarchyTokens.BorderSubtle)

            // Card footer with metadata + action
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                buildString {
                                    append("@${item.owner}")
                                    if (item.stars > 0) append("  •  ★ ${item.stars}")
                                },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = OmarchyTokens.TagShape,
                        color =
                            when {
                                isActive -> OmarchyTokens.PanelBg
                                isInstalled -> OmarchyTokens.ElevatedBg
                                else -> termAccent.copy(alpha = 0.16f)
                            },
                        border =
                            BorderStroke(
                                1.dp,
                                if (isActive) OmarchyTokens.BorderSubtle else termAccent,
                            ),
                        modifier =
                            Modifier.clickable(enabled = !anyInstalling) { onAction() },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isInstalling) {
                                TuiProgressBar(
                                    widthChars = 8,
                                    color = termAccent,
                                    showPercent = false,
                                    fontSize = 10.sp,
                                )
                            } else {
                                Text(
                                    text =
                                        when {
                                            isActive -> stringResource(strings.omarchy_action_update)
                                            isInstalled -> stringResource(strings.omarchy_action_apply)
                                            else -> stringResource(strings.omarchy_action_install)
                                        },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isActive) OmarchyTokens.TextSecondary else termAccent,
                                )
                            }
                        }
                    }
                }

                if (item.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = OmarchyTokens.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val paletteList = preview?.palette.orEmpty()
                if (paletteList.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        paletteList.forEach { hex ->
                            parseSafeColor(hex)?.let { c ->
                                Box(
                                    modifier =
                                        Modifier.size(14.dp)
                                            .background(c)
                                            .border(1.dp, OmarchyTokens.BorderInactive)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseSafeColor(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return runCatching { Color(hex.toColorInt()) }.getOrNull()
}
