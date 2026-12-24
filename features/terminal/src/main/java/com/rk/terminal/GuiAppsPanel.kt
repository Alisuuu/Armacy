package com.rk.terminal

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import com.rk.resources.getFilledString
import com.rk.resources.getString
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
    val type: String = "tui", // "owl" | "tui" | "flatpak"
    val summary: String,
    val sourceFile: File? = null,
    val isPinnedToHome: Boolean = false,
)

/**
 * Launcher unificado de Apps (OWL, Terminal/TUI e Flatpak).
 * A Loja (APT, Flatpak, Widgets, OWL Apps) fica na aba dedicada WorkspaceMode.STORE.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GuiAppsPanel(
    scope: CoroutineScope,
    terminalActivity: Terminal? = null,
    onRunInTerminal: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("all") } // all | owl | tui | flatpak

    val apps = remember { mutableStateListOf<LauncherAppItem>() }
    var isRefreshing by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<LauncherAppItem?>(null) }
    var showNewAppDialog by remember { mutableStateOf(false) }

    fun refreshApps() {
        isRefreshing = true
        scope.launch(Dispatchers.IO) {
            val scanned = scanTerminalLauncherApps().toMutableList()
            val flatpaks =
                runCatching { FlatpakManager.listInstalledApps() }
                    .getOrDefault(emptyList())
                    .map { fp ->
                        LauncherAppItem(
                            id = fp.appId,
                            name = fp.name,
                            exec = "flatpak run --user ${fp.appId}",
                            type = "flatpak",
                            summary = fp.appId,
                        )
                    }
            scanned.addAll(flatpaks)
            val sorted = scanned.sortedBy { it.name.lowercase(Locale.ROOT) }
            withContext(Dispatchers.Main) {
                apps.clear()
                apps.addAll(sorted)
                isRefreshing = false
            }
        }
    }

    // Semeia os apps OWL embutidos na primeira execução e carrega a lista.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching {
                val destDir = File(sandboxHomeDir(), ".config/omarchy-apps").apply { mkdirs() }
                val names = context.assets.list("owl-tools")?.filter { it.endsWith(".owl") }.orEmpty()
                names.forEach { name ->
                    val target = File(destDir, name)
                    val assetBytes = context.assets.open("owl-tools/$name").use { it.readBytes() }
                    if (!target.exists() || !target.readBytes().contentEquals(assetBytes)) {
                        target.writeBytes(assetBytes)
                    }
                }
            }
        }
        refreshApps()
    }

    Column(modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg)) {
        val activeX11 = WorkspaceState.activeX11Tab
        if (activeX11 != null) {
            NativeDisplayView(
                displayNum = activeX11.displayNum,
                appTitle = activeX11.title,
                onClose = { WorkspaceState.closeAppTab(activeX11.id, context) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            return@Column
        }

        if (WorkspaceState.activeOwlAppFile != null) {
            val owlFile = WorkspaceState.activeOwlAppFile!!
            OwlAppInlineContent(
                owlFile = owlFile,
                onDismiss = { WorkspaceState.closeAppTab("owl:${owlFile.absolutePath}") },
            )
            return@Column
        }

    fun launchItem(item: LauncherAppItem) {
        if (item.type == "owl" && item.sourceFile != null) {
            WorkspaceState.showX11Display = false
            WorkspaceState.activeOwlAppFile = item.sourceFile
            TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
            return
        }
        if (item.type == "flatpak") {
            WorkspaceState.activeOwlAppFile = null
            val disp = WorkspaceState.openX11AppTab(item.name)
            TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
            onRunInTerminal(FlatpakManager.buildLaunchX11Command(item.id, disp) + "\n")
            return
        }
        if (item.type == "x11") {
            WorkspaceState.activeOwlAppFile = null
            val disp = WorkspaceState.openX11AppTab(item.name)
            TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
            val safeLog = item.id.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            val env =
                "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy ALSOFT_DRIVERS=null SDL_VIDEODRIVER=x11 LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3 MOZ_DISABLE_CONTENT_SANDBOX=1 MOZ_DISABLE_SOCKET_PROCESS_SANDBOX=1 MOZ_DISABLE_GMP_SANDBOX=1 MOZ_DISABLE_RDD_SANDBOX=1 MOZ_ENABLE_WAYLAND=0"
            val waitSock = "i=0; while [ ! -S /tmp/.X11-unix/X$disp ] && [ \$i -lt 30 ]; do sleep 0.15; i=\$((i+1)); done"
            onRunInTerminal("$env; $waitSock; DISPLAY=:$disp nohup ${item.exec} >/tmp/x11-${safeLog}.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-$disp.pid\n")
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

    // ── Diálogo: Configurar App (Long Press) ou Novo App ─────────────────────
    val targetEdit = editingApp
    if (targetEdit != null || showNewAppDialog) {
        var nameInput by remember(targetEdit, showNewAppDialog) { mutableStateOf(targetEdit?.name ?: "") }
        var execInput by remember(targetEdit, showNewAppDialog) { mutableStateOf(targetEdit?.exec ?: "") }
        var typeInput by remember(targetEdit, showNewAppDialog) {
            mutableStateOf(targetEdit?.type?.takeIf { it == "x11" || it == "tui" } ?: "x11")
        }
        var pinHome by remember(targetEdit, showNewAppDialog) { mutableStateOf(targetEdit?.isPinnedToHome ?: true) }
        val isFlatpakEdit = targetEdit?.type == "flatpak"

        AlertDialog(
            onDismissRequest = {
                editingApp = null
                showNewAppDialog = false
            },
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            title = {
                Text(
                    text = if (targetEdit != null) stringResource(strings.launcher_config_title, targetEdit.name) else stringResource(strings.launcher_new_app_title),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isFlatpakEdit && targetEdit != null) {
                        Text(
                            text = stringResource(strings.launcher_flatpak_id, targetEdit.id),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextSecondary,
                        )
                        Surface(
                            onClick = {
                                val appId = targetEdit.id
                                editingApp = null
                                scope.launch(Dispatchers.IO) {
                                    val safeId = appId.replace(Regex("""[^a-zA-Z0-9._-]"""), "")
                                    val slug = safeId.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                                    val uninstallCmd =
                                        """
                                        flatpak uninstall -y --user "$safeId" >/dev/null 2>&1 || flatpak uninstall -y "$safeId" >/dev/null 2>&1 || true
                                        rm -rf "${'$'}HOME/.local/share/armacy-appimages/$slug" \
                                            "${'$'}HOME/.local/share/flatpak/app/$safeId" \
                                            "${'$'}HOME/.config/armacy/apps/flatpak_$slug.json" \
                                            "${'$'}HOME/.config/armacy/apps/appimage_$slug.json" \
                                            "${'$'}HOME/.local/share/applications/$safeId.desktop" 2>/dev/null || true
                                        [ ! -d "${'$'}HOME/.local/share/armacy-appimages/$slug" ] && [ ! -d "${'$'}HOME/.local/share/flatpak/app/$safeId" ]
                                        """.trimIndent()
                                    val res = ShellUtils.runUbuntu("/bin/bash", "-c", uninstallCmd, timeoutSeconds = 90)
                                    withContext(Dispatchers.Main) {
                                        if (res.exitCode == 0) {
                                            Toast.makeText(context, strings.store_removed_toast.getFilledString(safeId), Toast.LENGTH_SHORT).show()
                                            refreshApps()
                                        } else {
                                            Toast.makeText(context, strings.store_remove_error_toast.getFilledString(safeId), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(strings.launcher_uninstall_flatpak),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Red,
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            label = { Text(stringResource(strings.name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("x11" to "X11 (GUI)", "tui" to "TUI (Terminal)").forEach { (tKey, tLabel) ->
                                val sel = typeInput == tKey
                                val tColor = if (tKey == "x11") OmarchyTokens.Blue else OmarchyTokens.Green
                                Surface(
                                    onClick = { typeInput = tKey },
                                    shape = OmarchyTokens.TagShape,
                                    color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, if (sel) tColor else OmarchyTokens.BorderSubtle),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = "[$tLabel]",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (sel) tColor else OmarchyTokens.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = execInput,
                            onValueChange = { execInput = it },
                            label = { Text(stringResource(strings.omarchy_command_exec_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("x11" to "X11 (GUI)", "tui" to "TUI (Terminal)").forEach { (tKey, tLabel) ->
                                val sel = typeInput == tKey
                                val tColor = if (tKey == "x11") OmarchyTokens.Blue else OmarchyTokens.Green
                                Surface(
                                    onClick = { typeInput = tKey },
                                    shape = OmarchyTokens.TagShape,
                                    color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, if (sel) tColor else OmarchyTokens.BorderSubtle),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = "[$tLabel]",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (sel) tColor else OmarchyTokens.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                        Surface(
                            onClick = { pinHome = !pinHome },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = OmarchyTokens.windowBorder(pinHome),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (pinHome) stringResource(strings.launcher_pin_home_on) else stringResource(strings.launcher_pin_home_off),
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
                                                Toast.makeText(context, strings.launcher_uninstalled_toast.getFilledString(targetEdit.name), Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    } else {
                                        Toast.makeText(context, strings.launcher_uninstalled_toast.getFilledString(targetEdit.name), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.PanelBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(modifier = Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(strings.launcher_uninstall_app),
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
            },
            confirmButton = {
                if (!isFlatpakEdit) {
                    Button(
                        onClick = {
                            val n = nameInput.trim()
                            val e = execInput.trim()
                            if (n.isNotEmpty() && e.isNotEmpty()) {
                                val id =
                                    targetEdit?.id?.takeIf { it.isNotBlank() }
                                        ?: n.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9_-]"""), "_")
                                if (pinHome) {
                                    saveArmacyAppManifest(id, n, e, typeInput, e)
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
                } else if (targetEdit != null) {
                    Button(
                        onClick = {
                            val app = targetEdit
                            editingApp = null
                            launchItem(app)
                        }
                    ) {
                        Text(stringResource(strings.store_open))
                    }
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
        remember(apps.size, searchQuery, typeFilter) {
            apps.filter { app ->
                val typeOk = typeFilter == "all" || app.type == typeFilter
                val qOk =
                    searchQuery.isBlank() ||
                        app.name.contains(searchQuery, ignoreCase = true) ||
                        app.exec.contains(searchQuery, ignoreCase = true) ||
                        app.summary.contains(searchQuery, ignoreCase = true)
                typeOk && qOk
            }
        }

    val owlCount = remember(apps.size) { apps.count { it.type == "owl" } }
    val x11Count = remember(apps.size) { apps.count { it.type == "x11" } }
    val tuiCount = remember(apps.size) { apps.count { it.type == "tui" } }
    val fpCount = remember(apps.size) { apps.count { it.type == "flatpak" } }

    val appsListState = rememberLazyListState()
    LaunchedEffect(typeFilter) {
        appsListState.scrollToItem(0)
    }

    LazyColumn(
        state = appsListState,
        modifier = Modifier.weight(1f).fillMaxWidth().background(OmarchyTokens.VoidBg).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // ── Barra Superior Organizada do Launcher ────────────────────────────
        item {
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = "${stringResource(strings.launcher_label)} (${apps.size})",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                        )
                        Spacer(modifier = Modifier.weight(1f))

                        Surface(
                            onClick = { TilingManager.focusOrOpenSingle(WorkspaceMode.STORE) },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Mauve.copy(alpha = 0.6f)),
                        ) {
                            Text(
                                text = stringResource(strings.store_shortcut, stringResource(strings.ws_store)),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Mauve,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }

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
                            onClick = { refreshApps() },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
                        ) {
                            Text(
                                text = if (isRefreshing) "..." else "↻",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Blue,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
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

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(strings.search_app_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "all" to stringResource(strings.launcher_filter_all, apps.size),
                            "owl" to stringResource(strings.launcher_filter_owl, owlCount),
                            "x11" to stringResource(strings.launcher_filter_x11, x11Count),
                            "tui" to stringResource(strings.launcher_filter_tui, tuiCount),
                            "flatpak" to stringResource(strings.launcher_filter_flatpak, fpCount),
                        ).forEach { (k, lbl) ->
                            val sel = typeFilter == k
                            val accent =
                                when (k) {
                                    "owl" -> OmarchyTokens.Cyan
                                    "x11" -> OmarchyTokens.Blue
                                    "tui" -> OmarchyTokens.Green
                                    "flatpak" -> OmarchyTokens.Mauve
                                    else -> OmarchyTokens.Blue
                                }
                            Surface(
                                onClick = { typeFilter = k },
                                shape = OmarchyTokens.TagShape,
                                color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.VoidBg,
                                border = BorderStroke(1.dp, if (sel) accent else OmarchyTokens.BorderSubtle),
                            ) {
                                Text(
                                    text = lbl,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (sel) accent else OmarchyTokens.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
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
                        val iconGlyph =
                            when (app.type) {
                                "owl" -> "◈"
                                "x11" -> "❖"
                                "flatpak" -> "▣"
                                else -> ">_"
                            }
                        val iconColor =
                            when (app.type) {
                                "owl" -> OmarchyTokens.Cyan
                                "x11" -> OmarchyTokens.Blue
                                "flatpak" -> OmarchyTokens.Mauve
                                else -> OmarchyTokens.Green
                            }
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.windowBorder(false),
                            modifier =
                                Modifier.weight(1f)
                                    .height(66.dp)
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
                                        text = iconGlyph,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = iconColor,
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = "[${app.type}]",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.5.sp,
                                        color = iconColor,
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
                                        text = app.summary,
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

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
    }
}

internal fun saveArmacyAppManifest(id: String, name: String, exec: String, type: String, summary: String) {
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
                val itemType = obj.optString("type", "tui").trim().ifBlank { "tui" }
                val summary = obj.optString("summary", exec).trim()
                if (name.isNotEmpty() && exec.isNotEmpty()) {
                    result +=
                        LauncherAppItem(
                            id = f.nameWithoutExtension,
                            name = name,
                            exec = exec,
                            type = itemType,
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
                        summary = strings.launcher_owl_summary.getString(),
                        sourceFile = f,
                        isPinnedToHome = false,
                    )
            }
        }
    }
    return result.sortedBy { it.name.lowercase(Locale.ROOT) }
}
