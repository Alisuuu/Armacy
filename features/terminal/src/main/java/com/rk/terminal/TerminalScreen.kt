package com.rk.terminal

import android.content.res.Configuration
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.rk.activities.terminal.Terminal
import com.rk.components.compose.preferences.base.ProvideIsExpandedScreen
import com.rk.exec.pendingCommand
import com.rk.file.child
import com.rk.file.sandboxDir
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.settings.Preference
import com.rk.settings.Settings
import com.rk.terminal.design.DesignWorkspacePanel
import com.rk.terminal.virtualkeys.VirtualKeysListener
import com.rk.terminal.virtualkeys.VirtualKeysView
import com.rk.theme.LocalThemeHolder
import com.rk.theme.OmarchyTokens
import com.rk.theme.ThemeHolder
import com.rk.utils.DEFAULT_TERMINAL_FONT_PATH
import com.rk.utils.FontCache
import com.rk.utils.dpToPx
import com.rk.utils.isDarkTheme
import com.termux.terminal.TerminalColors
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import java.io.File
import java.lang.ref.WeakReference
import java.util.Properties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

var terminalView = WeakReference<TerminalView?>(null)
var virtualKeysView = WeakReference<VirtualKeysView?>(null)

/** Set by TerminalBackEnd.onBell; the header indicator flashes until reset. */
var bellPulse by mutableStateOf(false)

