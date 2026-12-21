package com.rk.terminal

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rk.activities.terminal.Terminal
import com.rk.build.BuildActivity
import com.rk.build.BuildType
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.resources.strings
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Faixa de Ações Rápidas estilo PC/Desktop: Traz as funções essenciais para a barra principal com 1 toque, eliminando a
 * necessidade de dar voltas dentro de menus e gavetas.
 */
@Composable
fun TerminalDesktopRibbon(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    onOpenDrawerTab: (Int) -> Unit,
    onOpenEditor: (File) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    var showServerMenu by remember { mutableStateOf(false) }

    fun sendToTerminal(input: String) {
        val session = terminalView.get()?.mTermSession
        if (session != null) {
            session.write(input)
        } else {
            Toast.makeText(terminalActivity, strings.omarchy_no_active_session.getString(), Toast.LENGTH_SHORT).show()
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 1. Arquivos (Abre Explorador com 1 toque)
            RibbonButton(
                icon = painterResource(drawables.folder),
                label = stringResource(strings.omarchy_files),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = { onOpenDrawerTab(1) },
            )

            // 2. Build APK (1 toque abre a tela de build)
            RibbonButton(
                icon = painterResource(drawables.android),
                label = "Build APK",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = {
                    val path = terminalActivity.explorerPath.ifBlank { null }
                    BuildActivity.start(terminalActivity, path, BuildType.DEBUG)
                },
            )

            // 3. Servidor (Menu rápido de servidores locais)
            RibbonButton(
                icon = painterResource(drawables.server),
                label = stringResource(strings.omarchy_server_btn),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = { showServerMenu = true },
            )

            DropdownMenu(
                expanded = showServerMenu,
                onDismissRequest = { showServerMenu = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(strings.omarchy_start_node_live_3000)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(drawables.bolt),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        showServerMenu = false
                        val currentPath = terminalActivity.explorerPath.ifBlank { "/sdcard" }
                        val binder = terminalActivity.sessionBinder?.get() ?: return@DropdownMenuItem
                        scope.launch {
                            val info =
                                binder.createSession(
                                    "Node Server",
                                    TerminalBackEnd(),
                                    terminalActivity,
                                    cwd = currentPath,
                                )
                            terminalActivity.changeSession(info.id)
                            terminalView
                                .get()
                                ?.mTermSession
                                ?.write("npx serve -l 3000 || npx http-server -p 3000 || python3 -m http.server 3000\n")
                            Toast.makeText(terminalActivity, strings.omarchy_node_started_3000.getString(), Toast.LENGTH_SHORT)
                                .show()
                        }
                    },
                )

                DropdownMenuItem(
                    text = { Text(stringResource(strings.omarchy_start_http_8080)) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(drawables.server),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        showServerMenu = false
                        val currentPath = terminalActivity.explorerPath.ifBlank { "/sdcard" }
                        val binder = terminalActivity.sessionBinder?.get() ?: return@DropdownMenuItem
                        scope.launch {
                            val info =
                                binder.createSession(
                                    "HTTP Server",
                                    TerminalBackEnd(),
                                    terminalActivity,
                                    cwd = currentPath,
                                )
                            terminalActivity.changeSession(info.id)
                            terminalView.get()?.mTermSession?.write("python3 -m http.server 8080\n")
                            Toast.makeText(terminalActivity, strings.omarchy_http_started_8080.getString(), Toast.LENGTH_SHORT)
                                .show()
                        }
                    },
                )
            }

            // 4. Editor de Código
            RibbonButton(
                icon = painterResource(drawables.edit),
                label = "Editor",
                onClick = {
                    val dir = File(terminalActivity.explorerPath.ifBlank { "/sdcard" })
                    val firstCodeFile = dir.listFiles()?.firstOrNull { it.isFile && !it.name.startsWith(".") }
                    if (firstCodeFile != null) {
                        onOpenEditor(firstCodeFile)
                    } else {
                        val newFile = File(dir, "arquivo.txt")
                        onOpenEditor(newFile)
                    }
                },
            )

            // 5. Backup Nativo do Projeto
            RibbonButton(
                icon = painterResource(drawables.save),
                label = "Backup",
                onClick = {
                    val currentPath = terminalActivity.explorerPath.ifBlank { "/sdcard" }
                    val targetDir = File(currentPath)
                    val root = ProjectBackup.resolveProjectRoot(targetDir.absolutePath) ?: targetDir
                    ProjectActions.openBackup(root)
                },
            )

            // 6. Colar da Área de Transferência
            RibbonButton(
                icon = painterResource(drawables.paste),
                label = stringResource(strings.omarchy_paste),
                onClick = {
                    val clipText = clipboard.getText()?.text
                    if (!clipText.isNullOrEmpty()) {
                        sendToTerminal(clipText)
                    } else {
                        Toast.makeText(terminalActivity, strings.omarchy_clipboard_empty.getString(), Toast.LENGTH_SHORT).show()
                    }
                },
            )

            // 7. Limpar Tela (clear)
            RibbonButton(
                icon = painterResource(drawables.refresh),
                label = "Clear",
                onClick = { sendToTerminal("clear\n") },
            )

            // 8. Interromper Processo (Ctrl+C)
            RibbonButton(
                icon = painterResource(drawables.stop),
                label = "Stop (^C)",
                contentColor = MaterialTheme.colorScheme.error,
                onClick = {
                    sendToTerminal("\u0003")
                    Toast.makeText(terminalActivity, "Sinal SIGINT (Ctrl+C) enviado", Toast.LENGTH_SHORT).show()
                },
            )

            // 9. OpenCode / IA
            RibbonButton(
                icon = painterResource(drawables.bolt),
                label = "OpenCode",
                onClick = {
                    val currentPath = terminalActivity.explorerPath.ifBlank { "/sdcard" }
                    val binder = terminalActivity.sessionBinder?.get() ?: return@RibbonButton
                    scope.launch {
                        val info =
                            binder.createSession("OpenCode", TerminalBackEnd(), terminalActivity, cwd = currentPath)
                        terminalActivity.changeSession(info.id)
                        terminalView.get()?.mTermSession?.write("opencode\n")
                    }
                },
            )
        }
    }
}

@Composable
private fun RibbonButton(
    icon: Painter,
    label: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(0.dp),
        color = containerColor,
        modifier = Modifier.height(32.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = contentColor,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
