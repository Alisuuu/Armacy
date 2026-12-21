package com.rk.terminal

import com.rk.resources.getString
import com.rk.resources.getFilledString
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import com.rk.resources.strings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.file.sandboxHomeDir
import com.rk.resources.drawables
import com.rk.theme.OmarchyTokens
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Painel completo do Explorador de Arquivos exibido nativamente no Workspace (Aba 'Arquivos'): Permite navegar, criar
 * arquivos/pastas, abrir direto no Editor, pré-visualizar HTML e executar no terminal.
 */
@Composable
fun FileExplorerWorkspacePanel(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    onRunInTerminal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var refreshTrigger by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    var showNewFileDialog by remember { mutableStateOf(false) }
    var isCreatingFolder by remember { mutableStateOf(false) }
    var newFileNameInput by remember { mutableStateOf("") }

    var htmlFileToPreview by remember { mutableStateOf<File?>(null) }
    var fileToRename by remember { mutableStateOf<File?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var fileDetails by remember { mutableStateOf<File?>(null) }
    var copiedFileToPaste by remember { mutableStateOf<File?>(null) }

    val currentPath =
        if (terminalActivity.explorerPath.isNotBlank()) {
            terminalActivity.explorerPath
        } else {
            WorkspaceState.activeProjectDir
        }
    val currentDir = remember(currentPath) { File(currentPath) }

    var allFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(currentPath, refreshTrigger) {
        val loaded =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                        val list = currentDir.listFiles()?.toList() ?: emptyList()
                        list.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                    }
                    .getOrDefault(emptyList())
            }
        allFiles = loaded
    }

    val filesList =
        remember(allFiles, searchQuery) {
            if (searchQuery.isBlank()) allFiles
            else allFiles.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }

    // Modal de Criação de Arquivo / Pasta
    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = {
                Text(
                    text = if (isCreatingFolder) stringResource(strings.omarchy_create_new_folder) else stringResource(strings.omarchy_create_new_file),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = newFileNameInput,
                        onValueChange = { newFileNameInput = it },
                        label = { Text(if (isCreatingFolder) stringResource(strings.omarchy_folder_name_label) else stringResource(strings.omarchy_file_name_example)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newFileNameInput.trim()
                        if (name.isNotEmpty()) {
                            val target = File(currentDir, name)
                            val ok =
                                if (isCreatingFolder) target.mkdirs()
                                else runCatching { target.createNewFile() }.getOrDefault(false)
                            if (ok) {
                                Toast.makeText(context, strings.omarchy_created_success.getString(), Toast.LENGTH_SHORT).show()
                                refreshTrigger++
                                if (!isCreatingFolder) {
                                    WorkspaceState.currentEditorFile = target
                                    WorkspaceState.currentMode = WorkspaceMode.EDITOR
                                }
                            } else {
                                Toast.makeText(context, com.rk.resources.strings.omarchy_failed_create.getString(), Toast.LENGTH_SHORT).show()
                            }
                        }
                        showNewFileDialog = false
                    }
                ) {
                    Text(stringResource(strings.omarchy_create_btn))
                }
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false }) { Text(com.rk.resources.strings.omarchy_cancel_btn.getString()) } },
        )
    }

    // Modal HTML Preview (Omarchy Web Studio)
    if (htmlFileToPreview != null) {
        HtmlPreviewDialog(
            file = htmlFileToPreview!!,
            context = context,
            onDismissRequest = { htmlFileToPreview = null },
            onOpenInEditor = { f ->
                WorkspaceState.currentEditorFile = f
                WorkspaceState.currentMode = WorkspaceMode.EDITOR
            },
        )
    }

    // Modal de Renomear arquivo/pasta
    if (fileToRename != null) {
        val target = fileToRename!!
        AlertDialog(
            onDismissRequest = {
                hideSoftKeyboard(context)
                fileToRename = null
            },
            title = {
                Text(
                    if (target.isDirectory) stringResource(strings.rename_folder)
                    else stringResource(strings.rename_file),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text(com.rk.resources.strings.omarchy_new_name.getString()) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newName = renameInput.trim()
                        if (newName.isNotBlank() && newName != target.name) {
                            val dest = File(target.parentFile, newName)
                            val ok = target.renameTo(dest)
                            if (ok) {
                                Toast.makeText(context, "Renomeado com sucesso", Toast.LENGTH_SHORT).show()
                                refreshTrigger++
                            } else {
                                Toast.makeText(context, com.rk.resources.strings.omarchy_failed_rename.getString(), Toast.LENGTH_SHORT).show()
                            }
                        }
                        hideSoftKeyboard(context)
                        fileToRename = null
                    }
                ) {
                    Text(stringResource(strings.rename_btn))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        hideSoftKeyboard(context)
                        fileToRename = null
                    }
                ) {
                    Text(stringResource(strings.cancel_btn))
                }
            },
        )
    }

    // Modal de Propriedades do arquivo/pasta
    if (fileDetails != null) {
        val target = fileDetails!!
        val dateStr =
            remember(target.lastModified()) {
                java.text
                    .SimpleDateFormat("dd/MM/yyyy HH:mm:ss", java.util.Locale.getDefault())
                    .format(java.util.Date(target.lastModified()))
            }
        AlertDialog(
            onDismissRequest = { fileDetails = null },
            title = {
                Text(
                    if (target.isDirectory) stringResource(strings.omarchy_folder_props_title) else stringResource(strings.omarchy_file_props_title),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(strings.omarchy_prop_name, target.name), fontWeight = FontWeight.Bold)
                    Text(stringResource(strings.omarchy_prop_path, target.absolutePath), style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = if (target.isDirectory) stringResource(strings.omarchy_prop_type_folder) else stringResource(strings.omarchy_prop_size_bytes, target.length()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(com.rk.resources.strings.omarchy_last_modified.getFilledString(dateStr), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { fileDetails = null }) { Text(stringResource(strings.close_btn)) } },
        )
    }

    val isLandscape =
        androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val bgAlpha = com.rk.settings.Settings.terminal_bg_opacity.coerceIn(20, 100) / 100f
    Column(modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg.copy(alpha = bgAlpha))) {
        // ── 1. Barra de Atalhos Rápidos ──────────────────────────────────────
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            fun navigateTo(path: String) {
                terminalActivity.explorerPath = path
                WorkspaceState.updateProjectContext(path)
            }
            listOf(
                    "sdcard" to "/sdcard",
                    "download" to "/sdcard/Download",
                    "projeto" to "/sdcard/Download/dev/azterm/projeto",
                    "linux /" to com.rk.file.sandboxDir().absolutePath,
                    "linux ~" to sandboxHomeDir().absolutePath,
                    ".config" to sandboxHomeDir().resolve(".config").absolutePath,
                )
                .forEach { (label, target) ->
                    Surface(
                        onClick = { navigateTo(target) },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(currentPath == target),
                    ) {
                        Text(
                            text = label,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            color = if (currentPath == target) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                }
        }

        // ── 2. Barra de Navegação e Endereço ──────────────────────────────────
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            shape = OmarchyTokens.WindowShape,
            color = OmarchyTokens.WindowBg,
            border = OmarchyTokens.windowBorder(false),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val parent = currentDir.parentFile
                IconButton(
                    onClick = {
                        if (parent != null && parent.canRead()) {
                            terminalActivity.explorerPath = parent.absolutePath
                            WorkspaceState.updateProjectContext(parent.absolutePath)
                        }
                    },
                    enabled = parent != null,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(strings.omarchy_up_folder),
                        modifier = Modifier.size(18.dp),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLandscape) currentPath else currentDir.name.ifBlank { "/" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!isLandscape) {
                        Text(
                            text = currentPath,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (isLandscape) {
                    Surface(
                        onClick = {
                            onRunInTerminal("cd \"$currentPath\"\n")
                            WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                        },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = OmarchyTokens.windowBorder(false),
                    ) {
                        Text(
                            text = "> cd",
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }

                // Novo Arquivo
                IconButton(
                    onClick = {
                        isCreatingFolder = false
                        newFileNameInput = ""
                        showNewFileDialog = true
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(drawables.file),
                        contentDescription = com.rk.resources.strings.omarchy_new_file.getString(),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                // Nova Pasta
                IconButton(
                    onClick = {
                        isCreatingFolder = true
                        newFileNameInput = ""
                        showNewFileDialog = true
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(drawables.folder),
                        contentDescription = com.rk.resources.strings.omarchy_new_folder.getString(),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                // Atualizar
                IconButton(
                    onClick = { refreshTrigger++ },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        painter = painterResource(drawables.refresh),
                        contentDescription = com.rk.resources.strings.omarchy_refresh.getString(),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // ── 3. Ações Rápidas da Pasta (cd Aqui, Backup ZIP) ─────────────────
        if (!isLandscape) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = {
                        onRunInTerminal("cd \"$currentPath\"\n")
                        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                    },
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                ) {
                    Text(
                        text = stringResource(strings.omarchy_cd_here),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Cyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                Surface(
                    onClick = {
                        val root = ProjectBackup.resolveProjectRoot(currentDir.absolutePath) ?: currentDir
                        ProjectActions.openBackup(root)
                    },
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                ) {
                    Text(
                        text = "+ backup zip",
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Blue,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // Colar arquivo copiado (área de transferência interna do explorador)
        if (copiedFileToPaste != null) {
            val fileToPaste = copiedFileToPaste!!
            Surface(
                modifier =
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).clickable {
                        val dest = File(currentDir, fileToPaste.name)
                        val ok = runCatching {
                            if (fileToPaste.isDirectory) {
                                fileToPaste.copyRecursively(dest, overwrite = true)
                            } else {
                                fileToPaste.copyTo(dest, overwrite = true)
                                true
                            }
                        }
                            .getOrDefault(false)

                        if (ok) {
                            Toast.makeText(context, strings.omarchy_copied_success.getString(), Toast.LENGTH_SHORT).show()
                            refreshTrigger++
                            copiedFileToPaste = null
                        } else {
                            Toast.makeText(context, com.rk.resources.strings.omarchy_failed_paste.getString(), Toast.LENGTH_SHORT).show()
                        }
                    },
                shape = RoundedCornerShape(0.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = com.rk.resources.strings.omarchy_paste_into_folder.getFilledString(fileToPaste.name),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { copiedFileToPaste = null }) {
                        Text(com.rk.resources.strings.omarchy_cancel_btn.getString(), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // ── 4. Lista de Arquivos e Pastas ────────────────────────────────────
        if (filesList.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(strings.empty_folder_msg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filesList, key = { it.absolutePath }) { file ->
                    FileExplorerItemRow(
                        file = file,
                        onOpenFolder = { targetFolder ->
                            terminalActivity.explorerPath = targetFolder.absolutePath
                            WorkspaceState.updateProjectContext(targetFolder.absolutePath)
                        },
                        onEditFile = { targetFile ->
                            WorkspaceState.currentEditorFile = targetFile
                            WorkspaceState.currentMode = WorkspaceMode.EDITOR
                        },
                        onPreviewHtml = { targetHtml ->
                            WorkspaceState.currentWebFile = targetHtml
                            WorkspaceState.currentWebUrl = "file://${targetHtml.absolutePath}"
                            TilingManager.focusOrOpenSingle(WorkspaceMode.WEB)
                        },
                        onShowDetails = { targetFile -> fileDetails = targetFile },
                        onRunScript = { title, cmd, targetDir ->
                            onRunInTerminal("cd \"$targetDir\" && $cmd\n")
                            if (!cmd.contains("DISPLAY=:1") && !WorkspaceState.showX11Display) {
                                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                            }
                        },
                        onZipItem = { targetFile ->
                            scope.launch {
                                Toast.makeText(context, "Compactando ${targetFile.name}...", Toast.LENGTH_SHORT).show()
                                val destZip =
                                    File(targetFile.parentFile ?: currentDir, "${targetFile.nameWithoutExtension}.zip")
                                ProjectBackup.compressToZip(targetFile, destZip)
                                    .onSuccess { zip ->
                                        Toast.makeText(
                                                context,
                                                "✔ Compactado: ${zip.name} (${zip.length()} bytes)",
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                        refreshTrigger++
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, com.rk.resources.strings.omarchy_err_zip.getFilledString(err.message ?: ""), Toast.LENGTH_SHORT)
                                            .show()
                                    }
                            }
                        },
                        onExtractZip = { zipFile ->
                            scope.launch {
                                Toast.makeText(context, "Extraindo ${zipFile.name}...", Toast.LENGTH_SHORT).show()
                                val destDir = zipFile.parentFile ?: currentDir
                                ProjectBackup.extractZipToDir(zipFile, destDir)
                                    .onSuccess { count ->
                                        Toast.makeText(
                                                context,
                                                com.rk.resources.strings.omarchy_unzip_done.getFilledString(count),
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                        refreshTrigger++
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, com.rk.resources.strings.omarchy_err_unzip.getFilledString(err.message ?: ""), Toast.LENGTH_SHORT)
                                            .show()
                                    }
                            }
                        },
                        onOpenInTerminal = { targetFile ->
                            val folder =
                                if (targetFile.isDirectory) targetFile.absolutePath
                                else targetFile.parentFile?.absolutePath ?: currentPath
                            onRunInTerminal("cd \"$folder\"\n")
                            WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                        },
                        onOpenOpenCode = { targetFile ->
                            launchToolInNewSession(
                                "opencode",
                                terminalActivity,
                                scope,
                                targetDir = targetFile.absolutePath,
                            )
                        },
                        onOpenAntigravity = { targetFile ->
                            launchToolInNewSession(
                                "antigravity",
                                terminalActivity,
                                scope,
                                targetDir = targetFile.absolutePath,
                            )
                        },
                        onOpenNewTerminal = { targetFile ->
                            launchToolInNewSession(
                                "terminal",
                                terminalActivity,
                                scope,
                                targetDir = targetFile.absolutePath,
                            )
                        },
                        onCopyPath = { targetFile ->
                            val clipboard =
                                context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("path", targetFile.absolutePath)
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, "Caminho copiado", Toast.LENGTH_SHORT).show()
                        },
                        onCopyFile = { targetFile ->
                            copiedFileToPaste = targetFile
                            Toast.makeText(
                                    context,
                                    com.rk.resources.strings.omarchy_file_copied_hint.getString(),
                                    Toast.LENGTH_LONG,
                                )
                                .show()
                        },
                        onRename = { targetFile ->
                            fileToRename = targetFile
                            renameInput = targetFile.name
                        },
                        onDelete = { targetFile ->
                            val ok = if (targetFile.isDirectory) targetFile.deleteRecursively() else targetFile.delete()
                            if (ok) {
                                Toast.makeText(context, com.rk.resources.strings.omarchy_deleted_item.getFilledString(targetFile.name), Toast.LENGTH_SHORT).show()
                                refreshTrigger++
                            } else {
                                Toast.makeText(context, com.rk.resources.strings.omarchy_failed_delete.getString(), Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}
