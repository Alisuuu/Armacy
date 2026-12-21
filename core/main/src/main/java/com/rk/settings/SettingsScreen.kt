package com.rk.settings

import android.widget.Toast
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.rk.App
import com.rk.activities.settings.SettingsRoutes
import com.rk.feature.FeatureRegistry
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.io.File
import kotlinx.coroutines.launch

private data class TuiCategoryItem(
    val label: String,
    val description: String,
    val route: String,
)

@Composable
fun SettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    var backupBusy by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var backupsNonce by remember { mutableIntStateOf(0) }
    val localBackups = remember(backupsNonce) { ArmacyBackupManager.listBackups(context) }

    val importZipLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null || backupBusy) return@rememberLauncherForActivityResult
            backupBusy = true
            backupStatus = context.getString(strings.backup_working)
            scope.launch {
                val res =
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            ArmacyBackupManager.restoreFromZipStream(context, stream).getOrThrow()
                        } ?: error("ZIP stream unavailable")
                    }
                res.onSuccess { count ->
                    runCatching { App.themeManager.indexLocalThemes() }
                    val msg = context.getString(strings.backup_restored_msg, count)
                    backupStatus = "✔ $msg"
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    backupStatus = "✕ ${err.message}"
                    Toast.makeText(context, "Erro: ${err.message}", Toast.LENGTH_LONG).show()
                }
                backupBusy = false
            }
        }

    val categories =
        buildList {
            add(
                TuiCategoryItem(
                    label = stringResource(strings.app),
                    description = stringResource(strings.app_desc),
                    route = SettingsRoutes.AppSettings.route,
                )
            )
            add(
                TuiCategoryItem(
                    label = stringResource(strings.themes),
                    description = stringResource(strings.theme_settings),
                    route = SettingsRoutes.Themes.route,
                )
            )
            add(
                TuiCategoryItem(
                    label = stringResource(strings.keybindings),
                    description = stringResource(strings.keybindings_desc),
                    route = SettingsRoutes.Keybindings.route,
                )
            )
            SettingsRegistry.categories.forEach { cat ->
                add(
                    TuiCategoryItem(
                        label = stringResource(cat.labelRes),
                        description = stringResource(cat.descriptionRes),
                        route = cat.route,
                    )
                )
            }
            if (FeatureRegistry.isEnabled("debug_mode")) {
                add(
                    TuiCategoryItem(
                        label = stringResource(strings.debug_options),
                        description = strings.debug_options_desc.getFilledString(strings.app_name.getString()),
                        route = SettingsRoutes.DeveloperOptions.route,
                    )
                )
            }
        }

    Column(
        modifier =
            Modifier.fillMaxSize()
                .background(OmarchyTokens.VoidBg.copy(alpha = Settings.terminal_bg_opacity.coerceIn(20, 100) / 100f))
                .statusBarsPadding()
                .navigationBarsPadding(),
    ) {
        // ── Top Bar TUI ──────────────────────────────────────────────────────
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .background(OmarchyTokens.BarBg)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = { backDispatcher?.onBackPressed() },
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
            Text(
                text = "◈ ┌─ ${stringResource(strings.settings).lowercase()}",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = OmarchyTokens.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = "tui",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        HorizontalDivider(color = OmarchyTokens.BorderSubtle)

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // ── Brand Box TUI (feito por Alisu) ──────────────────────────────
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(true),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = " ▀▄\n  ▀█▄\n ▄█▀█▄\n█▀   ▀█",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            color = OmarchyTokens.Blue,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(strings.app_name),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                            )
                            Text(
                                text = stringResource(strings.developed_by),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Mauve,
                            )
                            Text(
                                text = "armacy · linux arm64 · zsh · owl",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = OmarchyTokens.TextMuted,
                            )
                        }
                    }
                }
            }

            // ── Backup & Restore ZIP TUI ─────────────────────────────────────
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "┌─ ${stringResource(strings.backup_restore_title)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Green,
                        )
                        Text(
                            text = stringResource(strings.backup_restore_desc),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.TextSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                onClick = {
                                    if (backupBusy) return@Surface
                                    backupBusy = true
                                    backupStatus = context.getString(strings.backup_working)
                                    scope.launch {
                                        ArmacyBackupManager.createFullBackupZip(context)
                                            .onSuccess { out ->
                                                backupsNonce++
                                                val msg = context.getString(strings.backup_created_msg, out.name)
                                                backupStatus = "✔ ${out.absolutePath}"
                                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                            }
                                            .onFailure { err ->
                                                backupStatus = "✕ ${err.message}"
                                                Toast.makeText(context, "Erro: ${err.message}", Toast.LENGTH_LONG).show()
                                            }
                                        backupBusy = false
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text =
                                        if (backupBusy) stringResource(strings.backup_working)
                                        else "[+] ${stringResource(strings.backup_export_zip)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Green,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                )
                            }
                            Surface(
                                onClick = {
                                    if (!backupBusy) {
                                        importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "[↓] ${stringResource(strings.backup_import_zip)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                )
                            }
                        }

                        if (!backupStatus.isNullOrBlank()) {
                            Text(
                                text = backupStatus!!,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = if (backupStatus!!.startsWith("✕")) OmarchyTokens.Red else OmarchyTokens.Cyan,
                            )
                        }

                        if (localBackups.isNotEmpty()) {
                            HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                            localBackups.take(5).forEach { zipFile: File ->
                                val sizeKb = (zipFile.length() / 1024L).coerceAtLeast(1L)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${zipFile.name} (${sizeKb}KB)",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp,
                                        color = OmarchyTokens.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Surface(
                                        onClick = {
                                            if (backupBusy) return@Surface
                                            backupBusy = true
                                            backupStatus = context.getString(strings.backup_working)
                                            scope.launch {
                                                ArmacyBackupManager.restoreFromZipFile(context, zipFile)
                                                    .onSuccess { count ->
                                                        runCatching { App.themeManager.indexLocalThemes() }
                                                        val msg = context.getString(strings.backup_restored_msg, count)
                                                        backupStatus = "✔ $msg"
                                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                    }
                                                    .onFailure { err ->
                                                        backupStatus = "✕ ${err.message}"
                                                    }
                                                backupBusy = false
                                            }
                                        },
                                        shape = OmarchyTokens.TagShape,
                                        color = OmarchyTokens.PanelBg,
                                        border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
                                    ) {
                                        Text(
                                            text = stringResource(strings.backup_restore_btn),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.Blue,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                    Text(
                                        text = "✕",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = OmarchyTokens.Red,
                                        modifier =
                                            Modifier.clickable {
                                                zipFile.delete()
                                                backupsNonce++
                                            }.padding(horizontal = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Lista de Módulos TUI ─────────────────────────────────────────
            item {
                Text(
                    text = "┌─ ${stringResource(strings.settings).lowercase()}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.TextMuted,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }

            itemsIndexed(categories) { idx, cat ->
                val num = String.format("%02d", idx + 1)
                Surface(
                    modifier =
                        Modifier.fillMaxWidth().clickable {
                            navController.navigate(cat.route) { launchSingleTop = true }
                        },
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "[$num]",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Blue,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cat.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.TextPrimary,
                            )
                            if (cat.description.isNotBlank()) {
                                Text(
                                    text = cat.description,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = OmarchyTokens.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(
                            text = "→",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = OmarchyTokens.Cyan,
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
