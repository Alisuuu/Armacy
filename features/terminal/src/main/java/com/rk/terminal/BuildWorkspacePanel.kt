package com.rk.terminal

import android.widget.Toast
import androidx.compose.ui.res.stringResource
import com.rk.resources.getFilledString
import com.rk.resources.strings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.build.BuildActivity
import com.rk.build.BuildRunner
import com.rk.build.BuildType
import com.rk.build.LogLevel
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.theme.OmarchyTokens
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Painel completo de Compilação, Gradle e Diagnóstico no Workspace: Contém o card "Última Compilação", categorias
 * organizadas (Projeto, Compilação, Gradle, Diagnóstico) e integração com Diagnóstico de IA (OpenCode).
 */
@Composable
fun BuildWorkspacePanel(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    onRunInTerminal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val projectDir = WorkspaceState.activeProjectDir
    val lastRecord = WorkspaceState.lastBuildRecord
    var showProjectsDialog by remember { mutableStateOf(false) }
    var envReport by remember { mutableStateOf<EnvironmentStorageReport?>(null) }
    var isCleaningStorage by remember { mutableStateOf(false) }
    var taskSearch by remember { mutableStateOf("") }
    var pendingBuildType by remember { mutableStateOf<BuildType?>(null) }

    fun launchBuildGuarded(type: BuildType) {
        if (GradleMonitor.isAnyBuildRunning && BuildRunner.status.value != BuildRunner.Status.RUNNING) {
            pendingBuildType = type
        } else {
            BuildActivity.start(context, projectDir, type)
        }
    }

    LaunchedEffect(Unit) {
        terminalActivity.sessionBinder?.get()?.getService()?.let { GradleMonitor.attachSessionService(it) }
        GradleMonitor.startMonitoring()
        envReport = StorageCleaner.analyzeEnvironmentStorage(context)
    }

    if (showProjectsDialog) {
        ProjectsListDialog(
            terminalActivity = terminalActivity,
            context = context,
            onDismissRequest = { showProjectsDialog = false },
            onSelectProject = { proj ->
                WorkspaceState.updateProjectContext(proj.path)
                terminalActivity.explorerPath = proj.path
                onRunInTerminal("cd \"${proj.path}\"\n")
                Toast.makeText(context, strings.omarchy_project_selected_toast.getFilledString(proj.name), Toast.LENGTH_SHORT).show()
            },
        )
    }

    pendingBuildType?.let { targetType ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingBuildType = null },
            title = {
                Text(
                    text = "Gradle em uso (${GradleMonitor.externalOwner ?: "outro programa"})",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                val projInfo = GradleMonitor.externalProjectDir?.let { "\nProjeto: $it" } ?: ""
                Text(
                    text = "Já existe um build Gradle ativo em outro processo.$projInfo\n\nRodar dois builds ao mesmo tempo pode causar erro de lock ou falta de RAM.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        pendingBuildType = null
                        GradleMonitor.stopAllGradle()
                        BuildActivity.start(context, projectDir, targetType)
                    },
                ) {
                    Text("Encerrar outro e iniciar", color = OmarchyTokens.Yellow)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.material3.TextButton(onClick = { pendingBuildType = null }) {
                        Text(stringResource(strings.omarchy_cancel_btn))
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            pendingBuildType = null
                            BuildActivity.start(context, projectDir, targetType)
                        },
                    ) {
                        Text("Iniciar assim mesmo", color = OmarchyTokens.Cyan)
                    }
                }
            },
        )
    }

    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .background(OmarchyTokens.VoidBg)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── CARD: CONTROLE AO VIVO DO GRADLE (TUI) ───────────────────────────
        item {
            GradleTuiStatusCard(
                terminalActivity = terminalActivity,
                projectDir = projectDir,
                onOpenTerminal = { sessionId ->
                    if (sessionId != null) {
                        scope.launch { runCatching { terminalActivity.changeSession(sessionId) } }
                    }
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                },
            )
        }

        // ── CARD: MONITOR DE ARMAZENAMENTO GRADLE ────────────────────────────
        item {
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "┌─ ${stringResource(strings.storage_env_title)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val report = envReport
                            Text(
                                text =
                                    if (report != null) {
                                        stringResource(
                                            strings.storage_summary,
                                            StorageCleaner.formatBytes(report.totalEnvBytes),
                                            StorageCleaner.formatBytes(report.deviceFreeBytes),
                                            StorageCleaner.formatBytes(report.deviceTotalBytes),
                                        )
                                    } else {
                                        stringResource(strings.storage_calculating)
                                    },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                color = OmarchyTokens.TextSecondary,
                            )
                        }
                        Surface(
                            onClick = {
                                if (!isCleaningStorage) {
                                    isCleaningStorage = true
                                    scope.launch {
                                        val res =
                                            StorageCleaner.cleanDeepStorage(
                                                projectDir = File(projectDir),
                                                cleanProjectBuild = true,
                                                context = context,
                                                cleanExtraCaches = true,
                                            )
                                        envReport = StorageCleaner.analyzeEnvironmentStorage(context)
                                        isCleaningStorage = false
                                        Toast.makeText(
                                                context,
                                                strings.storage_freed_toast.getFilledString(
                                                    StorageCleaner.formatBytes(res.bytesFreed),
                                                ),
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    }
                                }
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Blue),
                        ) {
                            Text(
                                text = stringResource(strings.storage_clean_all),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Blue,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }

                    val report = envReport
                    if (report != null && report.categories.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            report.categories.forEach { cat ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${stringResource(cat.labelRes)}: ${StorageCleaner.formatBytes(cat.bytes)}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color =
                                            if (cat.bytes >= 1024L * 1024 * 1024) OmarchyTokens.Yellow
                                            else OmarchyTokens.TextMuted,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (cat.cleanable) {
                                        Surface(
                                            onClick = {
                                                if (!isCleaningStorage) {
                                                    isCleaningStorage = true
                                                    scope.launch {
                                                        val freed =
                                                            StorageCleaner.cleanCategory(
                                                                cat.id,
                                                                context,
                                                                File(projectDir),
                                                            )
                                                        envReport = StorageCleaner.analyzeEnvironmentStorage(context)
                                                        isCleaningStorage = false
                                                        Toast.makeText(
                                                                context,
                                                                strings.storage_freed_toast.getFilledString(
                                                                    StorageCleaner.formatBytes(freed),
                                                                ),
                                                                Toast.LENGTH_SHORT,
                                                            )
                                                            .show()
                                                    }
                                                }
                                            },
                                            shape = OmarchyTokens.TagShape,
                                            color = OmarchyTokens.VoidBg,
                                            border = BorderStroke(1.dp, OmarchyTokens.BorderSubtle),
                                        ) {
                                            Text(
                                                text = stringResource(strings.omarchy_clean_btn),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 9.5.sp,
                                                color = OmarchyTokens.Cyan,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                if (cat.id == "workspaces" && report.workspaceEntries.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        report.workspaceEntries.take(5).forEach { ws ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = "└─ ${ws.name}: ${StorageCleaner.formatBytes(ws.bytes)}",
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 9.5.sp,
                                                    color = OmarchyTokens.TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Surface(
                                                    onClick = {
                                                        if (!isCleaningStorage) {
                                                            isCleaningStorage = true
                                                            scope.launch {
                                                                val f = File(ws.path)
                                                                val sz = StorageCleaner.dirSize(f)
                                                                val deleted = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                                    runCatching { f.deleteRecursively() }.getOrDefault(false)
                                                                }
                                                                envReport = StorageCleaner.analyzeEnvironmentStorage(context)
                                                                isCleaningStorage = false
                                                                Toast.makeText(
                                                                        context,
                                                                        strings.storage_freed_toast.getFilledString(
                                                                            StorageCleaner.formatBytes(if (deleted) sz else 0L),
                                                                        ),
                                                                        Toast.LENGTH_SHORT,
                                                                    )
                                                                    .show()
                                                            }
                                                        }
                                                    },
                                                    shape = OmarchyTokens.TagShape,
                                                    color = OmarchyTokens.VoidBg,
                                                    border = BorderStroke(1.dp, OmarchyTokens.BorderSubtle),
                                                ) {
                                                    Text(
                                                        text = "×",
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 9.5.sp,
                                                        color = OmarchyTokens.Red,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // ── CARD: ÚLTIMA COMPILAÇÃO ──────────────────────────────────────────
        item {
            LastBuildCard(
                record = lastRecord,
                onInstall = { record ->
                    val apkFile =
                        File(
                            record.projectPath,
                            "app/build/outputs/apk/debug/${record.outputApkName ?: "app-debug.apk"}",
                        )
                    if (apkFile.exists()) {
                        BuildActivity.installApk(context, apkFile)
                    } else {
                        Toast.makeText(context, strings.omarchy_apk_default_missing.getString(), Toast.LENGTH_SHORT).show()
                    }
                },
                onViewLogs = { BuildActivity.start(context, projectDir, BuildType.DEBUG, openLogsOnly = true) },
                onAiDiagnose = { launchToolInNewSession("opencode", terminalActivity, scope, targetDir = projectDir) },
            )
        }

        // ── 1. PROJETO ───────────────────────────────────────────────────────
        item {
            SectionHeader(title = stringResource(strings.omarchy_project_hdr))
            BuildCardGroup {
                BuildItemRow(
                    icon = painterResource(drawables.add),
                    title = stringResource(strings.omarchy_create_android_proj),
                    subtitle = stringResource(strings.omarchy_create_android_proj_sub),
                    badge = stringResource(strings.omarchy_new_badge),
                    badgeColor = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    ProjectActions.newAppTargetDir = projectDir
                    ProjectActions.showCreateApp = true
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.restart),
                    title = stringResource(strings.omarchy_restore_proj),
                    subtitle = stringResource(strings.omarchy_restore_proj_sub),
                    badge = "Backup",
                    badgeColor = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    val target = ProjectBackup.resolveProjectRoot(projectDir) ?: File(projectDir)
                    ProjectActions.openRestore(scope, target) { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.save),
                    title = "Backup",
                    subtitle = stringResource(strings.backup_zip_desc),
                ) {
                    val target = ProjectBackup.resolveProjectRoot(projectDir) ?: File(projectDir)
                    ProjectActions.openBackup(target)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.folder),
                    title = stringResource(strings.omarchy_import_proj),
                    subtitle = stringResource(strings.omarchy_import_proj_sub),
                ) {
                    WorkspaceState.currentMode = WorkspaceMode.FILES
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.terminal),
                    title = stringResource(strings.clone_git_title),
                    subtitle = "git clone <url>",
                ) {
                    onRunInTerminal("cd \"$projectDir\" && git clone ")
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.archive),
                    title = stringResource(strings.omarchy_open_recent_proj),
                    subtitle = "Ativo: ${WorkspaceState.activeProjectName}",
                    badge = "Lista",
                    badgeColor = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    showProjectsDialog = true
                }
            }
        }

        // ── 2. COMPILAÇÃO ────────────────────────────────────────────────────
        item {
            SectionHeader(title = stringResource(strings.compilation_section))
            BuildCardGroup {
                BuildItemRow(
                    icon = painterResource(drawables.build),
                    title = "Build Debug APK",
                    subtitle = stringResource(strings.build_debug_desc),
                    badge = "Debug",
                    badgeColor = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    launchBuildGuarded(BuildType.DEBUG)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.apk_document),
                    title = "Build Release APK",
                    subtitle = stringResource(strings.build_release_desc),
                    badge = "Release",
                    badgeColor = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    launchBuildGuarded(BuildType.RELEASE)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.archive),
                    title = "Build App Bundle (AAB)",
                    subtitle = "app-release.aab",
                    badge = "AAB",
                    badgeColor = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    launchBuildGuarded(BuildType.BUNDLE)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.settings),
                    title = stringResource(strings.build_custom_title),
                    subtitle = "gradlew ...",
                ) {
                    val gradleDir = GradleMonitor.resolveGradleProjectDir(projectDir)?.absolutePath ?: projectDir
                    onRunInTerminal("cd \"$gradleDir\" && bash gradlew ")
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                }
            }
        }

        // ── 3. GRADLE ────────────────────────────────────────────────────────
        item {
            SectionHeader(title = "Gradle")
            BuildCardGroup {
                BuildItemRow(
                    icon = painterResource(drawables.refresh),
                    title = "Sync Project",
                    subtitle = stringResource(strings.sync_gradle_desc),
                ) {
                    onRunInTerminal("cd \"$projectDir\" && bash gradlew --dry-run\n")
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.restart),
                    title = "Clean Project",
                    subtitle = stringResource(strings.omarchy_clean_build_sub),
                ) {
                    onRunInTerminal("cd \"$projectDir\" && bash gradlew clean\n")
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                }
            }
        }

        // ── 3B. LISTA COMPLETA DE TAREFAS DO GRADLE ──────────────────────────
        item {
            SectionHeader(title = "Lista de Tarefas Gradle")
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = taskSearch,
                            onValueChange = { taskSearch = it },
                            placeholder = { Text("Filtrar task (ex: assemble, test, lint)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            onClick = { GradleMonitor.loadTasks(projectDir, force = true) },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Blue),
                        ) {
                            Text(
                                text = if (GradleMonitor.isLoadingTasks) "..." else "Carregar",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Blue,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            )
                        }
                    }

                    val err = GradleMonitor.tasksError
                    if (err != null) {
                        Text(
                            text = err,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            color = OmarchyTokens.Red,
                        )
                    }

                    val allTasks = GradleMonitor.tasks
                    val filteredTasks =
                        if (taskSearch.isBlank()) allTasks.take(40)
                        else
                            allTasks
                                .filter {
                                    it.name.contains(taskSearch, ignoreCase = true) ||
                                        it.group.contains(taskSearch, ignoreCase = true) ||
                                        it.description.contains(taskSearch, ignoreCase = true)
                                }
                                .take(50)

                    if (allTasks.isEmpty() && !GradleMonitor.isLoadingTasks) {
                        Text(
                            text = stringResource(strings.omarchy_tap_load_tasks),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextSecondary,
                        )
                    } else {
                        filteredTasks.forEach { t ->
                            Surface(
                                onClick = {
                                    val gradleDir = GradleMonitor.resolvedTasksProjectDir
                                        ?: GradleMonitor.resolveGradleProjectDir(projectDir)?.absolutePath
                                        ?: projectDir
                                    onRunInTerminal("cd \"$gradleDir\" && bash gradlew ${t.name}\n")
                                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = OmarchyTokens.SubtleBorder,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = t.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.Cyan,
                                        )
                                        if (t.description.isNotBlank()) {
                                            Text(
                                                text = "[${t.group}] ${t.description}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = OmarchyTokens.TextSecondary,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "▶",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = OmarchyTokens.Green,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 4. DIAGNÓSTICO ───────────────────────────────────────────────────
        item {
            SectionHeader(title = stringResource(strings.omarchy_diag_ai_hdr))
            BuildCardGroup {
                BuildItemRow(
                    icon = painterResource(drawables.folder),
                    title = stringResource(strings.omarchy_app_deps_title),
                    subtitle = "./gradlew :app:dependencies",
                ) {
                    val gradleDir = GradleMonitor.resolveGradleProjectDir(projectDir)?.absolutePath ?: projectDir
                    onRunInTerminal("cd \"$gradleDir\" && bash gradlew :app:dependencies\n")
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                BuildItemRow(
                    icon = painterResource(drawables.settings),
                    title = stringResource(strings.omarchy_check_env_sdks),
                    subtitle = stringResource(strings.omarchy_check_env_sdks_desc),
                ) {
                    onRunInTerminal(
                        "echo '=== Ambiente Android ==='; java -version; which javac; echo 'SDK:' \$ANDROID_HOME; echo 'NDK:' \$ANDROID_NDK_HOME\n"
                    )
                    WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                }
            }
        }

        // ── 5. HISTÓRICO DE BUILDS ───────────────────────────────────────────
        if (WorkspaceState.buildHistory.isNotEmpty()) {
            item { SectionHeader(title = stringResource(strings.omarchy_recent_builds_hdr)) }
            items(WorkspaceState.buildHistory) { record -> HistoryItemCard(record) }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}

@Composable
private fun GradleTuiStatusCard(
    terminalActivity: Terminal,
    projectDir: String,
    onOpenTerminal: (String?) -> Unit,
) {
    val context = LocalContext.current
    val isRunning = GradleMonitor.isAnyBuildRunning
    val procs = GradleMonitor.processes
    val phase = GradleMonitor.phase
    val currentTask = GradleMonitor.currentTask
    val activeCmd = GradleMonitor.activeCommand
    val activeSession = GradleMonitor.activeSessionId
    val progressPct = GradleMonitor.progressPercent
    val tasksExec = GradleMonitor.tasksExecuted
    val upToDate = GradleMonitor.upToDateCount
    val warns = GradleMonitor.warningCount
    val errs = GradleMonitor.errorCount
    val elapsedSec = GradleMonitor.elapsedSeconds
    val totalRss = GradleMonitor.totalRssMb
    val logs = GradleMonitor.recentLogs
    val externalOwner = GradleMonitor.externalOwner
    val externalProj = GradleMonitor.externalProjectDir

    var pulseTick by remember { mutableStateOf(0) }
    LaunchedEffect(isRunning) {
        while (isRunning) {
            delay(280)
            pulseTick = (pulseTick + 1) % 20
        }
    }

    val statusColor =
        when (phase) {
            GradlePhase.CONFIGURING,
            GradlePhase.EXECUTING -> OmarchyTokens.Yellow
            GradlePhase.SUCCESS -> OmarchyTokens.Green
            GradlePhase.FAILED -> OmarchyTokens.Red
            GradlePhase.DAEMON_IDLE -> OmarchyTokens.Cyan
            GradlePhase.IDLE -> OmarchyTokens.TextMuted
        }

    val phaseLabel =
        when (phase) {
            GradlePhase.CONFIGURING -> stringResource(strings.gradle_phase_configuring)
            GradlePhase.EXECUTING -> stringResource(strings.gradle_phase_executing)
            GradlePhase.DAEMON_IDLE -> stringResource(strings.gradle_phase_daemon_idle)
            GradlePhase.SUCCESS -> stringResource(strings.gradle_phase_success)
            GradlePhase.FAILED -> stringResource(strings.gradle_phase_failed)
            GradlePhase.IDLE -> stringResource(strings.gradle_phase_idle)
        }

    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(isRunning),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // ── TUI Header ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                Text(
                    text = "┌─ ${stringResource(strings.gradle_tui_header)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.TextPrimary,
                )
                Surface(
                    shape = OmarchyTokens.TagShape,
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = "[$phaseLabel]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (elapsedSec > 0L || isRunning) {
                    val mins = elapsedSec / 60
                    val secs = elapsedSec % 60
                    Text(
                        text = String.format(Locale.US, "%02dm%02ds", mins, secs),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = OmarchyTokens.TextSecondary,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (activeSession != null || isRunning) {
                    Surface(
                        onClick = { onOpenTerminal(activeSession) },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = stringResource(strings.gradle_open_terminal),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // ── External program using Gradle banner ──
            if (externalOwner != null) {
                Surface(
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.Yellow.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "⚠ Em uso por outro programa: $externalOwner",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Yellow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!externalProj.isNullOrBlank()) {
                            Text(
                                text = "proj: $externalProj",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                color = OmarchyTokens.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // ── Summary / Command / Task ──
            Text(
                text = GradleMonitor.liveSummary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = statusColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (activeCmd != null || activeSession != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (activeCmd != null) {
                        Text(
                            text = "${stringResource(strings.gradle_command_label)} $activeCmd",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (activeSession != null) {
                        Text(
                            text = "${stringResource(strings.gradle_tab_label)} $activeSession",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.Cyan,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (currentTask != null) {
                Text(
                    text = "${stringResource(strings.gradle_current_task_label)} > $currentTask",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = OmarchyTokens.Cyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // ── TUI Progress Bar ──
            if (isRunning || progressPct != null) {
                val barWidth = 20
                val barText =
                    if (progressPct != null) {
                        val filled = ((progressPct * barWidth) / 100).coerceIn(0, barWidth)
                        "[${"█".repeat(filled)}${"░".repeat(barWidth - filled)}] $progressPct%"
                    } else {
                        val pos = pulseTick % barWidth
                        val chars =
                            CharArray(barWidth) { idx ->
                                val dist = (idx - pos + barWidth) % barWidth
                                if (dist < 4) '█' else '░'
                            }
                        "[${String(chars)}]"
                    }
                Text(
                    text = barText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = statusColor,
                )
            }

            // ── Task & Diagnostic Counters ──
            if (tasksExec > 0 || warns > 0 || errs > 0) {
                Text(
                    text = stringResource(strings.gradle_stats_row, tasksExec, upToDate, warns, errs),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = if (errs > 0) OmarchyTokens.Red else OmarchyTokens.TextSecondary,
                )
            }

            // ── Live TUI Log Tail ──
            if (logs.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "├─ ${stringResource(strings.gradle_live_log_hdr)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Blue,
                        )
                        Surface(
                            onClick = {
                                val cm =
                                    context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                cm?.setPrimaryClip(
                                    android.content.ClipData.newPlainText(
                                        "gradle-log",
                                        logs.joinToString("\n") { it.text },
                                    )
                                )
                                Toast.makeText(context, strings.gradle_log_copied.getString(), Toast.LENGTH_SHORT).show()
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.6f)),
                        ) {
                            Text(
                                text = "[${stringResource(strings.omarchy_copy_lower)}]",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Surface(
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.VoidBg,
                        border = OmarchyTokens.SubtleBorder,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            logs.takeLast(8).forEach { entry ->
                                val lineColor =
                                    when (entry.level) {
                                        LogLevel.ERROR -> OmarchyTokens.Red
                                        LogLevel.WARN -> OmarchyTokens.Yellow
                                        LogLevel.STEP -> OmarchyTokens.Cyan
                                        LogLevel.INFO -> OmarchyTokens.TextSecondary
                                    }
                                Text(
                                    text = entry.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    color = lineColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // ── Active Processes ──
            if (procs.isNotEmpty()) {
                Text(
                    text = "├─ ${stringResource(strings.gradle_processes_hdr, procs.size, totalRss)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                )
                procs.forEach { proc ->
                    Surface(
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = OmarchyTokens.SubtleBorder,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val ownerSuffix = proc.ownerProgram?.let { " · $it" } ?: ""
                            val projSuffix = proc.projectDir?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                            Text(
                                text = "PID ${proc.pid} · ${proc.label}$ownerSuffix$projSuffix · ${proc.rssMb} MB",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = if (proc.isActiveBuild) OmarchyTokens.Yellow else OmarchyTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (proc.cpuActive) {
                                Surface(
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.Yellow.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.5f)),
                                ) {
                                    Text(
                                        text = stringResource(strings.gradle_cpu_active_tag),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Yellow,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Surface(
                                onClick = { GradleMonitor.killPid(proc.pid) },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.WindowBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = stringResource(strings.gradle_kill_proc),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Red,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (isRunning || procs.isNotEmpty()) {
                Surface(
                    onClick = {
                        GradleMonitor.stopAllGradle()
                        Toast.makeText(
                            context,
                            strings.gradle_procs_stopped_toast.getString(),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.PanelBg,
                    border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text =
                                if (isRunning) stringResource(strings.omarchy_cancel_stop_all)
                                else stringResource(strings.omarchy_stop_daemons),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Red,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LastBuildCard(
    record: BuildRecord?,
    onInstall: (BuildRecord) -> Unit,
    onViewLogs: () -> Unit,
    onAiDiagnose: () -> Unit,
) {
    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(true),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "last-build",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.TextPrimary,
                )
                Spacer(modifier = Modifier.weight(1f))
                val isSuccess = record?.status == "SUCESSO"
                val statusText = record?.status ?: stringResource(strings.omarchy_build_ready)
                val statusColor =
                    if (isSuccess) OmarchyTokens.Green
                    else if (record != null) OmarchyTokens.Red else OmarchyTokens.Blue

                Surface(
                    shape = OmarchyTokens.TagShape,
                    color = statusColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = statusText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Grid de estatísticas
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatColumn(
                    title = stringResource(strings.omarchy_build_time_col),
                    value = if (record != null) String.format(Locale.US, "%.1fs", record.durationSeconds) else "--",
                )
                StatColumn(
                    title = stringResource(strings.omarchy_build_variant_col),
                    value = record?.variant ?: "--",
                )
                StatColumn(
                    title = stringResource(strings.omarchy_output_col),
                    value = record?.outputApkName ?: "--",
                )
                StatColumn(
                    title = stringResource(strings.omarchy_build_size_col),
                    value = if (record != null && record.outputApkSize > 0L) record.formattedSize else "--",
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Botões de ação
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (record?.outputApkName != null) {
                    Button(
                        onClick = { onInstall(record) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        shape = RoundedCornerShape(0.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    ) {
                        Icon(
                            painter = painterResource(drawables.apk_document),
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = stringResource(strings.omarchy_install_apk),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                OutlinedButton(
                    onClick = onViewLogs,
                    modifier = Modifier.weight(1f).height(38.dp),
                    shape = RoundedCornerShape(0.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                ) {
                    Icon(
                        painter = painterResource(drawables.terminal),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(strings.omarchy_view_logs),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onAiDiagnose,
                    modifier = Modifier.height(38.dp),
                    shape = RoundedCornerShape(0.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                ) {
                    Icon(
                        painter = painterResource(drawables.bolt),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        "IA",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatColumn(title: String, value: String) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = "┌─ ${title.lowercase(Locale.ROOT)}",
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = OmarchyTokens.Blue,
        modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
    )
}

@Composable
private fun BuildCardGroup(content: @Composable () -> Unit) {
    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(false),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 1.dp)) { content() }
    }
}

@Composable
private fun BuildItemRow(
    icon: Painter,
    title: String,
    subtitle: String,
    badge: String? = null,
    badgeColor: Color = OmarchyTokens.PanelBg,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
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
                    text = title,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OmarchyTokens.TextPrimary,
                )
                if (badge != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "[${badge.lowercase(Locale.ROOT)}]",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Cyan,
                    )
                }
            }
            Text(
                text = subtitle,
                fontFamily = FontFamily.Monospace,
                color = OmarchyTokens.TextSecondary,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun HistoryItemCard(record: BuildRecord) {
    Surface(
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(false),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val isSuccess = record.status == "SUCESSO"
            Box(
                modifier =
                    Modifier.size(7.dp)
                        .clip(CircleShape)
                        .background(if (isSuccess) OmarchyTokens.Green else OmarchyTokens.Red)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${record.outputApkName ?: "Build"} · ${record.variant}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.TextPrimary,
                )
                Text(
                    text = "${record.formattedTime} · ${record.durationSeconds}s · ${record.formattedSize}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = OmarchyTokens.TextSecondary,
                )
            }
        }
    }
}