@Composable
fun TerminalScreen(modifier: Modifier = Modifier, terminalActivity: Terminal) {
    ProvideIsExpandedScreen { TerminalScreenInternal(terminalActivity = terminalActivity) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TerminalScreenInternal(modifier: Modifier = Modifier, terminalActivity: Terminal) {
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val bgOpacity = Settings.terminal_bg_opacity.coerceIn(0, 100) / 100f
    val surfaceColor =
        if (bgOpacity < 1f) Color.Transparent.toArgb()
        else MaterialTheme.colorScheme.surface.toArgb()
    // Use the app's theme-mode resolution (honors Settings.theme_mode), not the raw
    // system flag, so the ANSI palette matches the rendered scheme when the user
    // forces light/dark independent of the system.
    val isDarkMode = isDarkTheme(LocalContext.current)
    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentTheme = LocalThemeHolder.current

    DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }

    // O teclado só faz sentido digitando no terminal: ao entrar na Home ou em um
    // painel do workspace esconde o IME (o TerminalView sai da composição, mas o
    // teclado do sistema fica aberto sem ninguém para usá-lo).
    val currentMode = WorkspaceState.currentMode
    LaunchedEffect(currentMode) {
        if (currentMode != WorkspaceMode.TERMINAL) {
            keyboardController?.hide()
            hideSoftKeyboard(terminalActivity)
        }
        if (currentMode != WorkspaceMode.HOME && !TilingManager.isTilingActive) {
            TilingManager.focusOrOpenSingle(currentMode)
        }
    }

    LaunchedEffect(Unit) {
        LinuxMonitor.startMonitoring()
        GradleMonitor.startMonitoring()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            X11ProcessPool.ensureStarted(terminalActivity, 1)
        }
        WorkspaceState.updateProjectContext(
            terminalActivity.explorerPath.ifBlank { "/sdcard/Download/dev/azterm/projeto" }
        )
    }

    Box(modifier = Modifier.imePadding()) {
        var editorFileToOpen by remember { mutableStateOf<File?>(null) }

        val targetFileToEdit = editorFileToOpen
        if (targetFileToEdit != null) {
            TextEditorDialog(
                file = targetFileToEdit,
                context = LocalContext.current,
                onDismissRequest = { editorFileToOpen = null },
                onRunInTerminal = { cmd -> dispatchTerminalCommand(terminalActivity, scope, "$cmd\n", "Run") },
            )
        }

        // Voltar: dos painéis (Arquivos/Editor/Build/DevTools) volta ao terminal.
        // A Home é a raiz da navegação — nela o botão Voltar mantém o comportamento
        // padrão do Android (sair/background do app).
        val backTargetMode = WorkspaceState.currentMode
        BackHandler(enabled = backTargetMode != WorkspaceMode.TERMINAL && backTargetMode != WorkspaceMode.HOME) {
            TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
        }

        // Diálogos das ações de projeto (criar app / restaurar) — fora do
        // `when` de modos para funcionarem em qualquer aba.
        ProjectActionDialogs(terminalActivity = terminalActivity, scope = scope)

        if (TilingManager.showLauncher) {
            TuiLauncherDialog(onDismiss = { TilingManager.showLauncher = false })
        }

        if (TilingManager.showThemeSwitcher) {
            OmarchyQuickSwitcherDialog(onDismiss = { TilingManager.showThemeSwitcher = false })
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val activeWallpaperPath =
                Settings.theme_wallpaper.takeIf { it.isNotBlank() && File(it).isFile }
                    ?: currentTheme.backgrounds.firstOrNull { File(it).isFile }
            val wallpaperBitmap =
                remember(activeWallpaperPath) {
                    activeWallpaperPath?.let { path ->
                        runCatching { android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
                    }
                }
            val blurModifier =
                if (Settings.terminal_bg_blur > 0) {
                    Modifier.fillMaxSize().blur(Settings.terminal_bg_blur.dp)
                } else {
                    Modifier.fillMaxSize()
                }
            if (wallpaperBitmap != null) {
                Image(
                    bitmap = wallpaperBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier,
                )
            } else {
                Image(
                    painter = painterResource(currentTheme.defaultWallpaperRes ?: drawables.armacy_wallpaper),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier,
                )
            }
            Scaffold(
                modifier =
                    if (Settings.fullscreen) Modifier.fillMaxSize().imePadding()
                    else Modifier.fillMaxSize().imePadding().systemBarsPadding().displayCutoutPadding(),
                containerColor = Color.Transparent,
                topBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        WorkspaceTopBar(terminalActivity, scope)
                        if (!isLandscape || WorkspaceState.currentMode != WorkspaceMode.TERMINAL) {
                            ContextualRibbon(
                                terminalActivity = terminalActivity,
                                scope = scope,
                                onOpenLogs = {
                                    val path = terminalActivity.explorerPath.ifBlank { null }
                                    com.rk.build.BuildActivity.start(terminalActivity, path, com.rk.build.BuildType.DEBUG)
                                },
                            )
                        }
                        ProcessBubblesDock(terminalActivity, scope)
                    }
                },
                bottomBar = { TerminalSessionsBottomBar(terminalActivity, scope) },
            ) { paddingValues ->
                Column(modifier = Modifier.padding(paddingValues)) {
                    if (WorkspaceState.currentMode == WorkspaceMode.HOME) {
                        TerminalDrawer(
                            terminalActivity = terminalActivity,
                            drawerState = null,
                            scope = scope,
                        )
                    } else {
                        TilingManager.ensureInitialized(WorkspaceState.currentMode)
                        TiledWorkspaceLayout(
                            renderWindowContent = { tile ->
                                when (tile.mode) {
                                    WorkspaceMode.TERMINAL -> {
                                        Column(modifier = Modifier.fillMaxSize()) {
                                            TerminalView(
                                                isDarkMode,
                                                currentTheme,
                                                surfaceColor,
                                                onSurfaceColor,
                                                terminalActivity,
                                            )
                                            if (!TilingManager.isTilingActive || TilingManager.fullscreenId == tile.id) {
                                                if (!isLandscape) {
                                                    SnippetsRow()
                                                }
                                                ExtraKeysPager(onSurfaceColor = onSurfaceColor)
                                            }
                                        }
                                    }
                                    WorkspaceMode.FILES -> {
                                        FileExplorerWorkspacePanel(
                                            terminalActivity = terminalActivity,
                                            scope = scope,
                                            onRunInTerminal = { cmd -> dispatchTerminalCommand(terminalActivity, scope, cmd, "Arquivos") },
                                        )
                                    }
                                    WorkspaceMode.EDITOR -> {
                                        EmbeddedTextEditor(
                                            file = WorkspaceState.currentEditorFile,
                                            context = LocalContext.current,
                                            onClose = { TilingManager.closeWindow(tile.id) },
                                            onRunInTerminal = { cmd ->
                                                dispatchTerminalCommand(terminalActivity, scope, "$cmd\n", "Editor")
                                                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                            },
                                            onToggleSplit = { TilingManager.showLauncher = true },
                                        )
                                    }
                                    WorkspaceMode.BUILD -> {
                                        BuildWorkspacePanel(
                                            terminalActivity = terminalActivity,
                                            scope = scope,
                                            onRunInTerminal = { cmd -> dispatchTerminalCommand(terminalActivity, scope, cmd, "Gradle") },
                                        )
                                    }
                                    WorkspaceMode.DESIGN -> {
                                        DesignWorkspacePanel(
                                            terminalActivity = terminalActivity,
                                            scope = scope,
                                            onClose = { TilingManager.closeWindow(tile.id) },
                                        )
                                    }
                                    WorkspaceMode.GUI -> {
                                        GuiAppsPanel(
                                            scope = scope,
                                            terminalActivity = terminalActivity,
                                            onRunInTerminal = { cmd -> dispatchTerminalCommand(terminalActivity, scope, cmd, "GUI") },
                                        )
                                    }
                                    WorkspaceMode.STORE -> {
                                        StoreWorkspacePanel(
                                            scope = scope,
                                            terminalActivity = terminalActivity,
                                            onRunInTerminal = { cmd -> dispatchTerminalCommand(terminalActivity, scope, cmd, "Loja") },
                                        )
                                    }
                                    WorkspaceMode.WEB -> {
                                        WebBrowserPanel()
                                    }
                                    WorkspaceMode.DEVTOOLS -> {
                                        DevToolsPanel(
                                            terminalActivity = terminalActivity,
                                            scope = scope,
                                            onRunInTerminal = { cmd -> dispatchTerminalCommand(terminalActivity, scope, cmd, "DevTools") },
                                        )
                                    }
                                    WorkspaceMode.HOME -> Unit
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun dispatchTerminalCommand(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    cmd: String,
    tabTitle: String = "Terminal",
) {
    val switchToTerminal = tabTitle != "GUI" && !cmd.contains("DISPLAY=:")
    val binder = terminalActivity.sessionBinder?.get()
    if (binder == null) {
        WorkspaceState.pendingTerminalCommand = cmd
        if (switchToTerminal) WorkspaceState.currentMode = WorkspaceMode.TERMINAL
        return
    }
    if (cmd.endsWith("\n")) {
        runScriptInNewSession(
            title = tabTitle,
            cmd = cmd.trimEnd('\n'),
            terminalActivity = terminalActivity,
            coroutineScope = scope,
            targetDir = WorkspaceState.activeProjectDir,
        )
        if (switchToTerminal) WorkspaceState.currentMode = WorkspaceMode.TERMINAL
        return
    }
    // Comando parcial (ex.: "git clone " ou "bash gradlew "): abre nova aba e preenche sem executar
    val svc = binder.getService()
    var sessionName = tabTitle
    var counter = 2
    while (sessionName in svc.sessionList) {
        sessionName = "$tabTitle #$counter"
        counter++
    }
    scope.launch(kotlinx.coroutines.Dispatchers.Main) {
        val info =
            binder.createSession(
                id = sessionName,
                client = TerminalBackEnd(),
                activity = terminalActivity,
                cwd = WorkspaceState.activeProjectDir,
            )
        terminalActivity.changeSession(info.id)
        if (switchToTerminal) WorkspaceState.currentMode = WorkspaceMode.TERMINAL
        kotlinx.coroutines.delay(450)
        info.session.write(cmd)
    }
}

@Composable
private fun ColumnScope.TerminalView(
    isDarkMode: Boolean,
    currentTheme: ThemeHolder,
    surfaceColor: Int,
    onSurfaceColor: Int,
    terminalActivity: Terminal,
) {
    val terminalOutputLabel = stringResource(strings.terminal_output)
    val scope = rememberCoroutineScope()
    val pendingCmd = WorkspaceState.pendingTerminalCommand
    LaunchedEffect(pendingCmd) {
        if (!pendingCmd.isNullOrBlank()) {
            repeat(80) {
                val sess = terminalView.get()?.mTermSession
                if (sess != null) {
                    kotlinx.coroutines.delay(500)
                    sess.write(pendingCmd)
                    WorkspaceState.pendingTerminalCommand = null
                    return@LaunchedEffect
                }
                kotlinx.coroutines.delay(100)
            }
        }
    }
    AndroidView(
        factory = { context ->
            val client = TerminalBackEnd()
            TerminalView(context, null)
                .apply {
                    val terminalColors =
                        if (isDarkMode) {
                            currentTheme.darkTerminalColors
                        } else {
                            currentTheme.lightTerminalColors
                        }
                    applyTerminalColors(
                        surfaceColor = surfaceColor,
                        onSurfaceColor = onSurfaceColor,
                        terminalColors = terminalColors,
                    )

                    terminalView = WeakReference(this)
                    terminalActivity.handleIntent(terminalActivity.intent)
                    setTextSize(dpToPx(Settings.terminal_font_size.toFloat(), context))
                    // Wire up the client immediately, independent of session availability
                    // below. TerminalView.onCreateInputConnection() reads mClient
                    // unconditionally as soon as this view is attached/focused, which can
                    // race ahead of an in-flight session restore on cold start
                    // (restorePending below) and NPE if setTerminalViewClient() were
                    // deferred until a session exists.
                    setTerminalViewClient(client)

                    // Legacy behavior
                    val fontFile = sandboxDir().child("etc/font.ttf")
                    if (fontFile.exists()) {
                        setTypeface(Typeface.createFromFile(fontFile))
                    } else {
                        val fontPath = Settings.terminal_font_path
                        val font =
                            if (fontPath.isNotEmpty()) {
                                FontCache.getTypeface(context, fontPath, Settings.is_terminal_font_asset)
                                    ?: FontCache.getTypeface(context, DEFAULT_TERMINAL_FONT_PATH, true)
                            } else {
                                FontCache.getTypeface(context, DEFAULT_TERMINAL_FONT_PATH, true)
                            }

                        setTypeface(font)
                    }

                    addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                        val widthChanged = (right - left) != (oldRight - oldLeft)
                        val heightChanged = (bottom - top) != (oldBottom - oldTop)

                        if (widthChanged || heightChanged) {
                            val terminalColors =
                                if (isDarkMode) {
                                    currentTheme.darkTerminalColors
                                } else {
                                    currentTheme.lightTerminalColors
                                }
                            terminalView
                                .get()
                                ?.applyTerminalColors(
                                    surfaceColor = surfaceColor,
                                    onSurfaceColor = onSurfaceColor,
                                    terminalColors = terminalColors,
                                )
                        }
                    }

                    post {
                        if (Settings.terminal_keep_screen_on) keepScreenOn = true
                        isFocusableInTouchMode = true
                        requestFocus()
                    }
                }
                .also { view ->
                    // Session creation performs disk I/O (tmp dir cleanup, sandbox
                    // build, setup scripts) — run it off the main thread and attach
                    // the finished session to this view when it lands.
                    scope.launch { view.attachOrCreateSession(scope, client, terminalActivity) }
                }
        },
        modifier = Modifier.fillMaxWidth().weight(1f).semantics { contentDescription = terminalOutputLabel },
        update = { terminalView ->
            val terminalColors =
                if (isDarkMode) {
                    currentTheme.darkTerminalColors
                } else {
                    currentTheme.lightTerminalColors
                }

            terminalView.applyTerminalColors(
                surfaceColor = surfaceColor,
                onSurfaceColor = onSurfaceColor,
                terminalColors = terminalColors,
            )
        },
    )
}

/** Resolves, creates and attaches the session for [view]'s lifecycle; called off the factory path. */
private suspend fun TerminalView.attachOrCreateSession(
    scope: CoroutineScope,
    client: TerminalBackEnd,
    terminalActivity: Terminal,
) {
    val session =
        if (pendingCommand != null) {
            val binder = terminalActivity.sessionBinder?.get() ?: return // service unbound mid-recreate
            binder.getService().currentSession.value = pendingCommand!!.id
            binder.getSession(pendingCommand!!.id)
                ?: binder.createSession(pendingCommand!!.id, client, terminalActivity).session
        } else {
            val binder = terminalActivity.sessionBinder?.get() ?: return
            val service = binder.getService()
            val current = service.currentSession.value
            binder.getSession(current)
                ?: if (service.restorePending) {
                    // Saved sessions are being spawned off the main
                    // thread (cold start) — attach the restored
                    // session to this view when it lands.
                    service.onRestored {
                        if (terminalView.get()?.mTermSession != null) return@onRestored
                        val restoredBinder = terminalActivity.sessionBinder?.get() ?: return@onRestored
                        scope.launch {
                            terminalActivity.changeSession(restoredBinder.getService().currentSession.value)
                        }
                    }
                    null
                } else {
                    binder.createSession(current, client, terminalActivity).session
                }
        }

    if (session != null) {
        session.updateTerminalSessionClient(client)
        attachSession(session)
        setTerminalViewClient(client)
        // On-screen extra-keys (TAB/arrows) follow the attached session — same
        // as changeSession. Posted to dodge the extra-keys-factory race.
        wireExtraKeysClient()
        reapplyTerminalColors(this)
    }
}

suspend fun Terminal.changeSession(sessionId: String) {
    val binder = sessionBinder?.get() ?: return

    val client = TerminalBackEnd()
    val session = binder.getSession(sessionId) ?: binder.createSession(sessionId, client, this).session

    // Publica a seleção antes de anexar a view: quando a aba do terminal não está
    // na tela (Home / painel do workspace aberto) a view é nula, e a fábrica do
    // TerminalView anexa esta sessão assim que o terminal voltar a ser composto.
    binder.getService().currentSession.value = sessionId
    Preference.setString(ACTIVE_SESSION_KEY, sessionId)

    val terminalView = terminalView.get() ?: return

    session.updateTerminalSessionClient(client)
    terminalView.attachSession(session)
    terminalView.setTerminalViewClient(client)

    terminalView.apply {
        post {
            if (Settings.terminal_keep_screen_on) keepScreenOn = true
            isFocusableInTouchMode = true
            requestFocus()
        }
    }
    wireExtraKeysClient()
    reapplyTerminalColors(terminalView)
}

// Re-apply the theme palette after attaching a session. attachSession builds a
// fresh emulator whose colors reset to Termux defaults, and the composable only
// calls applyTerminalColors on recomposition/layout — so a switched or added
// ("other") session would otherwise render with the default palette, making the
// roo@xyz prompt (ANSI 32/34) mismatch the themed app until a relayout. The
// last-applied signature lives on the view tag, so this is cheap + idempotent.
private fun reapplyTerminalColors(view: TerminalView) {
    val sig = view.tag as? TerminalColorSignature ?: return
    if (sig.colors == null || sig.colors.isEmpty) return
    view.applyTerminalColors(sig.onSurface, sig.surface, sig.colors)
}

// Point the on-screen extra-keys row at the live session so TAB/arrow keys
// emit into the right shell. Posted: at attach time virtualKeysView may still
// be null (its own AndroidView factory runs a frame later), so a direct
// assignment would silently no-op and leave the keys dead until a manual
// switch. A post() retries on the next frame, after both views exist.
private fun wireExtraKeysClient() {
    terminalView.get()?.post {
        val session = terminalView.get()?.mTermSession ?: return@post
        virtualKeysView.get()?.virtualKeysViewClient = VirtualKeysListener(session)
    }
}

// Signature of colors last applied to a given TerminalView, stored on the view
// itself (tag) so applyTerminalColors can skip the expensive reset + full
// repaint when nothing changed. Per-view storage matters: after activity
// recreation the fresh TerminalView has no signature yet, so its first apply
// always runs — a process-global cache here would let the new view inherit a
// stale "already applied" verdict and render with default palette colors.
private data class TerminalColorSignature(
    val colors: Properties?,
    val surface: Int,
    val onSurface: Int,
)

private fun TerminalView.applyTerminalColors(onSurfaceColor: Int, surfaceColor: Int, terminalColors: Properties) {
    if (mEmulator == null) return
    val last = tag as? TerminalColorSignature
    if (last?.colors == terminalColors && last.surface == surfaceColor && last.onSurface == onSurfaceColor) {
        return
    }
    tag = TerminalColorSignature(terminalColors, surfaceColor, onSurfaceColor)

    this.onScreenUpdated()

    val safeColors =
        Properties().apply {
            terminalColors.stringPropertyNames().forEach { key ->
                val v = terminalColors.getProperty(key)?.trim() ?: return@forEach
                val valid = runCatching { android.graphics.Color.parseColor(v) }.isSuccess
                if (valid) setProperty(key, v)
            }
        }
    runCatching { TerminalColors.COLOR_SCHEME.updateWith(safeColors) }
    mEmulator?.mColors?.reset()

    val cursorColor =
        terminalColors.getProperty("cursor")?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() }
            ?: onSurfaceColor

    mEmulator?.mColors?.mCurrentColors?.apply {
        set(TextStyle.COLOR_INDEX_FOREGROUND, onSurfaceColor)
        set(TextStyle.COLOR_INDEX_BACKGROUND, surfaceColor)
        set(TextStyle.COLOR_INDEX_CURSOR, cursorColor)
    }

    invalidate()
}
