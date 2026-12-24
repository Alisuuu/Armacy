package com.rk.terminal

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.resources.drawables
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import com.rk.theme.TuiProgressBar
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Estado global (fora da composição) das ações de projeto que moravam na Home: criar app a partir do 0.zip e restaurar
 * backup.
 *
 * Foram retirados da tela Início a pedido do usuário — os gatilhos agora ficam na aba Build ("Criar Projeto Android") e
 * no explorador de arquivos ("Restaurar"), mas os diálogos são renderizados uma única vez no TerminalScreen, então
 * funcionam em qualquer modo.
 */
object ProjectActions {
    var showCreateApp by mutableStateOf(false)
    var newAppName by mutableStateOf("MeuApp")
    var newPackageName by mutableStateOf("com.exemplo.meuapp")
    var newAppVersion by mutableStateOf("1.0.0")
    var newAppTargetDir by mutableStateOf("")

    var showRestore by mutableStateOf(false)
    var restoreTargetDir by mutableStateOf<File?>(null)
    var availableBackups = mutableStateListOf<ProjectBackupItem>()
    var backupToConfirm by mutableStateOf<ProjectBackupItem?>(null)
    var isRestoring by mutableStateOf(false)

    // Backup (pack.py pergunta "O que mudou neste backup?" antes de compactar)
    var showBackup by mutableStateOf(false)
    var backupTargetDir by mutableStateOf<File?>(null)
    var backupChangeDesc by mutableStateOf("")
    var isBackingUp by mutableStateOf(false)

    /** Abre o diálogo de backup do projeto informado (mesma etapa de input do pack.py). */
    fun openBackup(target: File) {
        backupTargetDir = target
        backupChangeDesc = ""
        isBackingUp = false
        showBackup = true
    }

    /** Abre o diálogo de restauração listando os backups do projeto informado. */
    fun openRestore(scope: CoroutineScope, target: File, onEmpty: (String) -> Unit) {
        restoreTargetDir = target
        scope.launch {
            val backupDir = ProjectBackup.resolveBackupDir(target)
            val list = withContext(Dispatchers.IO) { ProjectBackup.listBackups(backupDir) }
            if (list.isEmpty()) {
                onEmpty("Nenhum backup encontrado em ${backupDir.name}/")
            } else {
                availableBackups.clear()
                availableBackups.addAll(list)
                showRestore = true
            }
        }
    }
}

