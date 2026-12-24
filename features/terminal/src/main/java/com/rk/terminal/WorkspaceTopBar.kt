package com.rk.terminal

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.rk.activities.settings.SettingsActivity
import com.rk.activities.terminal.Terminal
import com.rk.build.BuildRunner
import com.rk.components.SingleInputDialog
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.settings.Settings
import com.rk.theme.OmarchyTokens
import com.rk.theme.yellowStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Barra superior estilo Workspace IDE: Linha 1: Branch Git, Status Linux (ARM64 ● Conectado | CPU/RAM) e Sessões. Linha
 * 2: Abas do workspace — Início, visões (Terminal, Arquivos, Editor, Build, DevTools) e as abas de sessão do terminal
 * (com botão de fechar e renomear).
 */
@Composable
fun WorkspaceTopBar(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val pillHeight = if (isLandscape) 22.dp else 24.dp
    val service = terminalActivity.sessionBinder?.get()?.getService()
    val sessions = service?.sessionList ?: emptyList()
    val currentSession = service?.currentSession?.value

    // Indicador de bell (aviso sonoro do shell) pisca na aba ativa e volta ao normal.
    LaunchedEffect(bellPulse) {
        if (bellPulse) {
            delay(2000)
            bellPulse = false
        }
    }

    // Renomear sessão (aba do terminal)
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var sessionToRename by rememberSaveable { mutableStateOf("") }
    var renameValue by rememberSaveable { mutableStateOf("") }
    var renameError by rememberSaveable { mutableStateOf<String?>(null) }

    if (showRenameDialog) {
        SingleInputDialog(
            title = stringResource(strings.rename_session),
            inputLabel = stringResource(strings.name),
            inputValue = renameValue,
            errorMessage = renameError,
            onInputValueChange = {
                renameValue = it
                renameError =
                    if (it.isBlank()) {
                        strings.name_empty_err.getString()
                    } else if (it != sessionToRename && service?.sessionList?.contains(it) == true) {
                        strings.session_name_exists.getString()
                    } else null
            },
            onConfirm = {
                if (renameError == null && renameValue.isNotBlank() && renameValue != sessionToRename) {
                    terminalActivity.sessionBinder?.get()?.renameSession(sessionToRename, renameValue)
                }
            },
            onFinish = {
                hideSoftKeyboard(context)
                showRenameDialog = false
            },
        )
    }

    // Botão de energia (canto superior esquerdo): sai do app + serviço.
    var showExitConfirm by rememberSaveable { mutableStateOf(false) }

    if (showExitConfirm) {
        AlertDialog(
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            onDismissRequest = { showExitConfirm = false },
            title = { Text(text = stringResource(strings.confirm_exit)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirm = false
                        terminalActivity.finish()
                        service?.actionExit()
                    }
                ) {
                    Text(text = stringResource(strings.logout))
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text(text = stringResource(strings.cancel)) }
            },
        )
    }

    Surface(
        color = OmarchyTokens.BarBg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // ── LINHA 1: TUI Statusline (em landscape, unifica Workspaces + Status em 1 barra!) ──
            Row(
                modifier = Modifier.fillMaxWidth().height(if (isLandscape) 28.dp else 30.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Power (Fechar) com ícone
                Surface(
                    onClick = {
                        if (Settings.confirm_exit) {
                            showExitConfirm = true
                        } else {
                            terminalActivity.finish()
                            service?.actionExit()
                        }
                    },
                    shape = OmarchyTokens.ModuleShape,
                    color = OmarchyTokens.WindowBg,
                    border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                    modifier = Modifier.size(pillHeight),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(drawables.ic_power),
                            contentDescription = stringResource(strings.exit),
                            tint = OmarchyTokens.Red,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }

                if (isLandscape) {
                    // Em landscape: Workspaces inline na mesma barra para economizar espaço vertical
                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        WorkspaceModeChip(mode = WorkspaceMode.HOME, index = 1)
                        WorkspaceMode.entries
                            .filter { it != WorkspaceMode.HOME && it != WorkspaceMode.TERMINAL }
                            .forEachIndexed { idx, mode -> WorkspaceModeChip(mode = mode, index = idx + 2) }
                    }
                }

                // Branch Git (módulo Waybar)
                val branch = WorkspaceState.currentGitBranch
                if (!branch.isNullOrBlank()) {
                    Surface(
                        shape = OmarchyTokens.ModuleShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Mauve.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "git:$branch",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = OmarchyTokens.Mauve,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 90.dp),
                            )
                        }
                    }
                }

                // Seletor rápido de Tema & Wallpaper (Omarchy Style)
                Surface(
                    onClick = { TilingManager.showThemeSwitcher = true },
                    shape = OmarchyTokens.ModuleShape,
                    color = OmarchyTokens.PanelBg,
                    border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.55f)),
                    modifier = Modifier.height(pillHeight),
                ) {
                    Box(modifier = Modifier.padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(strings.omarchy_topbar_theme),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Indicador ao vivo do Gradle (sempre visível se houver build ou daemon ativo)
                val gradleRunning = GradleMonitor.isAnyBuildRunning
                val gradleProcs = GradleMonitor.processes.size
                if (gradleRunning || gradleProcs > 0) {
                    val accent = if (gradleRunning) OmarchyTokens.Yellow else OmarchyTokens.Cyan
                    Surface(
                        onClick = { WorkspaceState.currentMode = WorkspaceMode.BUILD },
                        shape = OmarchyTokens.ModuleShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                        modifier = Modifier.height(pillHeight),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(6.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (gradleRunning) "gradle:run" else "gradle:${gradleProcs}d",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Relógio Omarchy (Waybar) + Central de Notificações — toque para abrir Calendário & Notificações
                var showCalendar by remember { mutableStateOf(false) }
                var clockInitialTab by remember { mutableIntStateOf(0) }
                var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(Unit) {
                    while (true) {
                        nowMillis = System.currentTimeMillis()
                        delay(if (showCalendar) 1000L else 15000L)
                    }
                }
                LaunchedEffect(Unit) {
                    var lastStatus = BuildRunner.status.value
                    BuildRunner.status.collect { newStatus ->
                        AppNotificationCenter.onBuildStatusTransition(lastStatus, newStatus)
                        lastStatus = newStatus
                    }
                }
                var lastGradlePhase by remember { mutableStateOf(GradleMonitor.phase) }
                val currentGradlePhase = GradleMonitor.phase
                LaunchedEffect(currentGradlePhase) {
                    AppNotificationCenter.onGradlePhaseTransition(
                        lastGradlePhase,
                        currentGradlePhase,
                        GradleMonitor.liveSummary,
                    )
                    lastGradlePhase = currentGradlePhase
                }

                val unreadCount = AppNotificationCenter.unreadCount
                val clockText =
                    remember(nowMillis) {
                        SimpleDateFormat("EEE dd · HH:mm", Locale.getDefault())
                            .format(Date(nowMillis))
                            .replace(".", "")
                            .lowercase()
                    }
                Surface(
                    onClick = {
                        clockInitialTab = if (AppNotificationCenter.unreadCount > 0) 1 else 0
                        AppNotificationCenter.markAllRead()
                        showCalendar = true
                    },
                    shape = OmarchyTokens.ModuleShape,
                    color = if (unreadCount > 0) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(showCalendar || unreadCount > 0),
                    modifier = Modifier.height(pillHeight),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier =
                                Modifier.size(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            unreadCount > 0 -> OmarchyTokens.Yellow
                                            LinuxMonitor.isConnected -> OmarchyTokens.Green
                                            else -> OmarchyTokens.Red
                                        }
                                    )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = clockText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = OmarchyTokens.TextPrimary,
                            maxLines = 1,
                        )
                        if (unreadCount > 0) {
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "[$unreadCount]",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Yellow,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (showCalendar) {
                    OmarchyCalendarDialog(
                        nowMillis = nowMillis,
                        initialTab = clockInitialTab,
                        onDismiss = { showCalendar = false },
                    )
                }

                // Tile / Split Launcher
                Surface(
                    onClick = {
                        if (WorkspaceState.currentMode == WorkspaceMode.HOME) {
                            WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                        }
                        TilingManager.ensureInitialized(WorkspaceState.currentMode)
                        TilingManager.showLauncher = true
                    },
                    shape = OmarchyTokens.ModuleShape,
                    color = if (TilingManager.isTilingActive) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(TilingManager.isTilingActive),
                    modifier = Modifier.height(pillHeight),
                ) {
                    Box(modifier = Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (TilingManager.isTilingActive) "tile:${TilingManager.windows.size}" else "+tile",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color =
                                if (TilingManager.isTilingActive) OmarchyTokens.Cyan
                                else OmarchyTokens.TextSecondary,
                        )
                    }
                }

                // Configurações com ícone
                Surface(
                    onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
                    shape = OmarchyTokens.ModuleShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                    modifier = Modifier.size(pillHeight),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(strings.settings),
                            tint = OmarchyTokens.Blue,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }

            if (!isLandscape) {
                HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderSubtle)

                // ── LINHA 2: Workspaces Hyprland + Janelas de Terminal (Portrait) ──
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    // "1:Início" fixo
                    WorkspaceModeChip(mode = WorkspaceMode.HOME, index = 1)

                    Row(
                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        WorkspaceMode.entries
                            .filter { it != WorkspaceMode.HOME && it != WorkspaceMode.TERMINAL }
                            .forEachIndexed { idx, mode -> WorkspaceModeChip(mode = mode, index = idx + 2) }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderInactive)
        }
    }
}

/**
 * Barra inferior com as abas de sessões do terminal (toque fácil na parte de baixo).
 */
@Composable
fun TerminalSessionsBottomBar(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val pillHeight = if (isLandscape) 22.dp else 24.dp
    val service = terminalActivity.sessionBinder?.get()?.getService()
    val sessions = service?.sessionList ?: emptyList()
    val currentSession = service?.currentSession?.value

    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var sessionToRename by rememberSaveable { mutableStateOf("") }
    var renameValue by rememberSaveable { mutableStateOf("") }
    var renameError by rememberSaveable { mutableStateOf<String?>(null) }

    if (showRenameDialog) {
        SingleInputDialog(
            title = stringResource(strings.rename_session),
            inputLabel = stringResource(strings.name),
            inputValue = renameValue,
            errorMessage = renameError,
            onInputValueChange = {
                renameValue = it
                renameError =
                    if (it.isBlank()) {
                        strings.name_empty_err.getString()
                    } else if (it != sessionToRename && service?.sessionList?.contains(it) == true) {
                        strings.session_name_exists.getString()
                    } else null
            },
            onConfirm = {
                if (renameError == null && renameValue.isNotBlank() && renameValue != sessionToRename) {
                    terminalActivity.sessionBinder?.get()?.renameSession(sessionToRename, renameValue)
                }
            },
            onFinish = {
                hideSoftKeyboard(context)
                showRenameDialog = false
            },
        )
    }

    Surface(
        color = OmarchyTokens.BarBg,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderInactive)
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {

                    // Abas de Sessões do Terminal — janelas Hyprland
                    sessions.forEach { sessId ->
                        val isCurrent = sessId == currentSession && WorkspaceState.currentMode == WorkspaceMode.TERMINAL
                        Surface(
                            onClick = {
                                scope.launch {
                                    terminalActivity.changeSession(sessId)
                                    TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                }
                            },
                            shape = OmarchyTokens.ModuleShape,
                            color = if (isCurrent) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                            border = OmarchyTokens.windowBorder(isCurrent),
                            modifier = Modifier.height(28.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.size(5.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    bellPulse && isCurrent -> OmarchyTokens.Yellow
                                                    isCurrent -> OmarchyTokens.Green
                                                    else -> OmarchyTokens.TextMuted
                                                }
                                            )
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = sessId,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) OmarchyTokens.TextPrimary else OmarchyTokens.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(end = 2.dp).widthIn(max = 132.dp),
                                )

                                // Renomear aba
                                IconButton(
                                    onClick = {
                                        sessionToRename = sessId
                                        renameValue = sessId
                                        renameError = null
                                        showRenameDialog = true
                                    },
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Renomear aba",
                                        modifier = Modifier.size(12.dp),
                                        tint = OmarchyTokens.TextSecondary,
                                    )
                                }

                                // Fechar aba
                                IconButton(
                                    onClick = {
                                        val binder = terminalActivity.sessionBinder?.get() ?: return@IconButton
                                        val wasCurrent = sessId == currentSession
                                        scope.launch {
                                            val remaining = sessions.filter { it != sessId }
                                            if (remaining.isNotEmpty()) {
                                                val index = sessions.indexOf(sessId)
                                                val next =
                                                    sessions.getOrNull(index + 1)
                                                        ?: sessions.getOrNull(index - 1)
                                                        ?: remaining.first()
                                                binder.terminateSession(sessId)
                                                terminalActivity.changeSession(next)
                                            } else {
                                                var nextName = "Terminal"
                                                var count = 2
                                                while (nextName in sessions) {
                                                    nextName = "Terminal #$count"
                                                    count++
                                                }
                                                val newInfo =
                                                    binder.createSession(
                                                        nextName,
                                                        TerminalBackEnd(),
                                                        terminalActivity,
                                                        cwd = null,
                                                    )
                                                binder.terminateSession(sessId)
                                                terminalActivity.changeSession(newInfo.id)
                                            }
                                            if (wasCurrent) {
                                                WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(strings.omarchy_close_tab),
                                        modifier = Modifier.size(12.dp),
                                        tint = OmarchyTokens.TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    // Abas de Apps/Workspaces do topo abertos (Files, Editor, Build, Dev, Web, Apps, Store)
                    WorkspaceState.openModeTabs.forEach { mode ->
                        val isCurrent =
                            WorkspaceState.currentMode == mode &&
                                (mode != WorkspaceMode.GUI || WorkspaceState.activeAppTabId == null)
                        Surface(
                            onClick = {
                                if (mode == WorkspaceMode.GUI) {
                                    WorkspaceState.activeAppTabId = null
                                }
                                TilingManager.focusOrOpenSingle(mode)
                            },
                            shape = OmarchyTokens.ModuleShape,
                            color = if (isCurrent) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                            border = OmarchyTokens.windowBorder(isCurrent),
                            modifier = Modifier.height(28.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.size(5.dp)
                                            .clip(CircleShape)
                                            .background(if (isCurrent) OmarchyTokens.Blue else OmarchyTokens.TextMuted),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = mode.displayName.lowercase(),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) OmarchyTokens.TextPrimary else OmarchyTokens.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(end = 2.dp).widthIn(max = 110.dp),
                                )
                                IconButton(
                                    onClick = { WorkspaceState.closeModeTab(mode) },
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(strings.omarchy_close_tab),
                                        modifier = Modifier.size(12.dp),
                                        tint = OmarchyTokens.TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    // Abas de Apps abertos (OWL / X11 / AppImage) — barra de tarefas unificada
                    WorkspaceState.openAppTabs.forEach { tab ->
                        val isCurrent =
                            WorkspaceState.currentMode == WorkspaceMode.GUI &&
                                WorkspaceState.activeAppTabId == tab.id
                        val dotColor =
                            when {
                                isCurrent && tab.isX11 -> OmarchyTokens.Green
                                isCurrent -> OmarchyTokens.Cyan
                                else -> OmarchyTokens.TextMuted
                            }
                        Surface(
                            onClick = {
                                WorkspaceState.activeAppTabId = tab.id
                                TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                            },
                            shape = OmarchyTokens.ModuleShape,
                            color = if (isCurrent) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                            border = OmarchyTokens.windowBorder(isCurrent),
                            modifier = Modifier.height(28.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.size(5.dp)
                                            .clip(CircleShape)
                                            .background(dotColor),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = tab.title,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) OmarchyTokens.TextPrimary else OmarchyTokens.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(end = 2.dp).widthIn(max = 132.dp),
                                )
                                IconButton(
                                    onClick = { WorkspaceState.closeAppTab(tab.id, context) },
                                    modifier = Modifier.size(22.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(strings.omarchy_close_tab),
                                        modifier = Modifier.size(12.dp),
                                        tint = OmarchyTokens.TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    // Nova Sessão (+)
                    Surface(
                        onClick = {
                            scope.launch {
                                val client = TerminalBackEnd()
                                val binder = terminalActivity.sessionBinder?.get() ?: return@launch
                                val svc = binder.getService()
                                var nextName = "Terminal"
                                var count = 2
                                while (nextName in svc.sessionList) {
                                    nextName = "Terminal #$count"
                                    count++
                                }
                                binder.createSession(nextName, client, terminalActivity)
                                terminalActivity.changeSession(nextName)
                                WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                            }
                        },
                        shape = OmarchyTokens.ModuleShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(false),
                        modifier = Modifier.height(28.dp),
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(strings.omarchy_new_session),
                                modifier = Modifier.size(14.dp),
                                tint = OmarchyTokens.Blue,
                            )
                        }
                    }
            }
        }
    }
}

/**
 * Chip de workspace estilo Hyprland (`1:Início`, `2:Arquivos`, ...).
 */
@Composable
private fun WorkspaceModeChip(mode: WorkspaceMode, index: Int) {
    val isSelected = WorkspaceState.currentMode == mode
    Surface(
        onClick = {
            if (mode == WorkspaceMode.HOME) {
                WorkspaceState.currentMode = WorkspaceMode.HOME
            } else {
                if (mode == WorkspaceMode.GUI) {
                    WorkspaceState.activeAppTabId = null
                }
                TilingManager.focusOrOpenSingle(mode)
            }
        },
        shape = OmarchyTokens.ModuleShape,
        color = if (isSelected) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(isSelected),
        modifier = Modifier.height(24.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$index:${mode.displayName.lowercase()}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
            )
        }
    }
}

@Composable
private fun OmarchyCalendarDialog(
    nowMillis: Long,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
) {
    val todayCal = remember(nowMillis) { Calendar.getInstance().apply { timeInMillis = nowMillis } }
    var monthOffset by remember { mutableIntStateOf(0) }
    var activeTab by remember { mutableIntStateOf(initialTab) } // 0 = Calendário, 1 = Notificações

    val displayCal =
        remember(monthOffset, todayCal.get(Calendar.YEAR), todayCal.get(Calendar.MONTH)) {
            Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, monthOffset)
            }
        }

    val year = displayCal.get(Calendar.YEAR)
    val month = displayCal.get(Calendar.MONTH)
    val firstDayOfWeek = displayCal.get(Calendar.DAY_OF_WEEK) - 1 // 0=Dom..6=Sab
    val daysInMonth = displayCal.getActualMaximum(Calendar.DAY_OF_MONTH)

    val timeStr = remember(nowMillis) { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(nowMillis)) }
    val dateStr = remember(nowMillis) { SimpleDateFormat("EEEE, dd MMMM", Locale.getDefault()).format(Date(nowMillis)) }
    val monthTitle =
        remember(year, month) {
            SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(displayCal.time).uppercase()
        }

    val cells =
        remember(year, month, firstDayOfWeek, daysInMonth) {
            buildList<Int?> {
                repeat(firstDayOfWeek) { add(null) }
                for (d in 1..daysInMonth) add(d)
                while (size % 7 != 0) add(null)
            }
        }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val context = androidx.compose.ui.platform.LocalContext.current
    val notifications = AppNotificationCenter.items
    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = OmarchyTokens.DialogShape,
            color = OmarchyTokens.VoidBg.copy(alpha = 0.96f),
            border = OmarchyTokens.windowBorder(true),
            modifier =
                Modifier.fillMaxWidth(if (isLandscape) 0.58f else 0.90f)
                    .verticalScroll(rememberScrollState()),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Big TUI Clock Header
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(OmarchyTokens.BarBg)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = timeStr,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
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
                    Text(
                        text = dateStr.lowercase(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OmarchyTokens.TextSecondary,
                    )
                }

                HorizontalDivider(color = OmarchyTokens.BorderSubtle)

                // 2 Tabs: CALENDÁRIO | NOTIFICAÇÕES
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(OmarchyTokens.BarBg)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        stringResource(strings.omarchy_tab_calendar),
                        stringResource(strings.omarchy_tab_notifications, notifications.size),
                    ).forEachIndexed { idx, label ->
                        val selected = activeTab == idx
                        Surface(
                            onClick = { activeTab = idx },
                            shape = OmarchyTokens.TagShape,
                            color = if (selected) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, if (selected) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle),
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
                }

                HorizontalDivider(color = OmarchyTokens.BorderSubtle)

                // Month Navigation + Calendar Grid / Notifications Tab
                val calendarContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Month Navigation
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = { monthOffset-- },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = OmarchyTokens.windowBorder(false),
                            ) {
                                Text(
                                    text = "←",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = monthTitle,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = OmarchyTokens.TextPrimary,
                                modifier = Modifier.clickable { monthOffset = 0 },
                            )
                            Surface(
                                onClick = { monthOffset++ },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = OmarchyTokens.windowBorder(false),
                            ) {
                                Text(
                                    text = "→",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        // Weekday headers
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            listOf("D", "S", "T", "Q", "Q", "S", "S").forEach { w ->
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = w,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = OmarchyTokens.TextMuted,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Calendar Grid
                        val todayYear = todayCal.get(Calendar.YEAR)
                        val todayMonth = todayCal.get(Calendar.MONTH)
                        val todayDay = todayCal.get(Calendar.DAY_OF_MONTH)

                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            cells.chunked(7).forEach { week ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    week.forEach { day ->
                                        val isToday = day != null && year == todayYear && month == todayMonth && day == todayDay
                                        Box(
                                            modifier =
                                                Modifier.weight(1f)
                                                    .height(28.dp)
                                                    .padding(horizontal = 2.dp)
                                                    .background(
                                                        if (isToday) OmarchyTokens.Blue.copy(alpha = 0.22f)
                                                        else Color.Transparent
                                                    ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (day != null) {
                                                Text(
                                                    text = day.toString().padStart(2, '0'),
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isToday) OmarchyTokens.Cyan else OmarchyTokens.TextPrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val notificationsContent: @Composable () -> Unit = {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(strings.omarchy_notifications_hdr, notifications.size),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = OmarchyTokens.TextMuted,
                            )
                            if (notifications.isNotEmpty()) {
                                Text(
                                    text = stringResource(strings.omarchy_clear_btn),
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.clickable { AppNotificationCenter.clear() },
                                )
                            }
                        }
                        if (GradleMonitor.isAnyBuildRunning) {
                            Surface(
                                onClick = {
                                    WorkspaceState.currentMode = WorkspaceMode.BUILD
                                    onDismiss()
                                    if (
                                        BuildRunner.status.value == BuildRunner.Status.RUNNING ||
                                            BuildRunner.logger.lines.value.isNotEmpty() ||
                                            GradleMonitor.recentLogs.isNotEmpty()
                                    ) {
                                        com.rk.build.BuildActivity.start(
                                            context,
                                            WorkspaceState.activeProjectDir,
                                            openLogsOnly = true,
                                        )
                                    }
                                },
                                shape = OmarchyTokens.WindowShape,
                                color = OmarchyTokens.WindowBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val pct = GradleMonitor.progressPercent?.let { " · $it%" } ?: ""
                                        Text(
                                            text = "${stringResource(strings.gradle_running_banner)}$pct",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = OmarchyTokens.Yellow,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = GradleMonitor.liveSummary,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = OmarchyTokens.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        onClick = { GradleMonitor.stopAllGradle() },
                                        shape = OmarchyTokens.TagShape,
                                        color = OmarchyTokens.PanelBg,
                                        border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.6f)),
                                    ) {
                                        Text(
                                            text = stringResource(strings.omarchy_cancel_btn),
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp,
                                            color = OmarchyTokens.Red,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (notifications.isEmpty() && !GradleMonitor.isAnyBuildRunning) {
                            Text(
                                text = stringResource(strings.omarchy_no_notifications),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.TextMuted,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        } else {
                            notifications.take(8).forEach { notif ->
                                val accent =
                                    when (notif.level) {
                                        NotificationLevel.SUCCESS -> OmarchyTokens.Green
                                        NotificationLevel.WARN -> OmarchyTokens.Yellow
                                        NotificationLevel.ERROR -> OmarchyTokens.Red
                                        NotificationLevel.INFO -> OmarchyTokens.Cyan
                                    }
                                Surface(
                                    onClick = {
                                        notif.targetMode?.let { mode ->
                                            WorkspaceState.currentMode = mode
                                            onDismiss()
                                            if (
                                                mode == WorkspaceMode.BUILD &&
                                                    (BuildRunner.status.value == BuildRunner.Status.RUNNING ||
                                                        BuildRunner.logger.lines.value.isNotEmpty() ||
                                                        GradleMonitor.recentLogs.isNotEmpty())
                                            ) {
                                                com.rk.build.BuildActivity.start(
                                                    context,
                                                    WorkspaceState.activeProjectDir,
                                                    openLogsOnly = true,
                                                )
                                            }
                                        }
                                    },
                                    enabled = notif.targetMode != null,
                                    shape = OmarchyTokens.WindowShape,
                                    color = OmarchyTokens.WindowBg,
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = notif.title,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = accent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (notif.detail.isNotBlank()) {
                                                Text(
                                                    text = notif.detail,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 10.sp,
                                                    color = OmarchyTokens.TextSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = notif.timeText,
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

                if (activeTab == 0) {
                    calendarContent()
                } else {
                    notificationsContent()
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}
