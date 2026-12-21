package com.rk.terminal

import com.rk.resources.getString
import com.rk.resources.getFilledString
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.exec.ShellUtils
import com.rk.file.sandboxHomeDir
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class LauncherAppItem(
    val id: String,
    val name: String,
    val exec: String,
    val type: String = "tui",
    val summary: String,
    val sourceFile: File? = null,
    val isPinnedToHome: Boolean = false,
)

data class StoreAppItem(
    val pkg: String,
    val name: String,
    val category: String,
    val desc: String,
    val launchCmd: String,
)

private val STORE_CATALOG =
    listOf(
        StoreAppItem("btop", "btop++", "sys", "Monitor de sistema TUI completo (CPU/RAM/Net)", "btop"),
        StoreAppItem("htop", "htop", "sys", "Monitor de processos interativo", "htop"),
        StoreAppItem("ncdu", "ncdu", "sys", "Analisador de uso de disco TUI", "ncdu"),
        StoreAppItem("fastfetch", "fastfetch", "sys", com.rk.resources.strings.omarchy_tui_fastfetch.getString(), "fastfetch"),
        StoreAppItem("ranger", "ranger", "arqs", "Gerenciador de arquivos TUI estilo Vim", "ranger"),
        StoreAppItem("mc", "Midnight Commander", "arqs", "Gerenciador de arquivos TUI painel duplo", "mc"),
        StoreAppItem("tree", "tree", "arqs", com.rk.resources.strings.omarchy_tui_tree.getString(), "tree"),
        StoreAppItem("neovim", "Neovim", "edit", com.rk.resources.strings.omarchy_tui_micro.getString(), "nvim"),
        StoreAppItem("vim", "Vim", "edit", com.rk.resources.strings.omarchy_tui_nano.getString(), "vim"),
        StoreAppItem("nano", "Nano", "edit", "Editor de terminal simples e direto", "nano"),
        StoreAppItem("tig", "tig", "dev", com.rk.resources.strings.omarchy_tui_lazygit.getString(), "tig"),
        StoreAppItem("tmux", "tmux", "dev", com.rk.resources.strings.omarchy_tui_tmux.getString(), "tmux"),
        StoreAppItem("fzf", "fzf", "dev", "Buscador fuzzy interativo no terminal", "fzf"),
        StoreAppItem("ripgrep", "ripgrep", "dev", com.rk.resources.strings.omarchy_tui_rg.getString(), "rg"),
        StoreAppItem("cmus", "cmus", "midia", com.rk.resources.strings.omarchy_tui_cmus.getString(), "cmus"),
        StoreAppItem("lynx", "Lynx", "web", "Navegador web em modo texto/TUI", "lynx"),
        StoreAppItem("w3m", "w3m", "web", "Navegador web e pager no terminal", "w3m"),
        StoreAppItem("calcurse", "calcurse", "util", "Agenda e lista de tarefas em TUI", "calcurse"),
    )