/** Diálogos das ações de projeto — chamado uma vez no TerminalScreen. */
@Composable
fun ProjectActionDialogs(terminalActivity: Terminal, scope: CoroutineScope) {
    val context = LocalContext.current

    // ── Criar Novo App Android a partir do 0.zip ────────────────────────────
    if (ProjectActions.showCreateApp) {
        AlertDialog(
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            onDismissRequest = { ProjectActions.showCreateApp = false },
            title = { Text(stringResource(strings.omarchy_create_android_app_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(strings.omarchy_create_android_app_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = ProjectActions.newAppName,
                        onValueChange = { ProjectActions.newAppName = it },
                        label = { Text(stringResource(strings.omarchy_app_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ProjectActions.newPackageName,
                        onValueChange = { ProjectActions.newPackageName = it },
                        label = { Text(stringResource(strings.omarchy_package_id_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ProjectActions.newAppVersion,
                        onValueChange = { ProjectActions.newAppVersion = it },
                        label = { Text(stringResource(strings.omarchy_version_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ProjectActions.newAppTargetDir,
                        onValueChange = { ProjectActions.newAppTargetDir = it },
                        label = { Text(stringResource(strings.omarchy_target_folder_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = ProjectActions.newAppName.trim().ifBlank { "MeuApp" }
                        val pkg = ProjectActions.newPackageName.trim().ifBlank { "com.exemplo.meuapp" }
                        val ver = ProjectActions.newAppVersion.trim().ifBlank { "1.0.0" }
                        val baseDir = ProjectActions.newAppTargetDir.trim().ifBlank { terminalActivity.explorerPath }
                        val safeDirName = name.replace("[^a-zA-Z0-9_-]".toRegex(), "").ifBlank { "MeuApp" }
                        val targetFolder = File(baseDir, safeDirName)

                        val success =
                            createAppFromTemplate(
                                appName = name,
                                packageName = pkg,
                                appVersion = ver,
                                destDir = targetFolder,
                                context = context,
                            )

                        if (success) {
                            ProjectActions.showCreateApp = false
                            terminalActivity.explorerPath = targetFolder.absolutePath
                            Toast.makeText(context, strings.omarchy_project_created_toast.getFilledString(name), Toast.LENGTH_LONG).show()
                            runScriptInNewSession(
                                title = name,
                                cmd =
                                    "cd \"${targetFolder.absolutePath}\"; echo '=== $name -> ${targetFolder.absolutePath} ==='; ls -la",
                                terminalActivity = terminalActivity,
                                coroutineScope = scope,
                                targetDir = targetFolder.absolutePath,
                            )
                        } else {
                            Toast.makeText(context, strings.omarchy_project_extract_failed.getString(), Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text(strings.omarchy_create_proj_btn.getString())
                }
            },
            dismissButton = {
                TextButton(onClick = { ProjectActions.showCreateApp = false }) { Text(stringResource(strings.cancel)) }
            },
        )
    }

    // ── Backup do projeto (mesma etapa de input do pack.py) ─────────────────
    if (ProjectActions.showBackup && ProjectActions.backupTargetDir != null) {
        val targetDir = ProjectActions.backupTargetDir!!
        AlertDialog(
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            onDismissRequest = { if (!ProjectActions.isBackingUp) ProjectActions.showBackup = false },
            title = { Text(stringResource(strings.omarchy_backup_project_title, targetDir.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(strings.omarchy_backup_project_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = ProjectActions.backupChangeDesc,
                        onValueChange = { ProjectActions.backupChangeDesc = it },
                        label = { Text(stringResource(strings.omarchy_backup_changes_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (ProjectActions.isBackingUp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TuiProgressBar(widthChars = 10, color = OmarchyTokens.Cyan, showPercent = false, fontSize = 10.sp)
                            Text(stringResource(strings.omarchy_compressing_project), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !ProjectActions.isBackingUp,
                    onClick = {
                        val desc = ProjectActions.backupChangeDesc.trim()
                        ProjectActions.isBackingUp = true
                        scope.launch {
                            val res =
                                ProjectBackup.createBackup(
                                    projectRoot = targetDir,
                                    changeDescription = desc.ifBlank { null },
                                )
                            ProjectActions.isBackingUp = false
                            ProjectActions.showBackup = false
                            res.onSuccess { zip ->
                                    Toast.makeText(context, strings.omarchy_backup_created_toast.getFilledString(zip.name), Toast.LENGTH_LONG).show()
                                }
                                .onFailure { err ->
                                    Toast.makeText(context, strings.omarchy_backup_failed_toast.getFilledString(err.message ?: ""), Toast.LENGTH_LONG).show()
                                }
                        }
                    },
                ) {
                    Text(stringResource(strings.omarchy_create_backup_btn))
                }
            },
            dismissButton = {
                if (!ProjectActions.isBackingUp) {
                    TextButton(onClick = { ProjectActions.showBackup = false }) { Text(stringResource(strings.cancel)) }
                }
            },
        )
    }

    // ── Lista de backups para restaurar ─────────────────────────────────────
    if (ProjectActions.showRestore && ProjectActions.restoreTargetDir != null) {
        val targetDir = ProjectActions.restoreTargetDir!!
        AlertDialog(
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            onDismissRequest = { if (!ProjectActions.isRestoring) ProjectActions.showRestore = false },
            title = { Text(strings.omarchy_restore_proj_title.getFilledString(targetDir.name)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(strings.omarchy_choose_backup_restore, targetDir.name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(ProjectActions.availableBackups) { backup ->
                            val dateStr =
                                remember(backup.lastModified) {
                                    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                                        .format(Date(backup.lastModified))
                                }
                            val sizeStr = formatFileSize(backup.sizeBytes)
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier =
                                    Modifier.fillMaxWidth().clickable(enabled = !ProjectActions.isRestoring) {
                                        ProjectActions.backupToConfirm = backup
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = backup.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "$sizeStr • $dateStr",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (!backup.changeDescription.isNullOrBlank()) {
                                            Text(
                                                text = backup.changeDescription,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Icon(
                                        painter = painterResource(drawables.restart),
                                        contentDescription = stringResource(strings.omarchy_restore_btn),
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { ProjectActions.showRestore = false }) { Text(stringResource(strings.omarchy_close)) } },
        )
    }

    // ── Confirmação da restauração ──────────────────────────────────────────
    if (ProjectActions.backupToConfirm != null && ProjectActions.restoreTargetDir != null) {
        val backup = ProjectActions.backupToConfirm!!
        val targetDir = ProjectActions.restoreTargetDir!!
        AlertDialog(
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            onDismissRequest = { if (!ProjectActions.isRestoring) ProjectActions.backupToConfirm = null },
            title = { Text(stringResource(strings.omarchy_confirm_restore_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(strings.omarchy_confirm_restore_question, backup.name))
                    Text(
                        text = stringResource(strings.omarchy_confirm_restore_warning, targetDir.name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (ProjectActions.isRestoring) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 8.dp),
                        ) {
                            TuiProgressBar(widthChars = 10, color = OmarchyTokens.Cyan, showPercent = false, fontSize = 10.sp)
                            Text(stringResource(strings.omarchy_restoring_files), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !ProjectActions.isRestoring,
                    onClick = {
                        ProjectActions.isRestoring = true
                        scope.launch {
                            val result =
                                ProjectBackup.restoreBackup(
                                    projectRoot = targetDir,
                                    backupZip = backup.file,
                                )
                            ProjectActions.isRestoring = false
                            ProjectActions.backupToConfirm = null
                            ProjectActions.showRestore = false
                            result
                                .onSuccess {
                                    Toast.makeText(
                                            context,
                                            strings.omarchy_project_restored_toast.getFilledString(backup.name),
                                            Toast.LENGTH_LONG,
                                        )
                                        .show()
                                }
                                .onFailure { err ->
                                    Toast.makeText(context, strings.omarchy_restore_failed_toast.getFilledString(err.message ?: ""), Toast.LENGTH_LONG)
                                        .show()
                                }
                        }
                    },
                ) {
                    Text(stringResource(strings.omarchy_restore_now_btn), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                if (!ProjectActions.isRestoring) {
                    TextButton(onClick = { ProjectActions.backupToConfirm = null }) {
                        Text(stringResource(strings.cancel))
                    }
                }
            },
        )
    }
}
