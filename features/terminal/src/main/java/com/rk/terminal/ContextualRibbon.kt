package com.rk.terminal

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.build.BuildActivity
import com.rk.build.BuildRunner
import com.rk.build.BuildType
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.terminal.design.DesignMode
import com.rk.terminal.design.DesignState
import com.rk.theme.OmarchyTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Barra de ferramentas contextual inteligente: Adapta dinamicamente seus atalhos e botões de acordo com o modo atual
 * (Terminal, Build, Editor, etc.), garantindo ergonomia máxima sem poluir a interface.
 */
@Composable
fun ContextualRibbon(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    onOpenLogs: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current

    fun sendToTerminal(input: String) {
        val session = terminalView.get()?.mTermSession
        if (session != null) {
            session.write(input)
        } else {
            Toast.makeText(terminalActivity, strings.omarchy_no_active_session.getString(), Toast.LENGTH_SHORT).show()
        }
    }

    // No terminal em modo normal, remove completamente a faixa superior de atalhos (esc, tab, etc.)
    // dando 100% de espaço limpo para o terminal e evitando atalhos redundantes no topo.
    // A tela inicial (Home) também fica sem a faixa: ela já lista todas as ações.
    if (WorkspaceState.currentMode == WorkspaceMode.HOME) {
        return
    }
    if (WorkspaceState.currentMode == WorkspaceMode.TERMINAL && !WorkspaceState.isSplitMode) {
        return
    }

    Surface(
        color = OmarchyTokens.BarBg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
            when (WorkspaceState.currentMode) {
                WorkspaceMode.HOME -> {
                    // Tela inicial: sem atalhos contextuais (o retorno é o early-return acima).
                }

                WorkspaceMode.TERMINAL -> {
                    ActionChip(
                        icon = painterResource(drawables.refresh),
                        label = stringResource(strings.omarchy_close_split),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        WorkspaceState.isSplitMode = false
                    }
                }

                WorkspaceMode.BUILD -> {
                    val buildStatus = BuildRunner.status.value
                    if (buildStatus == BuildRunner.Status.RUNNING) {
                        ActionChip(
                            icon = painterResource(drawables.close),
                            label = "Cancelar",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ) {
                            BuildRunner.cancel()
                        }
                    }

                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = stringResource(strings.omarchy_live_logs),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        val path = terminalActivity.explorerPath.ifBlank { null }
                        BuildActivity.start(terminalActivity, path, BuildType.DEBUG)
                    }

                    ActionChip(
                        icon = painterResource(drawables.refresh),
                        label = stringResource(strings.omarchy_clear_gradle_cache),
                    ) {
                        scope.launch {
                            val target = WorkspaceState.activeProjectDir
                            val res =
                                StorageCleaner.cleanDeepStorage(
                                    projectDir = java.io.File(target),
                                    cleanProjectBuild = true,
                                    context = terminalActivity,
                                    cleanExtraCaches = true,
                                )
                            Toast.makeText(
                                    terminalActivity,
                                    terminalActivity.getString(
                                        com.rk.resources.strings.storage_freed_toast,
                                        StorageCleaner.formatBytes(res.bytesFreed),
                                    ),
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        }
                    }

                    val apk = WorkspaceState.lastBuildRecord?.outputApkName
                    if (!apk.isNullOrBlank()) {
                        ActionChip(
                            icon = painterResource(drawables.apk_document),
                            label = "Instalar APK ($apk)",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            val file = java.io.File(WorkspaceState.activeProjectDir, "app/build/outputs/apk/debug/$apk")
                            if (file.exists()) {
                                com.rk.build.BuildActivity.installApk(terminalActivity, file)
                            } else {
                                Toast.makeText(
                                        terminalActivity,
                                        strings.omarchy_apk_default_missing.getString(),
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            }
                        }
                    }

                    ActionChip(
                        icon = painterResource(drawables.bolt),
                        label = stringResource(strings.omarchy_ai_diag),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    ) {
                        launchToolInNewSession(
                            "opencode",
                            terminalActivity,
                            scope,
                            targetDir = WorkspaceState.activeProjectDir,
                        )
                    }
                }

                WorkspaceMode.EDITOR -> {
                    ActionChip(
                        icon = painterResource(drawables.save),
                        label = stringResource(strings.omarchy_save_btn),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        // O EmbeddedTextEditor lida com o save automático, mas podemos disparar
                        Toast.makeText(terminalActivity, strings.omarchy_file_updated.getString(), Toast.LENGTH_SHORT).show()
                    }

                    ActionChip(
                        icon = painterResource(drawables.refresh),
                        label = if (WorkspaceState.isSplitMode) stringResource(strings.omarchy_close_split) else stringResource(strings.omarchy_split_terminal),
                        containerColor =
                            if (WorkspaceState.isSplitMode) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        WorkspaceState.isSplitMode = !WorkspaceState.isSplitMode
                    }

                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = stringResource(strings.omarchy_back_to_terminal),
                    ) {
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    }
                }

                WorkspaceMode.FILES -> {
                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = "Ir no Terminal (cd)",
                    ) {
                        val path = terminalActivity.explorerPath
                        if (path.isNotBlank()) {
                            sendToTerminal("cd \"$path\"\n")
                            WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                        }
                    }

                    ActionChip(
                        icon = painterResource(drawables.archive),
                        label = "Backup ZIP",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        val path = terminalActivity.explorerPath.ifBlank { WorkspaceState.activeProjectDir }
                        val targetFile = java.io.File(path)
                        val root = ProjectBackup.resolveProjectRoot(targetFile.absolutePath) ?: targetFile
                        ProjectActions.openBackup(root)
                    }

                    ActionChip(
                        icon = painterResource(drawables.server),
                        label = stringResource(strings.omarchy_node_server_3000),
                    ) {
                        sendToTerminal("npx serve -l 3000 .\n")
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    }
                }

                WorkspaceMode.DESIGN -> {
                    DesignMode.entries.forEach { m ->
                        ActionChip(
                            icon =
                                painterResource(
                                    when (m) {
                                        DesignMode.DESIGN -> drawables.select
                                        DesignMode.CODE -> drawables.xml
                                        DesignMode.PREVIEW -> drawables.eye
                                    }
                                ),
                            label =
                                when (m) {
                                    DesignMode.DESIGN -> "Design"
                                    DesignMode.CODE -> stringResource(strings.omarchy_design_code)
                                    DesignMode.PREVIEW -> stringResource(strings.omarchy_design_preview)
                                },
                            containerColor =
                                if (DesignState.mode == m) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                        ) {
                            DesignState.mode = m
                        }
                    }

                    ActionChip(
                        icon = painterResource(drawables.refresh),
                        label = stringResource(strings.omarchy_refresh_preview),
                    ) {
                        DesignState.reloadTick++
                    }
                }

                WorkspaceMode.GUI -> {
                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = "Terminal",
                    ) {
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    }
                }

                WorkspaceMode.STORE -> {
                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = "Terminal",
                    ) {
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    }
                }

                WorkspaceMode.WEB -> {
                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = "Terminal",
                    ) {
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    }
                }

                WorkspaceMode.DEVTOOLS -> {
                    ActionChip(
                        icon = painterResource(drawables.bolt),
                        label = "OpenCode",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        launchToolInNewSession(
                            "opencode",
                            terminalActivity,
                            scope,
                            targetDir = WorkspaceState.activeProjectDir,
                        )
                    }

                    ActionChip(
                        icon = painterResource(drawables.auto_fix),
                        label = "Antigravity",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        launchToolInNewSession(
                            "antigravity",
                            terminalActivity,
                            scope,
                            targetDir = WorkspaceState.activeProjectDir,
                        )
                    }

                    ActionChip(
                        icon = painterResource(drawables.terminal),
                        label = "Git Status",
                    ) {
                        sendToTerminal("git status\n")
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderSubtle)
        }
    }
}
}

@Composable
private fun ActionChip(
    icon: Painter,
    label: String,
    containerColor: Color = OmarchyTokens.WindowBg,
    contentColor: Color = OmarchyTokens.TextPrimary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = OmarchyTokens.TagShape,
        color = containerColor,
        border = BorderStroke(1.dp, OmarchyTokens.BorderInactive),
        modifier = Modifier.height(26.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = contentColor,
            )
            Spacer(modifier = Modifier.size(5.dp))
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
            )
        }
    }
}