/**
 * Launcher TUI estilo Omarchy + Loja de Apps de Terminal (APT).
 * - Toque: abre o app direto em uma nova aba do terminal.
 * - Segurar (long press): configura nome, comando, fixar na Home ou remover.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GuiAppsPanel(
    scope: CoroutineScope,
    terminalActivity: Terminal? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var appsTab by remember { mutableStateOf(0) } // 0 = Launcher, 1 = Widgets Store, 2 = Terminal Store
    var customPkgInput by remember { mutableStateOf("") }
    var installingPkg by remember { mutableStateOf<String?>(null) }
    var storeFilter by remember { mutableStateOf("all") }
    var isSearchingApt by remember { mutableStateOf(false) }
    val aptSearchResults = remember { mutableStateListOf<StoreAppItem>() }

    // Estado da Loja de Widgets & Apps OWL (omarchy-widgets)
    var owlStoreAppsMode by remember { mutableStateOf(false) }
    val storeWidgets = remember { mutableStateListOf<StoreWidgetEntry>() }
    val storeOwlApps = remember { mutableStateListOf<StoreWidgetEntry>() }

    var isLoadingWidgets by remember { mutableStateOf(false) }
    var widgetStoreError by remember { mutableStateOf<String?>(null) }
    var widgetSearchQuery by remember { mutableStateOf("") }
    var selectedStoreCategory by remember { mutableStateOf("all") }
    var busyWidgetId by remember { mutableStateOf<String?>(null) }
    var widgetInstallNonce by remember { mutableStateOf(0) }
    var previewModalWidget by remember { mutableStateOf<StoreWidgetEntry?>(null) }

    LaunchedEffect(Unit) {
        val added = withContext(Dispatchers.IO) {
            runCatching {
                val destDir = File(sandboxHomeDir(), ".config/omarchy-apps").apply { mkdirs() }
                val names = context.assets.list("owl-tools")?.filter { it.endsWith(".owl") }.orEmpty()
                var count = 0
                names.forEach { name ->
                    val target = File(destDir, name)
                    if (!target.exists()) {
                        context.assets.open("owl-tools/$name").use { inp ->
                            target.outputStream().use { out -> inp.copyTo(out) }
                        }
                        count++
                    }
                }
                count
            }.getOrDefault(0)
        }
        if (added > 0) widgetInstallNonce++
    }

    LaunchedEffect(appsTab, owlStoreAppsMode) {
        if (appsTab == 1 && !owlStoreAppsMode && storeWidgets.isEmpty() && !isLoadingWidgets) {
            isLoadingWidgets = true
            widgetStoreError = null
            WidgetStore.fetchCatalog().onSuccess { list ->
                storeWidgets.clear()
                storeWidgets.addAll(list)
            }.onFailure { err ->
                widgetStoreError = err.message ?: com.rk.resources.strings.omarchy_err_load_store.getString()
            }
            isLoadingWidgets = false
        } else if (appsTab == 1 && owlStoreAppsMode && storeOwlApps.isEmpty() && !isLoadingWidgets) {
            isLoadingWidgets = true
            widgetStoreError = null
            WidgetStore.fetchAppsCatalog().onSuccess { list ->
                storeOwlApps.clear()
                storeOwlApps.addAll(list)
            }.onFailure { err ->
                widgetStoreError = err.message ?: com.rk.resources.strings.omarchy_err_load_app_store.getString()
            }
            isLoadingWidgets = false
        }
    }

    val apps = remember { mutableStateListOf<LauncherAppItem>() }
    var editingApp by remember { mutableStateOf<LauncherAppItem?>(null) }
    var showNewAppDialog by remember { mutableStateOf(false) }

    fun refreshApps() {
        scope.launch(Dispatchers.IO) {
            val scanned = scanTerminalLauncherApps()
            withContext(Dispatchers.Main) {
                apps.clear()
                apps.addAll(scanned)
            }
        }
    }

    LaunchedEffect(Unit) { refreshApps() }

    fun launchItem(item: LauncherAppItem) {
        if (item.type == "owl" && item.sourceFile != null) {
            WorkspaceState.activeOwlAppFile = item.sourceFile
            return
        }
        val cleanCmd = item.exec.trim()
        if (cleanCmd.isBlank()) return
        val binder = terminalActivity?.sessionBinder?.get()
        if (binder != null && terminalActivity != null) {
            scope.launch {
                val svc = binder.getService()
                var tabName = item.name
                var c = 2
                while (tabName in svc.sessionList) {
                    tabName = "${item.name} #$c"
                    c++
                }
                val info = binder.createSession(tabName, TerminalBackEnd(), terminalActivity, cwd = null)
                terminalActivity.changeSession(info.id)
                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                delay(700)
                terminalView.get()?.mTermSession?.write("$cleanCmd\n")
            }
        } else {
            Toast.makeText(context, com.rk.resources.strings.omarchy_term_unavailable.getString(), Toast.LENGTH_SHORT).show()
        }
    }

    fun installStorePackage(pkg: String, displayName: String, launchCmd: String) {
        if (installingPkg != null) return
        installingPkg = pkg
        scope.launch(Dispatchers.IO) {
            val res =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "DEBIAN_FRONTEND=noninteractive apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq $pkg 2>&1 | tail -n 5",
                    timeoutSeconds = 180,
                )
            if (res.exitCode == 0) {
                saveArmacyAppManifest(
                    id = pkg.replace(Regex("""[^a-zA-Z0-9_-]"""), "_"),
                    name = displayName,
                    exec = launchCmd,
                    type = "tui",
                    summary = "App terminal ($pkg)",
                )
            }
            refreshApps()
            withContext(Dispatchers.Main) {
                installingPkg = null
                if (res.exitCode == 0) {
                    Toast.makeText(context, "✔ $displayName instalado!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, com.rk.resources.strings.omarchy_err_install_pkg.getFilledString(pkg), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    if (WorkspaceState.showX11Display) {
        NativeDisplayView(
            onClose = { WorkspaceState.showX11Display = false },
            modifier = Modifier.fillMaxSize(),
        )
        return
    }

    if (WorkspaceState.activeOwlAppFile != null) {
        OwlAppInlineContent(
            owlFile = WorkspaceState.activeOwlAppFile!!,
            onDismiss = { WorkspaceState.activeOwlAppFile = null },
        )
        return
    }

    // ── Diálogo: Preview completo de Widget/App da Loja ────────────────────
    val modalW = previewModalWidget
    if (modalW != null) {
        val modalInstalled =
            remember(modalW.id, widgetInstallNonce, owlStoreAppsMode) {
                if (owlStoreAppsMode) WidgetStore.isAppInstalled(modalW)
                else WidgetStore.isInstalled(modalW)
            }
        var modalBmp by remember(modalW.id) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(modalW.id) {
            modalBmp = WidgetStore.loadPreviewBitmap(modalW)
        }
        AlertDialog(
            onDismissRequest = { previewModalWidget = null },
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            title = {
                Text(
                    text = "◈ ${modalW.name} (${modalW.sizeLabel})",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Cyan,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (modalBmp != null) {
                        Image(
                            bitmap = modalBmp!!,
                            contentDescription = modalW.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(180.dp).background(OmarchyTokens.VoidBg),
                        )
                    }
                    if (modalW.author.isNotBlank()) {
                        Text(
                            text = "@${modalW.author} · ${modalW.category}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.Mauve,
                        )
                    }
                    if (modalW.description.isNotBlank()) {
                        Text(
                            text = modalW.description,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextSecondary,
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (modalInstalled && owlStoreAppsMode) {
                        Button(
                            onClick = {
                                val f = WidgetStore.installedAppFileFor(modalW)
                                previewModalWidget = null
                                WorkspaceState.activeOwlAppFile = f
                            }
                        ) {
                            Text("run")
                        }
                    }
                    Button(
                        onClick = {
                            if (modalInstalled) {
                                if (owlStoreAppsMode) {
                                    WidgetStore.removeApp(modalW)
                                    refreshApps()
                                } else {
                                    WidgetStore.removeWidget(modalW)
                                }
                                widgetInstallNonce++
                                previewModalWidget = null
                            } else {
                                busyWidgetId = modalW.id
                                scope.launch {
                                    val res =
                                        if (owlStoreAppsMode) WidgetStore.installApp(modalW)
                                        else WidgetStore.installWidget(modalW)
                                    res.onSuccess {
                                        widgetInstallNonce++
                                        if (owlStoreAppsMode) refreshApps()
                                        Toast.makeText(context, "✔ ${modalW.name} instalado!", Toast.LENGTH_SHORT).show()
                                    }
                                    busyWidgetId = null
                                    previewModalWidget = null
                                }
                            }
                        }
                    ) {
                        Text(if (modalInstalled) stringResource(strings.remove_btn) else stringResource(strings.install_btn))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { previewModalWidget = null }) { Text(stringResource(strings.close_btn)) }
            },
        )
    }

    // ── Diálogo: Configurar App (Long Press) ou Novo App ─────────────────────
    val targetEdit = editingApp
    if (targetEdit != null || showNewAppDialog) {
        var nameInput by remember(targetEdit, showNewAppDialog) { mutableStateOf(targetEdit?.name ?: "") }
        var execInput by remember(targetEdit, showNewAppDialog) { mutableStateOf(targetEdit?.exec ?: "") }
        var pinHome by remember(targetEdit, showNewAppDialog) { mutableStateOf(targetEdit?.isPinnedToHome ?: true) }

        AlertDialog(
            onDismissRequest = {
                editingApp = null
                showNewAppDialog = false
            },
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            title = {
                Text(
                    text = if (targetEdit != null) "┌─ config: ${targetEdit.name}" else "┌─ novo app terminal",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text(stringResource(strings.name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = execInput,
                        onValueChange = { execInput = it },
                        label = { Text(stringResource(strings.omarchy_command_exec_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Surface(
                        onClick = { pinHome = !pinHome },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = OmarchyTokens.windowBorder(pinHome),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (pinHome) "[x] Fixar na tela inicial" else "[ ] Fixar na tela inicial",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (pinHome) OmarchyTokens.Green else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        )
                    }
                    if (targetEdit?.sourceFile != null) {
                        Surface(
                            onClick = {
                                val srcFile = targetEdit.sourceFile
                                val pkgCandidate = targetEdit.id.replace("_", "-").replace(Regex("""[^a-zA-Z0-9.+-]"""), "")
                                val isOwl = targetEdit.type == "owl"
                                runCatching {
                                    srcFile.delete()
                                    if (isOwl) {
                                        val parent = srcFile.parentFile
                                        if (parent != null && parent.name != "omarchy-apps" && parent.name != "apps" && parent.listFiles().isNullOrEmpty()) {
                                            parent.delete()
                                        }
                                    }
                                }
                                editingApp = null
                                widgetInstallNonce++
                                refreshApps()
                                if (!isOwl && pkgCandidate.isNotBlank()) {
                                    scope.launch(Dispatchers.IO) {
                                        ShellUtils.runUbuntu(
                                            "/bin/bash",
                                            "-c",
                                            "if dpkg -s \"$pkgCandidate\" >/dev/null 2>&1; then DEBIAN_FRONTEND=noninteractive apt-get remove -y -qq \"$pkgCandidate\" && DEBIAN_FRONTEND=noninteractive apt-get autoremove -y -qq; fi",
                                            timeoutSeconds = 90,
                                        )
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(context, "✔ ${targetEdit.name} desinstalado", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    Toast.makeText(context, "✔ ${targetEdit.name} desinstalado", Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Desinstalar App",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Red,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val n = nameInput.trim()
                        val e = execInput.trim()
                        if (n.isNotEmpty() && e.isNotEmpty()) {
                            val id =
                                targetEdit?.id?.takeIf { it.isNotBlank() }
                                    ?: n.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9_-]"""), "_")
                            if (pinHome) {
                                saveArmacyAppManifest(id, n, e, "tui", e)
                            } else {
                                File(sandboxHomeDir(), ".config/armacy/apps/$id.json").delete()
                            }
                            refreshApps()
                        }
                        editingApp = null
                        showNewAppDialog = false
                    }
                ) {
                    Text(stringResource(strings.save_btn))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        editingApp = null
                        showNewAppDialog = false
                    }
                ) {
                    Text(stringResource(strings.cancel_btn))
                }
            },
        )
    }

    val filteredApps =
        remember(apps.size, searchQuery) {
            if (searchQuery.isBlank()) apps.toList()
            else
                apps.filter {
                    it.name.contains(searchQuery, ignoreCase = true) ||
                        it.exec.contains(searchQuery, ignoreCase = true)
                }
        }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // ── Barra Superior do Launcher + Loja TUI ────────────────────────────
        item {
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Surface(
                        onClick = { appsTab = 0 },
                        shape = OmarchyTokens.TagShape,
                        color = if (appsTab == 0) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                        border = OmarchyTokens.windowBorder(appsTab == 0),
                    ) {
                        Text(
                            text = "${stringResource(strings.launcher_label)} (${apps.size})",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (appsTab == 0) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        onClick = { appsTab = 1 },
                        shape = OmarchyTokens.TagShape,
                        color = if (appsTab == 1) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                        border = OmarchyTokens.windowBorder(appsTab == 1),
                    ) {
                        Text(
                            text = stringResource(strings.widgets_store_label),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (appsTab == 1) OmarchyTokens.Blue else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        onClick = { appsTab = 2 },
                        shape = OmarchyTokens.TagShape,
                        color = if (appsTab == 2) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                        border = OmarchyTokens.windowBorder(appsTab == 2),
                    ) {
                        Text(
                            text = stringResource(strings.terminal_store_label),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (appsTab == 2) OmarchyTokens.Mauve else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Surface(
                        onClick = { WorkspaceState.showX11Display = true },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = "x11",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }

                    Surface(
                        onClick = { showNewAppDialog = true },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = stringResource(strings.new_app_btn),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Green,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (appsTab == 1) {
            // ── LOJA DE WIDGETS (SimonSchubert/omarchy-widgets) ──────────────
            item {
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            OutlinedTextField(
                                value = widgetSearchQuery,
                                onValueChange = { widgetSearchQuery = it },
                                placeholder = { Text(stringResource(strings.search_widgets_hint)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                onClick = {
                                    scope.launch {
                                        isLoadingWidgets = true
                                        widgetStoreError = null
                                        if (owlStoreAppsMode) {
                                            WidgetStore.fetchAppsCatalog(forceRefresh = true).onSuccess { list ->
                                                storeOwlApps.clear()
                                                storeOwlApps.addAll(list)
                                            }.onFailure { err -> widgetStoreError = err.message ?: com.rk.resources.strings.omarchy_err_short.getString() }
                                        } else {
                                            WidgetStore.fetchCatalog(forceRefresh = true).onSuccess { list ->
                                                storeWidgets.clear()
                                                storeWidgets.addAll(list)
                                            }.onFailure { err -> widgetStoreError = err.message ?: com.rk.resources.strings.omarchy_err_short.getString() }
                                        }
                                        isLoadingWidgets = false
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = "↻",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Blue,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            listOf(false to "widgets", true to "owl apps").forEach { (isAppTab, lbl) ->
                                val sel = owlStoreAppsMode == isAppTab
                                Surface(
                                    onClick = {
                                        owlStoreAppsMode = isAppTab
                                        selectedStoreCategory = "all"
                                    },
                                    shape = OmarchyTokens.TagShape,
                                    color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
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
                            Spacer(modifier = Modifier.weight(1f))
                            val countText =
                                if (owlStoreAppsMode) "${storeOwlApps.size} apps"
                                else "${storeWidgets.size} widgets"
                            Text(
                                text = countText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                color = OmarchyTokens.TextMuted,
                            )
                        }
                        val activeCategories =
                            remember(owlStoreAppsMode, storeOwlApps.size, storeWidgets.size) {
                                val src = if (owlStoreAppsMode) storeOwlApps else storeWidgets
                                listOf("all") + src.map { it.category.lowercase() }.filter { it.isNotBlank() }.distinct().sorted()
                            }
                        if (activeCategories.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                activeCategories.forEach { cat ->
                                    val sel = selectedStoreCategory == cat
                                    Surface(
                                        onClick = { selectedStoreCategory = cat },
                                        shape = OmarchyTokens.TagShape,
                                        color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.VoidBg,
                                        border = BorderStroke(1.dp, if (sel) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle),
                                    ) {
                                        Text(
                                            text = cat,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextMuted,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isLoadingWidgets) {
                item {
                    Text(
                        text = stringResource(strings.loading_store),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OmarchyTokens.TextMuted,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            } else if (widgetStoreError != null) {
                item {
                    Text(
                        text = "${com.rk.resources.strings.omarchy_err_short.getString()}: $widgetStoreError",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OmarchyTokens.Red,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            } else {
                val activeList = if (owlStoreAppsMode) storeOwlApps else storeWidgets
                val filteredStoreWidgets =
                    activeList.filter { w ->
                        val catOk = selectedStoreCategory == "all" || w.category.equals(selectedStoreCategory, ignoreCase = true)
                        val queryOk =
                            widgetSearchQuery.isBlank() ||
                                w.name.contains(widgetSearchQuery, ignoreCase = true) ||
                                w.author.contains(widgetSearchQuery, ignoreCase = true) ||
                                w.category.contains(widgetSearchQuery, ignoreCase = true) ||
                                w.description.contains(widgetSearchQuery, ignoreCase = true)
                        catOk && queryOk
                    }
                items(filteredStoreWidgets, key = { it.id }) { entry ->
                    val installed =
                        remember(entry.id, widgetInstallNonce, owlStoreAppsMode) {
                            if (owlStoreAppsMode) WidgetStore.isAppInstalled(entry)
                            else WidgetStore.isInstalled(entry)
                        }
                    val isBusy = busyWidgetId == entry.id
                    var previewBmp by remember(entry.id) { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(entry.id) {
                        if (previewBmp == null && entry.previewUrl != null) {
                            previewBmp = WidgetStore.loadPreviewBitmap(entry)
                        }
                    }
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(installed),
                        modifier = Modifier.fillMaxWidth().clickable { previewModalWidget = entry },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            val thumbW = if (owlStoreAppsMode) 52.dp else 64.dp
                            val thumbH = if (owlStoreAppsMode) 72.dp else 56.dp
                            Surface(
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, if (installed) OmarchyTokens.Cyan.copy(alpha = 0.5f) else OmarchyTokens.BorderSubtle),
                                modifier = Modifier.width(thumbW).height(thumbH),
                            ) {
                                if (previewBmp != null) {
                                    Image(
                                        bitmap = previewBmp!!,
                                        contentDescription = entry.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (owlStoreAppsMode) "◈" else "⊞",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 16.sp,
                                            color = OmarchyTokens.TextMuted,
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = entry.name,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Text(
                                        text = "[${entry.category}]",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp,
                                        color = OmarchyTokens.Cyan,
                                    )
                                    if (!owlStoreAppsMode) {
                                        Text(
                                            text = entry.sizeLabel,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.sp,
                                            color = OmarchyTokens.TextMuted,
                                        )
                                    }
                                }
                                if (entry.author.isNotBlank()) {
                                    Text(
                                        text = "@${entry.author}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp,
                                        color = OmarchyTokens.Mauve,
                                    )
                                }
                                if (entry.description.isNotBlank()) {
                                    Text(
                                        text = entry.description,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = OmarchyTokens.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                            if (installed && owlStoreAppsMode) {
                                Surface(
                                    onClick = { WorkspaceState.activeOwlAppFile = WidgetStore.installedAppFileFor(entry) },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.5f)),
                                ) {
                                    Text(
                                        text = "run",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Cyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    if (isBusy) return@Surface
                                    if (installed) {
                                        if (owlStoreAppsMode) {
                                            WidgetStore.removeApp(entry)
                                            refreshApps()
                                        } else {
                                            WidgetStore.removeWidget(entry)
                                        }
                                        widgetInstallNonce++
                                        Toast.makeText(context, "Removido", Toast.LENGTH_SHORT).show()
                                    } else {
                                        busyWidgetId = entry.id
                                        scope.launch {
                                            val res =
                                                if (owlStoreAppsMode) WidgetStore.installApp(entry)
                                                else WidgetStore.installWidget(entry)
                                            res.onSuccess {
                                                widgetInstallNonce++
                                                if (owlStoreAppsMode) refreshApps()
                                                Toast.makeText(
                                                    context,
                                                    if (owlStoreAppsMode) "✔ ${entry.name} instalado!"
                                                    else com.rk.resources.strings.omarchy_installed_home.getFilledString(entry.name),
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    "${com.rk.resources.strings.omarchy_err_short.getString()}: ${err.message}",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                            busyWidgetId = null
                                        }
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border =
                                    BorderStroke(
                                        1.dp,
                                        if (installed) OmarchyTokens.Red.copy(alpha = 0.5f)
                                        else OmarchyTokens.Green.copy(alpha = 0.5f),
                                    ),
                            ) {
                                Text(
                                    text =
                                        when {
                                            isBusy -> "..."
                                            installed -> stringResource(strings.remove_btn)
                                            else -> stringResource(strings.install_btn)
                                        },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (installed) OmarchyTokens.Red else OmarchyTokens.Green,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                        }
                    }
                }
            }
        } else if (appsTab == 2) {
            // ── MODO LOJA DE APPS DE TERMINAL (APT + BUSCA REAL) ─────────────
            item {
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            OutlinedTextField(
                                value = customPkgInput,
                                onValueChange = { customPkgInput = it },
                                placeholder = { Text("buscar ou instalar pacote apt (ex: btop, vim)...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                onClick = {
                                    val q = customPkgInput.trim()
                                    if (q.isNotEmpty() && !isSearchingApt) {
                                        isSearchingApt = true
                                        scope.launch(Dispatchers.IO) {
                                            val safeQ = q.replace(Regex("""[^a-zA-Z0-9._+-]"""), "")
                                            val res =
                                                ShellUtils.runUbuntu(
                                                    "/bin/bash",
                                                    "-c",
                                                    "apt-cache search '$safeQ' 2>/dev/null | head -n 40",
                                                    timeoutSeconds = 20,
                                                )
                                            val found =
                                                res.output.lineSequence().mapNotNull { line ->
                                                    val idx = line.indexOf(" - ")
                                                    if (idx > 0) {
                                                        val p = line.substring(0, idx).trim()
                                                        val d = line.substring(idx + 3).trim()
                                                        StoreAppItem(p, p, "apt", d, p)
                                                    } else null
                                                }.toList()
                                            withContext(Dispatchers.Main) {
                                                aptSearchResults.clear()
                                                aptSearchResults.addAll(found)
                                                isSearchingApt = false
                                            }
                                        }
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Cyan),
                            ) {
                                Text(
                                    text = if (isSearchingApt) "..." else stringResource(strings.omarchy_search_action),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                )
                            }
                            Surface(
                                onClick = {
                                    val pkg = customPkgInput.trim()
                                    if (pkg.isNotEmpty()) {
                                        installStorePackage(pkg, pkg, pkg)
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Mauve),
                            ) {
                                Text(
                                    text = if (installingPkg != null) "..." else stringResource(strings.omarchy_install_action),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Mauve,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("all" to stringResource(strings.omarchy_all_filter), "sys" to "sys", "arqs" to stringResource(strings.omarchy_files_filter), "edit" to "edit", "dev" to "dev", "web" to "web")
                                .forEach { (k, lbl) ->
                                    val sel = storeFilter == k
                                    Surface(
                                        onClick = { storeFilter = k },
                                        shape = OmarchyTokens.TagShape,
                                        color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                                        border = OmarchyTokens.windowBorder(sel),
                                    ) {
                                        Text(
                                            text = lbl,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            if (aptSearchResults.isNotEmpty()) {
                                Surface(
                                    onClick = { aptSearchResults.clear() },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = OmarchyTokens.SubtleBorder,
                                ) {
                                    Text(
                                        text = stringResource(strings.omarchy_clear_count, aptSearchResults.size),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = OmarchyTokens.Yellow,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val storeItemsToShow =
                if (aptSearchResults.isNotEmpty()) {
                    aptSearchResults.toList()
                } else {
                    STORE_CATALOG.filter { item ->
                        (storeFilter == "all" || item.category == storeFilter) &&
                            (customPkgInput.isBlank() ||
                                item.name.contains(customPkgInput, ignoreCase = true) ||
                                item.desc.contains(customPkgInput, ignoreCase = true))
                    }
                }

            items(storeItemsToShow) { item ->
                val isInstalling = installingPkg == item.pkg
                Surface(
                    shape = OmarchyTokens.WindowShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.SubtleBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                    text = "[${item.category}]",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = OmarchyTokens.Cyan,
                                )
                            }
                            Text(
                                text = item.desc,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = OmarchyTokens.TextSecondary,
                            )
                        }
                        Surface(
                            onClick = { installStorePackage(item.pkg, item.name, item.launchCmd) },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.6f)),
                        ) {
                            Text(
                                text = if (isInstalling) "instalando..." else "instalar",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Green,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        } else {
            // ── MODO LAUNCHER TUI (GRADE DE APPS + LONG PRESS CONFIG) ────────
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(strings.search_app_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (filteredApps.isEmpty()) {
                item {
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(false),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(strings.no_launcher_apps),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            } else {
                val rows = filteredApps.chunked(2)
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowItems.forEach { app ->
                            Surface(
                                shape = OmarchyTokens.WindowShape,
                                color = OmarchyTokens.WindowBg,
                                border = OmarchyTokens.windowBorder(false),
                                modifier =
                                    Modifier.weight(1f)
                                        .height(64.dp)
                                        .combinedClickable(
                                            onClick = { launchItem(app) },
                                            onLongClick = { editingApp = app },
                                        ),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = ">_",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.Cyan,
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = "[tui]",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = OmarchyTokens.Green,
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = app.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.exec,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = OmarchyTokens.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

private fun saveArmacyAppManifest(id: String, name: String, exec: String, type: String, summary: String) {
    runCatching {
        val dir = File(sandboxHomeDir(), ".config/armacy/apps").apply { mkdirs() }
        val obj =
            JSONObject().apply {
                put("name", name)
                put("exec", exec)
                put("type", type)
                put("summary", summary)
            }
        File(dir, "$id.json").writeText(obj.toString(2))
    }
}

private fun scanTerminalLauncherApps(): List<LauncherAppItem> {
    val result = mutableListOf<LauncherAppItem>()
    val userDir = File(sandboxHomeDir(), ".config/armacy/apps")
    if (userDir.isDirectory) {
        userDir.listFiles { f -> f.isFile && f.extension == "json" }?.forEach { f ->
            runCatching {
                val obj = JSONObject(f.readText())
                val name = obj.optString("name").trim()
                val exec = obj.optString("exec").trim()
                val summary = obj.optString("summary", exec).trim()
                if (name.isNotEmpty() && exec.isNotEmpty()) {
                    result +=
                        LauncherAppItem(
                            id = f.nameWithoutExtension,
                            name = name,
                            exec = exec,
                            type = "tui",
                            summary = summary,
                            sourceFile = f,
                            isPinnedToHome = true,
                        )
                }
            }
        }
    }
    val owlAppDirs =
        listOf(
            File(sandboxHomeDir(), ".config/omarchy-apps"),
            File(sandboxHomeDir(), ".config/omalauncher/apps"),
            File(sandboxHomeDir(), ".config/omarchy/apps"),
            File(sandboxHomeDir(), ".config/armacy/apps"),
        )
    val seenOwlPaths = mutableSetOf<String>()
    owlAppDirs.filter { it.isDirectory }.forEach { dir ->
        val direct = dir.listFiles { f -> f.isFile && f.extension.equals("owl", ignoreCase = true) }?.toList() ?: emptyList()
        val nested =
            dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.flatMap { sub ->
                val preferred = sub.resolve("app.owl").takeIf { it.isFile }
                if (preferred != null) listOf(preferred)
                else sub.listFiles { f -> f.isFile && f.extension.equals("owl", ignoreCase = true) }?.toList() ?: emptyList()
            } ?: emptyList()
        (direct + nested).forEach { f ->
            if (seenOwlPaths.add(f.absolutePath)) {
                val slug =
                    if (f.name.equals("app.owl", ignoreCase = true)) f.parentFile?.name ?: f.nameWithoutExtension
                    else f.nameWithoutExtension
                val headerName =
                    runCatching {
                        f.bufferedReader().use { br ->
                            var found: String? = null
                            repeat(12) {
                                val line = br.readLine() ?: return@repeat
                                val m = Regex("""^(?:app|widget)\s+"([^"]+)"""").find(line.trim())
                                if (m != null) {
                                    found = m.groupValues[1]
                                    return@repeat
                                }
                            }
                            found
                        }
                    }.getOrNull()
                result +=
                    LauncherAppItem(
                        id = "owl_$slug",
                        name = headerName?.ifBlank { null } ?: slug,
                        exec = f.absolutePath,
                        type = "owl",
                        summary = "Armacy App (OWL)",
                        sourceFile = f,
                        isPinnedToHome = false,
                    )
            }
        }
    }
    return result.sortedBy { it.name.lowercase(Locale.ROOT) }
}
