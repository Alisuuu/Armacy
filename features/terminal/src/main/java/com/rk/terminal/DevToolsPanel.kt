package com.rk.terminal

import com.rk.resources.getString
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.rk.activities.terminal.Terminal
import com.rk.build.BuildActivity
import com.rk.build.BuildRunner
import com.rk.build.BuildType
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.io.File
import kotlinx.coroutines.CoroutineScope

enum class ToolStatus(val labelRes: Int, val color: Color) {
    READY(strings.status_ready, OmarchyTokens.Green),
    RUNNING(strings.status_running, OmarchyTokens.Blue),
    AVAILABLE(strings.status_available, OmarchyTokens.Mauve),
    WARNING(strings.status_check, OmarchyTokens.Yellow),
}

data class DevToolItem(
    val id: String,
    val name: String,
    val functionDesc: String,
    val status: ToolStatus,
    val iconRes: Int,
    val actionCommand: String? = null,
)

@Composable
fun DevToolsPanel(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    onRunInTerminal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val projectDir = WorkspaceState.activeProjectDir

    var showPackagesDialog by rememberSaveable { mutableStateOf(false) }
    var gradleStats by remember { mutableStateOf<GradleStorageStats?>(null) }
    var skillPromptCategory by remember { mutableStateOf<String?>(null) }
    var skillPromptText by remember { mutableStateOf("") }
    var selectedAgent by rememberSaveable { mutableStateOf("opencode") }
    var devTab by rememberSaveable { mutableStateOf("all") }

    LaunchedEffect(Unit) {
        gradleStats = StorageCleaner.getGradleStorageStats()
    }

    if (showPackagesDialog) {
        PackagesDialog(
            context = context,
            onDismissRequest = { showPackagesDialog = false },
        )
    }

    if (skillPromptCategory != null) {
        val cat = skillPromptCategory!!
        val skillName =
            when (cat) {
                "App" -> "omarchy-app-builder"
                "Plugin" -> "omarchy-plugin-builder"
                else -> "omarchy-theme-builder"
            }
        AlertDialog(
            onDismissRequest = { skillPromptCategory = null },
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            title = {
                Text(
                    text = "┌─ criar $cat ($skillName)",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(strings.skill_prompt_desc, skillName),
                        style = MaterialTheme.typography.bodySmall,
                        color = OmarchyTokens.TextSecondary,
                    )
                    OutlinedTextField(
                        value = skillPromptText,
                        onValueChange = { skillPromptText = it },
                        label = { Text(stringResource(strings.description_label)) },
                        placeholder = {
                            Text(
                                when (cat) {
                                    "App" -> stringResource(strings.omarchy_devtools_app_hint)
                                    "Plugin" -> stringResource(strings.omarchy_devtools_plugin_hint)
                                    else -> stringResource(strings.omarchy_devtools_theme_hint)
                                }
                            )
                        },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(strings.select_agent_label),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.TextSecondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("opencode", "kilocode", "claude", "codex", "gemini", "cline", "qwen", "copilot", "aider").forEach { ag ->
                            val sel = selectedAgent == ag
                            Surface(
                                onClick = { selectedAgent = ag },
                                shape = OmarchyTokens.TagShape,
                                color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                                border = OmarchyTokens.windowBorder(sel),
                            ) {
                                Text(
                                    text = ag,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val prompt = skillPromptText.trim()
                        val formatRule =
                            when (cat) {
                                "App" -> "IMPORTANTE: crie um app nativo Armacy OWL (.owl) em ~/.config/omarchy-apps/<slug>/app.owl usando a sintaxe OWL de ~/azterm/.alisu/skills/omarchy-app-builder/examples/example-app.owl. NÃO crie Python nem curses."
                                "Plugin" -> "IMPORTANTE: crie um plugin visual Armacy OWL (.owl) em ~/.config/omarchy-apps/<slug>/app.owl ou widget em ~/.config/omarchy-widgets/<slug>/widget.owl (NÃO crie Python/curses)."
                                else -> "IMPORTANTE: crie um tema do Armacy em ~/.config/armacy/themes/<slug>/manifest.json seguindo ~/azterm/.alisu/skills/omarchy-theme-builder/examples/example-theme.json."
                            }
                        val fullPrompt =
                            if (prompt.isNotBlank()) "Use a skill $skillName. $formatRule Pedido: $prompt"
                            else "Use a skill $skillName. $formatRule"
                        skillPromptCategory = null
                        skillPromptText = ""
                        launchToolInNewSession(
                            toolName = selectedAgent,
                            terminalActivity = terminalActivity,
                            coroutineScope = scope,
                            targetDir = projectDir,
                            initialPrompt = fullPrompt,
                        )
                    }
                ) {
                    Text(stringResource(strings.send_agent_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { skillPromptCategory = null }) { Text(stringResource(strings.cancel_btn)) }
            },
        )
    }

    val explorerDir = terminalActivity.explorerPath
    val currentDir =
        explorerDir.takeIf {
            it.isNotBlank() &&
                it != "/sdcard" &&
                it != "/sdcard/" &&
                it != "/storage/emulated/0" &&
                it != "/storage/emulated/0/" &&
                File(it).isDirectory
        } ?: projectDir

    val tools =
        listOf(
            DevToolItem(
                id = "opencode",
                name = "OpenCode",
                functionDesc = stringResource(strings.opencode_desc),
                status = ToolStatus.READY,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "antigravity",
                name = "Antigravity",
                functionDesc = stringResource(strings.antigravity_desc),
                status = ToolStatus.READY,
                iconRes = drawables.auto_fix,
            ),
            DevToolItem(
                id = "claude",
                name = "Claude Code",
                functionDesc = stringResource(strings.claude_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "codex",
                name = "Codex CLI",
                functionDesc = stringResource(strings.codex_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "gemini",
                name = "Gemini CLI",
                functionDesc = stringResource(strings.gemini_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.auto_fix,
            ),
            DevToolItem(
                id = "aider",
                name = "Aider",
                functionDesc = stringResource(strings.aider_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.terminal,
            ),
            DevToolItem(
                id = "goose",
                name = "Goose",
                functionDesc = stringResource(strings.goose_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "kilocode",
                name = "Kilo Code",
                functionDesc = stringResource(strings.kilocode_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "cline",
                name = "Cline CLI",
                functionDesc = stringResource(strings.cline_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "qwen",
                name = "Qwen Code",
                functionDesc = stringResource(strings.qwen_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.auto_fix,
            ),
            DevToolItem(
                id = "copilot",
                name = "GitHub Copilot CLI",
                functionDesc = stringResource(strings.copilot_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "crush",
                name = "Crush",
                functionDesc = stringResource(strings.crush_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.terminal,
            ),
            DevToolItem(
                id = "droid",
                name = "Factory Droid",
                functionDesc = stringResource(strings.droid_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "amp",
                name = "Amp CLI",
                functionDesc = stringResource(strings.amp_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.auto_fix,
            ),
            DevToolItem(
                id = "auggie",
                name = "Auggie (Augment)",
                functionDesc = stringResource(strings.auggie_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.bolt,
            ),
            DevToolItem(
                id = "git",
                name = "Git",
                functionDesc = stringResource(strings.git_desc),
                status = ToolStatus.READY,
                iconRes = drawables.terminal,
                actionCommand = "cd \"$currentDir\" && git status\n",
            ),
            DevToolItem(
                id = "gradle",
                name = "Gradle",
                functionDesc = stringResource(strings.gradle_desc),
                status = ToolStatus.READY,
                iconRes = drawables.build,
                actionCommand = "cd \"$currentDir\" && bash gradlew tasks\n",
            ),
            DevToolItem(
                id = "sdk",
                name = "SDK Manager",
                functionDesc = stringResource(strings.sdk_desc),
                status = ToolStatus.READY,
                iconRes = drawables.settings,
                actionCommand = "echo 'Android SDK:' \$ANDROID_HOME && ls -la /opt/android-sdk\n",
            ),
            DevToolItem(
                id = "linux",
                name = "Linux & Monitor",
                functionDesc = stringResource(strings.sysmon_desc),
                status = ToolStatus.RUNNING,
                iconRes = drawables.terminal,
                actionCommand = "htop || top\n",
            ),
            DevToolItem(
                id = "ssh",
                name = "SSH & Remote",
                functionDesc = stringResource(strings.ssh_desc),
                status = ToolStatus.AVAILABLE,
                iconRes = drawables.server,
                actionCommand = "ssh -V\n",
            ),
        )

    LazyColumn(
        modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                text = "┌─ devtools",
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = OmarchyTokens.Blue,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(strings.devtools_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = OmarchyTokens.TextSecondary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(
                    "all" to "all",
                    "agents" to "agents (15)",
                    "skills" to "skills",
                    "env" to "env & cli",
                ).forEach { (id, lbl) ->
                    val sel = devTab == id
                    Surface(
                        onClick = { devTab = id },
                        shape = OmarchyTokens.TagShape,
                        color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(sel),
                    ) {
                        Text(
                            text = lbl,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (devTab == "all" || devTab == "env") {
        // Card do Monitor Linux
        item {
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(true),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "sysmon ┌─ arm64",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = stringResource(strings.omarchy_online_status),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.Green,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                "CPU",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "${LinuxMonitor.cpuUsagePercent.toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column {
                            Text(
                                "RAM Usada",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                LinuxMonitor.formatMemory(LinuxMonitor.ramUsedBytes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column {
                            Text(
                                stringResource(strings.omarchy_total_ram),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                LinuxMonitor.formatMemory(LinuxMonitor.ramTotalBytes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column {
                            Text(
                                stringResource(strings.omarchy_storage_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                LinuxMonitor.formatMemory(LinuxMonitor.storageUsedBytes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        } // end sysmon (env)
        }

        if (devTab == "all" || devTab == "skills") {
        // ── Skills: criar, testar e compartilhar ─────────────────────────
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(strings.skills_title),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                )
                Spacer(modifier = Modifier.weight(1f))
                val statsText =
                    gradleStats?.let { "gradle ${StorageCleaner.formatBytes(it.totalBytes)} / 2.5GB" }
                        ?: "gradle ..."
                Text(
                    text = statsText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = OmarchyTokens.TextMuted,
                )
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        listOf("App" to OmarchyTokens.Blue, "Plugin" to OmarchyTokens.Mauve, stringResource(strings.omarchy_theme_label) to OmarchyTokens.Cyan)
                            .forEach { (label, accent) ->
                                Surface(
                                    onClick = {
                                        skillPromptText = ""
                                        skillPromptCategory = label
                                    },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "+ $label",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                        )
                                    }
                                }
                            }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            onClick = { BuildActivity.start(context, projectDir, BuildType.DEBUG) },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(strings.test_build),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = OmarchyTokens.Green,
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                val apk =
                                    File(projectDir, "apks/app-debug.apk").takeIf { it.isFile }
                                        ?: File(projectDir, "app/build/outputs/apk/debug/app-debug.apk")
                                            .takeIf { it.isFile }
                                if (apk != null) {
                                    runCatching {
                                        val uri =
                                            FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                apk,
                                            )
                                        val share =
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "application/vnd.android.package-archive"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                        context.startActivity(Intent.createChooser(share, strings.omarchy_share_apk.getString()))
                                    }
                                } else {
                                    val target =
                                        ProjectBackup.resolveProjectRoot(projectDir) ?: File(projectDir)
                                    ProjectActions.openBackup(target)
                                }
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.45f)),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(strings.share_action),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = OmarchyTokens.Yellow,
                                )
                            }
                        }
                    }
                }
            }
        } // end skills
        }

        if (devTab == "all" || devTab == "env") {
        // ── Ambiente & Toolchain ─────────────────────────────────────────
        item {
            Text(
                text = "┌─ ${stringResource(strings.env_toolchain).lowercase()}",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = OmarchyTokens.Blue,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        item {
            val explorerPath = terminalActivity.explorerPath
            val isCustomFolder =
                explorerPath.isNotBlank() &&
                    explorerPath != "/sdcard" &&
                    explorerPath != "/sdcard/" &&
                    explorerPath != "/storage/emulated/0" &&
                    explorerPath != "/storage/emulated/0/"
            val targetFolder = if (isCustomFolder) explorerPath else null
            val service = terminalActivity.sessionBinder?.get()?.getService()
            val statusSessionId = service?.currentSession?.value
            val statusSessionDir = statusSessionId?.let { id -> service.getSessionPwd(id) }
            val statusTarget = targetFolder ?: statusSessionDir

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DrawerActionItem(
                        icon = painterResource(drawables.settings),
                        title = stringResource(strings.configure_all),
                        subtitle = stringResource(strings.configure_all_desc),
                        badge = stringResource(strings.new_tab_badge),
                        badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = {
                            runScriptInNewSession(
                                "Configurar",
                                "python3 \"\$HOME/azterm/.alisu/configurar_projeto.py\" tudo",
                                terminalActivity,
                                scope,
                                targetDir = targetFolder,
                            )
                        },
                    )
                    HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                    DrawerActionItem(
                        icon = painterResource(drawables.android),
                        title = stringResource(strings.toolchain_setup),
                        subtitle = stringResource(strings.toolchain_setup_desc),
                        badge = stringResource(strings.new_tab_badge),
                        badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = {
                            runScriptInNewSession(
                                "Setup Toolchain",
                                "bash \"\$HOME/azterm/.alisu/setup_build_env.sh\"",
                                terminalActivity,
                                scope,
                                targetDir = targetFolder,
                            )
                        },
                    )
                    HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                    DrawerActionItem(
                        icon = painterResource(drawables.info),
                        title = stringResource(strings.config_status),
                        subtitle = stringResource(strings.config_status_desc),
                        badge = stringResource(strings.native_badge),
                        badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = {
                            BuildActivity.start(context, statusTarget, BuildType.DEBUG, BuildRunner.Mode.CHECK)
                        },
                    )
                    HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                    DrawerActionItem(
                        icon = painterResource(drawables.refresh),
                        title = stringResource(strings.fix_adb),
                        subtitle = stringResource(strings.fix_adb_desc),
                        badge = stringResource(strings.new_tab_badge),
                        badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = {
                            runScriptInNewSession(
                                "Fix ADB",
                                "bash \"\$HOME/azterm/.alisu/fix-adb.sh\"",
                                terminalActivity,
                                scope,
                            )
                        },
                    )
                    HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                    DrawerActionItem(
                        icon = painterResource(drawables.manage_search),
                        title = stringResource(strings.installed_programs),
                        subtitle = stringResource(strings.installed_programs_desc),
                        badge = stringResource(strings.native_badge),
                        badgeColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = { showPackagesDialog = true },
                    )
                    HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                    DrawerActionItem(
                        icon = painterResource(drawables.auto_fix),
                        title = stringResource(strings.install_skills),
                        subtitle = stringResource(strings.install_skills_desc),
                        badge = "16 Skills",
                        badgeColor = MaterialTheme.colorScheme.tertiaryContainer,
                        onClick = {
                            runScriptInNewSession(
                                title = com.rk.resources.strings.omarchy_devtools_install_skills.getString(),
                                cmd =
                                    "mkdir -p \"\$HOME/.opencode/skills\" \"\$HOME/.config/opencode/skills\" \"\$HOME/.claude/skills\" \"\$HOME/.codex/skills\" \"\$HOME/.gemini/skills\" 2>/dev/null; " +
                                        "for d in \"\$HOME/.opencode/skills\" \"\$HOME/.config/opencode/skills\" \"\$HOME/.claude/skills\" \"\$HOME/.codex/skills\" \"\$HOME/.gemini/skills\"; do " +
                                        "cp -rf \"\$HOME/azterm/.alisu/skills/\"* \"\$d/\" 2>/dev/null; done; " +
                                        "echo '✔ Skills atualizadas para OpenCode, Claude, Codex, Gemini e Antigravity!'",
                                terminalActivity = terminalActivity,
                                coroutineScope = scope,
                                targetDir = targetFolder,
                            )
                        },
                    )
                }
            }
        } // end env
        }

        val agentIds = setOf("opencode", "antigravity", "claude", "codex", "gemini", "aider", "goose", "kilocode", "cline", "qwen", "copilot", "crush", "droid", "amp", "auggie")
        val agentTools = tools.filter { it.id in agentIds }
        val cliTools = tools.filter { it.id !in agentIds }

        if (devTab == "all" || devTab == "agents") {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "┌─ agents (${agentTools.size})",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Cyan,
                )
            }
            items(agentTools, key = { it.id }) { tool ->
                DevToolCard(
                    item = tool,
                    onClick = { launchToolInNewSession(tool.id, terminalActivity, scope, targetDir = currentDir) },
                )
            }
        }

        if (devTab == "all" || devTab == "env") {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "┌─ cli & sdk (${cliTools.size})",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                )
            }
            items(cliTools, key = { it.id }) { tool ->
                DevToolCard(
                    item = tool,
                    onClick = {
                        if (tool.actionCommand != null) {
                            runScriptInNewSession(
                                title = tool.name,
                                cmd = tool.actionCommand.trim(),
                                terminalActivity = terminalActivity,
                                coroutineScope = scope,
                                targetDir = currentDir,
                            )
                        }
                    },
                )
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}

@Composable
private fun DevToolCard(
    item: DevToolItem,
    onClick: () -> Unit,
) {
    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(false),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = ">",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = OmarchyTokens.Cyan,
            )

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.TextPrimary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "[${stringResource(item.status.labelRes).lowercase()}]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = item.status.color,
                    )
                }
                Text(
                    text = item.functionDesc,
                    fontFamily = FontFamily.Monospace,
                    color = OmarchyTokens.TextSecondary,
                    fontSize = 10.sp,
                )
            }
        }
    }
}
