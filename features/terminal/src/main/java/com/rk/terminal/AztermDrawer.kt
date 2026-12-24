package com.rk.terminal

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.rk.components.SingleInputDialog
import com.rk.resources.drawables
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Tamanho legível em bytes — usado no toast do "Limpar Cache de Build". */
private fun formatBytes(bytes: Long): String =
    when {
        bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024))
        bytes >= 1024L -> String.format(Locale.US, "%.0f kB", bytes / 1024.0)
        else -> "$bytes B"
    }

/** Soma dos tamanhos de todos os arquivos da árvore (o que o limpar vai liberar). */
private fun dirSize(file: File): Long =
    if (file.isDirectory) {
        file.listFiles()?.sumOf { child -> dirSize(child) } ?: 0L
    } else {
        file.length()
    }

fun launchToolInNewSession(
    toolName: String,
    terminalActivity: Terminal,
    coroutineScope: CoroutineScope,
    drawerState: DrawerState? = null,
    targetDir: String? = null,
    initialPrompt: String? = null,
) {
    val binder = terminalActivity.sessionBinder?.get() ?: return
    val svc = binder.getService()
    val isCustom =
        targetDir != null &&
            targetDir.isNotBlank() &&
            targetDir != "/sdcard" &&
            targetDir != "/sdcard/" &&
            targetDir != "/storage/emulated/0" &&
            targetDir != "/storage/emulated/0/"
    val activeDir = if (isCustom) targetDir else "/home"

    val baseName =
        when (toolName.lowercase(Locale.ROOT)) {
            "opencode" -> "OpenCode"
            "antigravity", "agy" -> "Antigravity"
            "claude" -> "Claude"
            "codex" -> "Codex"
            "gemini" -> "Gemini"
            "aider" -> "Aider"
            "goose" -> "Goose"
            "kilocode" -> "Kilo Code"
            "cline" -> "Cline"
            "qwen" -> "Qwen Code"
            "copilot" -> "Copilot"
            "crush" -> "Crush"
            "droid" -> "Droid"
            "amp" -> "Amp"
            "auggie" -> "Auggie"
            else -> "Terminal"
        }
    var sessionName = baseName
    var counter = 2
    while (sessionName in svc.sessionList) {
        sessionName = "$baseName #$counter"
        counter++
    }

    val escapedPrompt = initialPrompt?.replace("'", "'\"'\"'")
    val promptArg =
        if (!escapedPrompt.isNullOrBlank()) " --prompt '$escapedPrompt'" else ""
    val posPromptArg =
        if (!escapedPrompt.isNullOrBlank()) " '$escapedPrompt'" else ""
    val geminiPromptArg =
        if (!escapedPrompt.isNullOrBlank()) " -i '$escapedPrompt'" else ""
    val aiderPromptArg =
        if (!escapedPrompt.isNullOrBlank()) " --message '$escapedPrompt'" else ""

    val script =
        when (toolName.lowercase(Locale.ROOT)) {
            "opencode" ->
                """
                export PATH="${'$'}HOME/.opencode/bin:${'$'}HOME/.local/bin:${'$'}PATH"
                if ! command -v opencode >/dev/null 2>&1 && [ ! -x "${'$'}HOME/.opencode/bin/opencode" ]; then
                    if [ -x "/home/.opencode/bin/opencode" ]; then
                        mkdir -p "${'$'}HOME/.opencode/bin"
                        cp -p "/home/.opencode/bin/opencode" "${'$'}HOME/.opencode/bin/opencode"
                    else
                        echo "=== Instalando OpenCode ==="
                        if ! command -v curl >/dev/null 2>&1 || ! command -v unzip >/dev/null 2>&1; then
                            apt-get update -qq 2>/dev/null || true
                            apt-get install -y -qq curl ca-certificates unzip tar >/dev/null 2>&1 || true
                        fi
                        if ! (curl -fsSL https://opencode.ai/install | bash); then
                            echo "! Falha no instalador oficial; tentando via npm (opencode-ai)..."
                            if command -v npm >/dev/null 2>&1; then
                                npm install -g opencode-ai
                            fi
                        fi
                    fi
                fi
                export PATH="${'$'}HOME/.opencode/bin:${'$'}HOME/.local/bin:${'$'}PATH"
                if command -v opencode >/dev/null 2>&1; then
                    clear
                    opencode$promptArg
                elif [ -x "${'$'}HOME/.opencode/bin/opencode" ]; then
                    clear
                    "${'$'}HOME/.opencode/bin/opencode"$promptArg
                else
                    echo "Erro ao iniciar OpenCode. Verifique o log acima."
                fi
                """
                    .trimIndent()

            "antigravity", "agy" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}PATH"
                if ! command -v agy >/dev/null 2>&1 && [ ! -x "${'$'}HOME/.local/bin/agy" ]; then
                    if [ -x "/home/.local/bin/agy" ]; then
                        mkdir -p "${'$'}HOME/.local/bin"
                        cp -p "/home/.local/bin/agy" "${'$'}HOME/.local/bin/agy"
                    else
                        echo "=== Instalando Antigravity CLI (agy) ==="
                        curl -fsSL https://antigravity.google/cli/install.sh | bash
                    fi
                fi
                export PATH="${'$'}HOME/.local/bin:${'$'}PATH"
                clear
                if command -v agy >/dev/null 2>&1; then
                    agy
                elif [ -x "${'$'}HOME/.local/bin/agy" ]; then
                    "${'$'}HOME/.local/bin/agy"
                else
                    echo "Erro ao iniciar Antigravity CLI (agy). Verifique sua conexao."
                fi
                """
                    .trimIndent()

            "claude" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v claude >/dev/null 2>&1; then
                    echo "=== Instalando Claude Code CLI ==="
                    npm install -g @anthropic-ai/claude-code
                fi
                clear
                claude$posPromptArg
                """
                    .trimIndent()

            "codex" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v codex >/dev/null 2>&1; then
                    echo "=== Instalando OpenAI Codex CLI ==="
                    npm install -g @openai/codex
                fi
                clear
                codex$posPromptArg
                """
                    .trimIndent()

            "gemini" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v gemini >/dev/null 2>&1; then
                    echo "=== Instalando Google Gemini CLI ==="
                    npm install -g @google/gemini-cli
                fi
                clear
                gemini$geminiPromptArg
                """
                    .trimIndent()

            "aider" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}PATH"
                if ! command -v aider >/dev/null 2>&1; then
                    echo "=== Instalando Aider ==="
                    pip install --user aider-chat || pip3 install --break-system-packages aider-chat
                fi
                clear
                aider$aiderPromptArg
                """
                    .trimIndent()

            "goose" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}PATH"
                if ! command -v goose >/dev/null 2>&1; then
                    echo "=== Instalando Goose ==="
                    curl -fsSL https://github.com/block/goose/releases/download/stable/download_cli.sh | bash
                fi
                clear
                goose session
                """
                    .trimIndent()

            "kilocode" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v kilocode >/dev/null 2>&1; then
                    echo "=== Instalando Kilo Code CLI ==="
                    npm install -g @kilocode/cli
                fi
                clear
                kilocode$posPromptArg
                """
                    .trimIndent()

            "cline" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v cline >/dev/null 2>&1; then
                    echo "=== Instalando Cline CLI ==="
                    npm install -g cline
                fi
                clear
                cline$posPromptArg
                """
                    .trimIndent()

            "qwen" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v qwen >/dev/null 2>&1; then
                    echo "=== Instalando Qwen Code CLI ==="
                    npm install -g @qwen-code/qwen-code
                fi
                clear
                qwen$posPromptArg
                """
                    .trimIndent()

            "copilot" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v copilot >/dev/null 2>&1; then
                    echo "=== Instalando GitHub Copilot CLI ==="
                    npm install -g @github/copilot
                fi
                clear
                copilot$posPromptArg
                """
                    .trimIndent()

            "crush" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v crush >/dev/null 2>&1; then
                    echo "=== Instalando Charm Crush ==="
                    npm install -g @charmland/crush
                fi
                clear
                crush
                """
                    .trimIndent()

            "droid" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.factory/bin:${'$'}PATH"
                if ! command -v droid >/dev/null 2>&1; then
                    echo "=== Instalando Factory Droid CLI ==="
                    curl -fsSL https://app.factory.ai/cli | sh
                fi
                clear
                droid
                """
                    .trimIndent()

            "amp" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v amp >/dev/null 2>&1; then
                    echo "=== Instalando Sourcegraph Amp CLI ==="
                    npm install -g @sourcegraph/amp
                fi
                clear
                amp
                """
                    .trimIndent()

            "auggie" ->
                """
                export PATH="${'$'}HOME/.local/bin:${'$'}HOME/.npm-global/bin:${'$'}PATH"
                if ! command -v auggie >/dev/null 2>&1; then
                    echo "=== Instalando Augment Auggie CLI ==="
                    npm install -g @augmentcode/auggie
                fi
                clear
                auggie
                """
                    .trimIndent()

            else -> null
        }

    coroutineScope.launch {
        drawerState?.close()
        val client = TerminalBackEnd()
        val info =
            binder.createSession(
                id = sessionName,
                client = client,
                activity = terminalActivity,
                cwd = activeDir,
                initScript = script,
            )
        terminalActivity.changeSession(info.id)
        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
    }
}

/** Abre um comando ou script em uma nova aba do terminal. */
fun runScriptInNewSession(
    title: String,
    cmd: String,
    terminalActivity: Terminal,
    coroutineScope: CoroutineScope,
    drawerState: DrawerState? = null,
    targetDir: String? = null,
) {
    val binder = terminalActivity.sessionBinder?.get() ?: return
    val svc = binder.getService()
    val isCustom =
        targetDir != null &&
            targetDir.isNotBlank() &&
            targetDir != "/sdcard" &&
            targetDir != "/sdcard/" &&
            targetDir != "/storage/emulated/0" &&
            targetDir != "/storage/emulated/0/"
    val activeDir = if (isCustom) targetDir else "/home"

    var sessionName = title
    var counter = 2
    while (sessionName in svc.sessionList) {
        sessionName = "$title #$counter"
        counter++
    }

    coroutineScope.launch {
        drawerState?.close()
        val client = TerminalBackEnd()
        val info =
            binder.createSession(
                id = sessionName,
                client = client,
                activity = terminalActivity,
                cwd = activeDir,
                initScript = cmd,
            )
        terminalActivity.changeSession(info.id)
    }
}

/** Cria um novo projeto Android a partir do modelo 0.zip embutido nos assets. */
fun createAppFromTemplate(
    appName: String,
    packageName: String,
    appVersion: String,
    destDir: File,
    context: Context,
): Boolean {
    return runCatching {
            if (!destDir.exists()) destDir.mkdirs()

            val assetStream =
                runCatching { context.assets.open("0.zip") }.getOrNull() ?: context.assets.open("terminal/0.zip")

            java.util.zip.ZipInputStream(assetStream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        outFile.outputStream().use { fos -> zis.copyTo(fos) }
                    }
                    entry = zis.nextEntry
                }
            }

            val buildGradle = File(destDir, "app/build.gradle.kts")
            if (buildGradle.exists()) {
                var text = buildGradle.readText()
                text = text.replace("com.nomedoprojeto", packageName)
                text = text.replace("versionName = \"1.0\"", "versionName = \"$appVersion\"")
                buildGradle.writeText(text)
            }

            val stringsXml = File(destDir, "app/src/main/res/values/strings.xml")
            if (stringsXml.exists()) {
                var text = stringsXml.readText()
                text =
                    text.replace(
                        "<string name=\"app_name\">app test</string>",
                        "<string name=\"app_name\">$appName</string>",
                    )
                stringsXml.writeText(text)
            }

            val gradlew = File(destDir, "gradlew")
            if (gradlew.exists()) {
                gradlew.setExecutable(true)
            }

            true
        }
        .getOrDefault(false)
}

/** Lê o caminho do projeto ativo gravado em $HOME/azterm/.ambiente */
fun readActiveProject(): String = ""

fun saveActiveProject(newPath: String) {}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val exp = (Math.log(bytes.toDouble()) / Math.log(1024.0)).toInt()
    val pre = "KMGTPE"[exp - 1]
    return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(1024.0, exp.toDouble()), pre)
}

@Composable
fun ColumnScope.TerminalDrawer(
    terminalActivity: Terminal,
    drawerState: DrawerState? = null,
    scope: CoroutineScope? = null,
) {
    val coroutineScope = scope ?: androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current
    val service = terminalActivity.sessionBinder?.get()?.getService()

    var showRenameDialog by rememberSaveable { mutableStateOf(false) }

    // Lista de projetos do usuário (adicionar com nome / gerenciar)
    var showProjectsDialog by rememberSaveable { mutableStateOf(false) }
    var showAddProjectDialog by rememberSaveable { mutableStateOf(false) }

    var sessionToRename by rememberSaveable { mutableStateOf("") }
    var renameValue by rememberSaveable { mutableStateOf("") }
    var renameError by rememberSaveable { mutableStateOf<String?>(null) }

    // Pasta atual do explorador — também na Activity pelo mesmo motivo: voltar ao
    // app depois de sair resetava a navegação pra /sdcard.
    val currentExplorerPath = terminalActivity.explorerPath
    var explorerRefreshTrigger by remember { mutableIntStateOf(0) }

    val activeSessionId = service?.currentSession?.value
    val activeSessionDir = activeSessionId?.let { id -> service?.getSessionPwd(id) }

    val resolvedProjectDir =
        remember(currentExplorerPath, activeSessionDir) {
            when {
                currentExplorerPath.isNotBlank() &&
                    currentExplorerPath != "/sdcard" &&
                    currentExplorerPath != "/storage/emulated/0" &&
                    (File(currentExplorerPath, "gradlew").exists() ||
                        File(currentExplorerPath, "build.gradle.kts").exists() ||
                        File(currentExplorerPath, "build.gradle").exists()) -> currentExplorerPath
                activeSessionDir != null &&
                    activeSessionDir != "/home" &&
                    activeSessionDir != "/sdcard" &&
                    (File(activeSessionDir, "gradlew").exists() ||
                        File(activeSessionDir, "build.gradle.kts").exists() ||
                        File(activeSessionDir, "build.gradle").exists()) -> activeSessionDir
                currentExplorerPath.isNotBlank() &&
                    currentExplorerPath != "/sdcard" &&
                    currentExplorerPath != "/storage/emulated/0" -> currentExplorerPath
                activeSessionDir != null && activeSessionDir != "/home" && activeSessionDir != "/sdcard" ->
                    activeSessionDir
                else -> null
            }
        }

    // Criar app / backup / restaurar saíram da Home (pedido do usuário):
    // os gatilhos agora moram na aba Build e no explorador de arquivos, e os
    // diálogos são renderizados no TerminalScreen (ProjectActionDialogs).

    /** Abre o projeto em uma nova aba do terminal, já dentro da pasta dele. */
    fun openProjectInNewTab(item: ProjectItem) {
        WorkspaceState.updateProjectContext(item.path)
        terminalActivity.explorerPath = item.path
        launchToolInNewSession(
            toolName = "terminal",
            terminalActivity = terminalActivity,
            coroutineScope = coroutineScope,
            drawerState = drawerState,
            targetDir = item.path,
        )
    }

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
            onFinish = { showRenameDialog = false },
        )
    }

    if (showProjectsDialog) {
        ProjectsListDialog(
            terminalActivity = terminalActivity,
            context = context,
            onDismissRequest = { showProjectsDialog = false },
            onSelectProject = { item ->
                WorkspaceState.updateProjectContext(item.path)
                terminalActivity.explorerPath = item.path
                Toast.makeText(context, "✔ Projeto ativo: ${item.name}", Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showAddProjectDialog) {
        AddProjectDialog(
            context = context,
            initialPath = currentExplorerPath,
            onDismiss = { showAddProjectDialog = false },
            onAdd = { name, path ->
                val item = ProjectsManager.addProject(path, name)
                if (item != null) {
                    Toast.makeText(context, "✔ Projeto \"${item.name}\" adicionado", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, strings.omarchy_folder_not_found.getFilledString(path), Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    val userLinuxApps =
        remember {
            val appsDir = File(com.rk.file.sandboxHomeDir(), ".config/armacy/apps")
            if (!appsDir.isDirectory) emptyList()
            else
                appsDir
                    .listFiles { f -> f.isFile && f.extension == "json" }
                    ?.mapNotNull { f ->
                        runCatching {
                            val obj = org.json.JSONObject(f.readText())
                            val name = obj.optString("name").trim()
                            val exec = obj.optString("exec").trim()
                            val type = obj.optString("type", "tui").trim().lowercase(Locale.ROOT)
                            val summary = obj.optString("summary", exec).trim()
                            if (name.isNotEmpty() && exec.isNotEmpty() && type != "widget") {
                                listOf(name, exec, type, summary)
                            } else null
                        }.getOrNull()
                    }
                    ?.sortedBy { it[0].lowercase(Locale.ROOT) } ?: emptyList()
        }

    var widgetsVersion by remember { mutableIntStateOf(0) }
    val userWidgets = remember(widgetsVersion) { OwlWidgetEngine.loadWidgets() }

    Column(modifier = Modifier.fillMaxSize().background(OmarchyTokens.VoidBg.copy(alpha = 0.65f))) {
        // ── Página inicial compacta: Projetos, Apps e Widgets (se houver) ──
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // ── Projetos: pastas que o usuário adicionou com um nome ────────
            item { DrawerSectionHeader(title = stringResource(strings.home_projects)) }
            item {
                DrawerCardGroup {
                    ProjectsManager.ensureLoaded()
                    val added = ProjectsManager.userProjects.toList()
                    if (added.isEmpty()) {
                        DrawerActionItem(
                            icon = painterResource(drawables.folder),
                            title = stringResource(strings.add_project),
                            subtitle = stringResource(strings.add_project_desc),
                            badge = stringResource(strings.new_badge),
                            badgeColor = MaterialTheme.colorScheme.primaryContainer,
                            onClick = { showAddProjectDialog = true },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                        DrawerActionItem(
                            icon = painterResource(drawables.edit),
                            title = stringResource(strings.manage_projects),
                            subtitle = stringResource(strings.manage_projects_desc),
                            onClick = { showProjectsDialog = true },
                        )
                    } else {
                        added.forEach { proj ->
                            DrawerActionItem(
                                icon = painterResource(drawables.folder),
                                title = proj.name,
                                subtitle = proj.path,
                                badge = proj.type.label,
                                badgeColor = MaterialTheme.colorScheme.secondaryContainer,
                                onClick = { openProjectInNewTab(proj) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                        }
                        DrawerActionItem(
                            icon = painterResource(drawables.add),
                            title = stringResource(strings.add_project),
                            subtitle = stringResource(strings.add_other_project_desc),
                            onClick = { showAddProjectDialog = true },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                        DrawerActionItem(
                            icon = painterResource(drawables.edit),
                            title = stringResource(strings.manage_projects),
                            subtitle = stringResource(strings.manage_projects_desc),
                            onClick = { showProjectsDialog = true },
                        )
                    }
                }
            }

            // Compilar APK mora na aba Build (Build Debug/Release/Bundle,
            // Limpar Cache) — aqui ficava a mesma lista em dois lugares.
            // "Instalar Skills" morava na seção "Desenvolvimento & IA" e
            // passou para o Ambiente & Toolchain.

            // ── Apps Linux (~/.config/armacy/apps/*.json) ───────────────────
            item { DrawerSectionHeader(title = stringResource(strings.home_apps)) }
            item {
                DrawerCardGroup {
                    if (userLinuxApps.isEmpty()) {
                        Text(
                            text = stringResource(strings.no_apps_yet),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        )
                    } else {
                        userLinuxApps.forEachIndexed { idx, app ->
                            val (appName, appExec, appType, appSummary) = app
                            DrawerActionItem(
                                icon = painterResource(drawables.terminal),
                                title = appName,
                                subtitle = appSummary,
                                badge = appType,
                                onClick = {
                                    if (appType == "gui" || appType == "x11" || appType == "flatpak") {
                                        WorkspaceState.activeOwlAppFile = null
                                        val disp = WorkspaceState.openX11AppTab(appName)
                                        TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            com.rk.exec.ShellUtils.runUbuntu(
                                                "/bin/bash",
                                                "-c",
                                                "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; " +
                                                    "export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy ALSOFT_DRIVERS=null SDL_VIDEODRIVER=x11 LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3 MOZ_DISABLE_CONTENT_SANDBOX=1 MOZ_DISABLE_SOCKET_PROCESS_SANDBOX=1 MOZ_DISABLE_GMP_SANDBOX=1 MOZ_DISABLE_RDD_SANDBOX=1 MOZ_ENABLE_WAYLAND=0; " +
                                                    "i=0; while [ ! -S /tmp/.X11-unix/X$disp ] && [ \$i -lt 30 ]; do sleep 0.15; i=\$((i+1)); done; " +
                                                    "DISPLAY=:$disp nohup $appExec >/tmp/gui-app-$disp.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-$disp.pid",
                                                timeoutSeconds = 10,
                                            )
                                        }
                                    } else {
                                        val binder = terminalActivity.sessionBinder?.get()
                                        if (binder != null) {
                                            coroutineScope.launch {
                                                val svc = binder.getService()
                                                var tabName = appName
                                                var c = 2
                                                while (tabName in svc.sessionList) {
                                                    tabName = "$appName #$c"
                                                    c++
                                                }
                                                val info =
                                                    binder.createSession(
                                                        tabName,
                                                        TerminalBackEnd(),
                                                        terminalActivity,
                                                        cwd = null,
                                                    )
                                                terminalActivity.changeSession(info.id)
                                                WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                                                kotlinx.coroutines.delay(500)
                                                terminalView.get()?.mTermSession?.write("$appExec\n")
                                            }
                                        }
                                    }
                                },
                            )
                            if (idx < userLinuxApps.lastIndex) {
                                HorizontalDivider(color = OmarchyTokens.BorderSubtle)
                            }
                        }
                    }
                }
            }

            // ── Widgets OWL ao vivo (exibidos somente se houver widgets) ─────
            if (userWidgets.isNotEmpty()) {
                item { DrawerSectionHeader(title = stringResource(strings.home_widgets)) }
                items(userWidgets, key = { it.file.absolutePath }) { widget ->
                    OwlWidgetTile(
                        widget = widget,
                        onEditSource = { f ->
                            WorkspaceState.currentEditorFile = f
                            WorkspaceState.currentMode = WorkspaceMode.EDITOR
                        },
                        onDeleted = { widgetsVersion++ },
                    )
                }
            }

            // Skills e Ambiente & Toolchain foram movidos para a aba DevTools.
        }
    }
}

private fun fileExplorerBadge(file: File, isAndroidDir: Boolean): Pair<String, androidx.compose.ui.graphics.Color> {
    if (file.isDirectory) {
        val lower = file.name.lowercase(Locale.ROOT)
        return when {
            isAndroidDir -> "▣" to OmarchyTokens.Green
            lower == ".git" || lower == ".github" -> "⎇" to OmarchyTokens.Orange
            lower.startsWith(".") || lower == "res" || lower == "assets" -> "⚙" to OmarchyTokens.Mauve
            lower in setOf("src", "app", "lib", "java", "kotlin") -> "▤" to OmarchyTokens.Cyan
            else -> "▸" to OmarchyTokens.Blue
        }
    }
    val lowerName = file.name.lowercase(Locale.ROOT)
    when {
        lowerName == "dockerfile" || lowerName == "makefile" || lowerName == "gradlew" || lowerName == "cmakelists.txt" ->
            return "⚙" to OmarchyTokens.Green
        lowerName.startsWith("readme") || lowerName == "license" ->
            return "≡" to OmarchyTokens.TextSecondary
    }
    val ext = file.extension.lowercase(Locale.ROOT)
    return when (ext) {
        "kt", "kts" -> "λ" to OmarchyTokens.Mauve
        "java" -> "jv" to OmarchyTokens.Orange
        "py" -> "py" to OmarchyTokens.Yellow
        "js", "jsx", "mjs", "cjs" -> "js" to OmarchyTokens.Yellow
        "ts", "tsx" -> "ts" to OmarchyTokens.Cyan
        "html", "htm" -> "ht" to OmarchyTokens.Red
        "css", "scss", "sass" -> "cs" to OmarchyTokens.Blue
        "xml" -> "xm" to OmarchyTokens.Orange
        "json", "toml", "yaml", "yml", "properties", "conf", "ini" -> "{}" to OmarchyTokens.Green
        "owl" -> "◈" to OmarchyTokens.Cyan
        "sh", "zsh", "bash", "fish" -> ">_" to OmarchyTokens.Green
        "c", "cpp", "cc", "h", "hpp" -> "c+" to OmarchyTokens.Blue
        "rs" -> "rs" to OmarchyTokens.Orange
        "go" -> "go" to OmarchyTokens.Cyan
        "md", "txt", "log", "csv" -> "≡" to OmarchyTokens.TextSecondary
        "apk", "aab" -> "▣" to OmarchyTokens.Green
        "zip", "tar", "gz", "bz2", "xz", "7z", "rar" -> "◫" to OmarchyTokens.Yellow
        "png", "jpg", "jpeg", "webp", "gif", "svg", "ico", "bmp" -> "▦" to OmarchyTokens.Mauve
        "mp3", "wav", "ogg", "flac", "m4a", "aac" -> "♫" to OmarchyTokens.Cyan
        "mp4", "mkv", "webm", "mov", "avi" -> "▶" to OmarchyTokens.Red
        "pdf", "doc", "docx" -> "▤" to OmarchyTokens.Red
        "db", "sqlite", "sqlite3", "sql" -> "⛁" to OmarchyTokens.Blue
        "ttf", "otf", "woff", "woff2" -> "Aa" to OmarchyTokens.TextPrimary
        "env", "key", "pem", "jks", "keystore", "lock" -> "✦" to OmarchyTokens.Yellow
        "" -> "◇" to OmarchyTokens.TextMuted
        else -> ext.take(3) to OmarchyTokens.TextMuted
    }
}

@Composable
internal fun FileExplorerItemRow(
    file: File,
    onOpenFolder: (File) -> Unit,
    onEditFile: (File) -> Unit,
    onPreviewHtml: (File) -> Unit,
    onShowDetails: (File) -> Unit,
    onRunScript: (title: String, cmd: String, targetDir: String) -> Unit,
    onZipItem: (File) -> Unit,
    onExtractZip: (File) -> Unit,
    onOpenZip: ((File) -> Unit)? = null,
    onOpenInTerminal: (File) -> Unit,
    onOpenOpenCode: ((File) -> Unit)? = null,
    onOpenAntigravity: ((File) -> Unit)? = null,
    onOpenNewTerminal: ((File) -> Unit)? = null,
    onOpenCreateApp: ((File) -> Unit)? = null,
    onBackupFolder: ((File) -> Unit)? = null,
    onRestoreFolder: ((File) -> Unit)? = null,
    onCopyPath: (File) -> Unit,
    onCopyFile: (File) -> Unit,
    onRename: (File) -> Unit,
    onDelete: (File) -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    // Checagem de projeto Android em Dispatchers.IO para nunca travar a UI em pastas FUSE (/sdcard).
    var isAndroidDir by remember(file.absolutePath) { mutableStateOf(false) }
    var isLoveDir by remember(file.absolutePath) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(file.absolutePath) {
        val (androidProj, loveProj) =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val a = file.isDirectory && ProjectsManager.isAndroidProject(file)
                val l = file.isDirectory && File(file, "main.lua").isFile
                a to l
            }
        isAndroidDir = androidProj
        isLoveDir = loveProj
    }

    Surface(
        onClick = {
            if (file.isDirectory) {
                onOpenFolder(file)
            } else {
                val ext = file.extension.lowercase(Locale.ROOT)
                when {
                    ext == "zip" && onOpenZip != null -> onOpenZip(file)
                    ext == "deb" -> {
                        val cPath = com.rk.build.BuildEnv.containerPath(file).replace("\"", "\\\"")
                        onRunScript(
                            file.name,
                            "echo '=== Instalando ${file.name} ===' && DEBIAN_FRONTEND=noninteractive apt-get install -y \"$cPath\"",
                            file.parentFile?.absolutePath ?: "/",
                        )
                    }
                    ext == "appimage" -> {
                        val cPath = com.rk.build.BuildEnv.containerPath(file).replace("\"", "\\\"")
                        val slug = file.nameWithoutExtension.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
                        val cmd =
                            "mkdir -p /tmp/xdg && chmod 700 /tmp/xdg && " +
                                "export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy ALSOFT_DRIVERS=null SDL_VIDEODRIVER=x11 " +
                                "LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3 ELECTRON_DISABLE_SANDBOX=1 QTWEBENGINE_DISABLE_SANDBOX=1 " +
                                "QV4_FORCE_INTERPRETER=1 QT_QUICK_BACKEND=software QT_XCB_GL_INTEGRATION=none NO_AT_BRIDGE=1 GTK_A11Y=none && " +
                                "DIR=\"\$HOME/.local/share/armacy-appimages/$slug\" && mkdir -p \"\$DIR\" && " +
                                "cp -f \"$cPath\" \"\$DIR/app.AppImage\" && chmod +x \"\$DIR/app.AppImage\" && " +
                                "cd \"\$DIR\" && rm -rf squashfs-root && ./app.AppImage --appimage-extract </dev/null >/dev/null 2>&1 && rm -f app.AppImage && " +
                                "i=0; while [ ! -S /tmp/.X11-unix/X1 ] && [ \$i -lt 30 ]; do sleep 0.15; i=\$((i+1)); done; " +
                                "EXTRA=''; [ -e \"\$DIR/squashfs-root/chrome-sandbox\" ] && EXTRA='--no-sandbox'; " +
                                "DISPLAY=:1 nohup \"\$DIR/squashfs-root/AppRun\" \$EXTRA >/tmp/appimage-$slug.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-1.pid"
                        onRunScript(file.name, cmd, file.parentFile?.absolutePath ?: "/")
                    }
                    ext in listOf("html", "htm") -> onPreviewHtml(file)
                    isMediaOrBinaryExtension(ext) -> openFileExternally(context, file)
                    else -> onEditFile(file)
                }
            }
        },
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.SubtleBorder,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (badgeText, badgeColor) =
                remember(file.absolutePath, isAndroidDir) {
                    fileExplorerBadge(file, isAndroidDir)
                }
            Surface(
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f)),
            ) {
                Text(
                    text = badgeText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (isAndroidDir) {
                var showBuildMenu by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { showBuildMenu = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            painter = painterResource(drawables.build),
                            contentDescription = stringResource(strings.omarchy_build_this_folder),
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    DropdownMenu(
                        expanded = showBuildMenu,
                        onDismissRequest = { showBuildMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Build Debug (APK)") },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.build),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showBuildMenu = false
                                BuildActivity.start(context, file.absolutePath, BuildType.DEBUG)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Build Release (APK)") },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.apk_document),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showBuildMenu = false
                                BuildActivity.start(context, file.absolutePath, BuildType.RELEASE)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Build App Bundle (AAB)") },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.archive),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showBuildMenu = false
                                BuildActivity.start(context, file.absolutePath, BuildType.BUNDLE)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(strings.render_design_option)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.edit),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showBuildMenu = false
                                WorkspaceState.updateProjectContext(file.absolutePath)
                                com.rk.terminal.design.DesignState.currentFile = null
                                com.rk.terminal.design.DesignState.reloadTick++
                                TilingManager.focusOrOpenSingle(WorkspaceMode.DESIGN)
                            },
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (file.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        if (file.isDirectory) {
                            strings.omarchy_folder_label.getString()
                        } else {
                            val sizeStr = formatFileSize(file.length())
                            val dateStr =
                                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                                    .format(Date(file.lastModified()))
                            "$sizeStr • $dateStr"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val loveTarget =
                remember(file.absolutePath, isLoveDir) {
                    when {
                        isLoveDir -> file.absolutePath
                        !file.isDirectory && file.extension.equals("love", ignoreCase = true) -> file.absolutePath
                        !file.isDirectory && file.name.equals("main.lua", ignoreCase = true) -> file.parent ?: file.absolutePath
                        else -> null
                    }
                }
            if (loveTarget != null) {
                Surface(
                    onClick = {
                        coroutineScope.launch {
                            val hasLoveAndVnc =
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.rk.exec.ShellUtils.runUbuntu(
                                        "/bin/bash",
                                        "-c",
                                        "command -v love >/dev/null 2>&1 && (dpkg -s libgl1-mesa-dri >/dev/null 2>&1 || dpkg -s libgl1-mesa-glx >/dev/null 2>&1)",
                                        timeoutSeconds = 5,
                                    ).exitCode == 0
                                }
                            val env =
                                "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; " +
                                    "export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy SDL_VIDEODRIVER=x11 LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3; "
                            if (hasLoveAndVnc) {
                                val cmd =
                                    env +
                                        "DISPLAY=:1 nohup love \"$loveTarget\" >/tmp/love2d.log 2>&1 </dev/null &"
                                WorkspaceState.activeOwlAppFile = null
                                WorkspaceState.showX11Display = true
                                TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                                onRunScript("LÖVE2D: ${file.name}", cmd, file.parent ?: file.absolutePath)
                            } else {
                                val cmd =
                                    env +
                                        "mkdir -p /usr/share/man/man6 && touch /usr/share/man/man6/love-11.5.6.gz && apt update && apt install -y love libgl1-mesa-dri libglx-mesa0 libegl-mesa0 && " +
                                        "DISPLAY=:1 nohup love \"$loveTarget\" >/tmp/love2d.log 2>&1 </dev/null &"
                                WorkspaceState.showX11Display = false
                                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                onRunScript("LÖVE2D Setup: ${file.name}", cmd, file.parent ?: file.absolutePath)
                            }
                        }
                    },
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.PanelBg,
                    border = BorderStroke(1.dp, OmarchyTokens.Mauve.copy(alpha = 0.65f)),
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    Text(
                        text = "▶ LÖVE",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Mauve,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
            val universalRunner =
                remember(file.absolutePath) {
                    if (file.isDirectory) null else universalRunCommand(file)
                }
            if (universalRunner != null) {
                Surface(
                    onClick = {
                        val parentPath = file.parent ?: ""
                        onRunScript("${universalRunner.first}: ${file.name}", universalRunner.second, parentPath)
                    },
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.PanelBg,
                    border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.55f)),
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    Text(
                        text = "▶",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Green,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = strings.omarchy_options_cd.getString(),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    if (file.isDirectory) {
                        DropdownMenuItem(
                            text = { Text(strings.omarchy_open_in_term_cd.getString()) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.terminal),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                onOpenInTerminal(file)
                            },
                        )

                        if (onOpenNewTerminal != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_terminal_here_new_tab)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.terminal),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onOpenNewTerminal.invoke(file)
                                },
                            )
                        }

                        if (isLoveDir) {
                            DropdownMenuItem(
                                text = { Text("▶ LÖVE2D (love .)") },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.bolt),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    coroutineScope.launch {
                                        val hasLoveAndVnc =
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                com.rk.exec.ShellUtils.runUbuntu(
                                                    "/bin/bash",
                                                    "-c",
                                                    "command -v love >/dev/null 2>&1 && (dpkg -s libgl1-mesa-dri >/dev/null 2>&1 || dpkg -s libgl1-mesa-glx >/dev/null 2>&1)",
                                                    timeoutSeconds = 5,
                                                ).exitCode == 0
                                            }
                                        val env =
                                            "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; " +
                                                "export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy SDL_VIDEODRIVER=x11 LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3; "
                                        if (hasLoveAndVnc) {
                                            val cmd =
                                                env +
                                                    "DISPLAY=:1 nohup love \"${file.absolutePath}\" >/tmp/love2d.log 2>&1 </dev/null &"
                                            WorkspaceState.activeOwlAppFile = null
                                            WorkspaceState.showX11Display = true
                                            TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                                            onRunScript("LÖVE2D: ${file.name}", cmd, file.absolutePath)
                                        } else {
                                            val cmd =
                                                env +
                                                    "mkdir -p /usr/share/man/man6 && touch /usr/share/man/man6/love-11.5.6.gz && apt update && apt install -y love libgl1-mesa-dri libglx-mesa0 libegl-mesa0 && " +
                                                    "DISPLAY=:1 nohup love \"${file.absolutePath}\" >/tmp/love2d.log 2>&1 </dev/null &"
                                            WorkspaceState.showX11Display = false
                                            TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                            onRunScript("LÖVE2D Setup: ${file.name}", cmd, file.absolutePath)
                                        }
                                    }
                                },
                            )
                        }

                        DropdownMenuItem(
                            text = { Text(stringResource(strings.omarchy_start_node_live)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.server),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                onRunScript(
                                    "Node Server",
                                    "cd \"${file.absolutePath}\" && (npx serve -l 3000 || npx http-server -p 3000 || python3 -m http.server 3000)",
                                    file.absolutePath,
                                )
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
                                showMenu = false
                                onRunScript(
                                    "HTTP Server",
                                    "cd \"${file.absolutePath}\" && python3 -m http.server 8080",
                                    file.absolutePath,
                                )
                            },
                        )

                        if (onOpenOpenCode != null) {
                            DropdownMenuItem(
                                text = { Text("OpenCode aqui (Nova Aba)") },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.bolt),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onOpenOpenCode.invoke(file)
                                },
                            )
                        }

                        if (onOpenAntigravity != null) {
                            DropdownMenuItem(
                                text = { Text("Antigravity aqui (Nova Aba)") },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.auto_fix),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onOpenAntigravity.invoke(file)
                                },
                            )
                        }

                        if (onOpenCreateApp != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_create_new_app_here)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.android),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onOpenCreateApp.invoke(file)
                                },
                            )
                        }

                        if (onBackupFolder != null) {
                            DropdownMenuItem(
                                text = { Text(strings.omarchy_backup_folder_zip.getString()) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.save),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onBackupFolder.invoke(file)
                                },
                            )
                        }

                        if (onRestoreFolder != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_restore_backup_here)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.restart),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onRestoreFolder.invoke(file)
                                },
                            )
                        }

                        DropdownMenuItem(
                            text = { Text(stringResource(strings.omarchy_compress_folder_zip)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.archive),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                onZipItem(file)
                            },
                        )
                    } else {
                        val ext = file.extension.lowercase(Locale.ROOT)

                        DropdownMenuItem(
                            text = { Text(strings.omarchy_open_externally.getString()) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.eye),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                openFileExternally(context, file)
                            },
                        )

                        DropdownMenuItem(
                            text = { Text(strings.omarchy_edit_in_code.getString()) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.edit),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                onEditFile(file)
                            },
                        )

                        if (ext in listOf("html", "htm")) {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_view_html_webview)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.eye),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onPreviewHtml(file)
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
                                    showMenu = false
                                    val parentPath = file.parent ?: ""
                                    onRunScript(
                                        "HTTP Server",
                                        "python3 -m http.server 8080 -d \"$parentPath\"",
                                        parentPath,
                                    )
                                },
                            )

                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_start_node_live)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.server),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    val parentPath = file.parent ?: ""
                                    onRunScript(
                                        "Node Server",
                                        "npx serve -l 3000 \"$parentPath\" || npx http-server -p 3000 \"$parentPath\"",
                                        parentPath,
                                    )
                                },
                            )
                        }

                        if (universalRunner != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_run_universal, universalRunner.first)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.bolt),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    val parentPath = file.parent ?: ""
                                    onRunScript("${universalRunner.first}: ${file.name}", universalRunner.second, parentPath)
                                },
                            )
                        }

                        if (ext in listOf("js", "ts", "mjs", "cjs")) {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_start_node_live)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.refresh),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    val parentPath = file.parent ?: ""
                                    onRunScript(
                                        "Node Live: ${file.name}",
                                        "node \"${file.absolutePath}\" || npx nodemon \"${file.absolutePath}\"",
                                        parentPath,
                                    )
                                },
                            )
                        }

                        if (ext == "zip") {
                            DropdownMenuItem(
                                text = { Text(stringResource(strings.omarchy_extract_zip_here)) },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(drawables.restart),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    onExtractZip(file)
                                },
                            )
                        }

                        DropdownMenuItem(
                            text = { Text(stringResource(strings.omarchy_compress_as_zip)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.archive),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                onZipItem(file)
                            },
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(strings.omarchy_view_in_terminal_cat)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(drawables.terminal),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            onClick = {
                                showMenu = false
                                onOpenInTerminal(file)
                            },
                        )
                    }

                    DropdownMenuItem(
                        text = { Text(if (file.isDirectory) stringResource(strings.omarchy_folder_props_title) else stringResource(strings.omarchy_file_props_title)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(drawables.info),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            onShowDetails(file)
                        },
                    )

                    DropdownMenuItem(
                        text = { Text(strings.omarchy_copy_path.getString()) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(drawables.copy),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            onCopyPath(file)
                        },
                    )

                    DropdownMenuItem(
                        text = { Text(if (file.isDirectory) strings.omarchy_copy_folder.getString() else strings.omarchy_copy_file.getString()) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(drawables.copy),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            onCopyFile(file)
                        },
                    )

                    DropdownMenuItem(
                        text = { Text(strings.omarchy_rename.getString()) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(drawables.edit),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            showMenu = false
                            onRename(file)
                        },
                    )

                    DropdownMenuItem(
                        text = { Text(strings.omarchy_delete_label.getString(), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            showMenu = false
                            onDelete(file)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DrawerSectionHeader(title: String) {
    Text(
        text = "┌─ ${title.lowercase(Locale.ROOT)}",
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = OmarchyTokens.Blue,
        modifier = Modifier.padding(horizontal = 12.dp).padding(top = 6.dp, bottom = 1.dp),
    )
}

@Composable
internal fun DrawerCardGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(false),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
internal fun DrawerActionItem(
    icon: Painter,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    badgeColor: Color = OmarchyTokens.ElevatedBg,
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

        Spacer(modifier = Modifier.width(7.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = OmarchyTokens.TextPrimary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = OmarchyTokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (badge != null) {
            Text(
                text = "[${badge.lowercase(Locale.ROOT)}]",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = OmarchyTokens.Cyan,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

private fun universalRunCommand(file: File): Pair<String, String>? {
    val path = file.absolutePath
    return when (file.extension.lowercase(Locale.ROOT)) {
        "py" -> "Python" to "python3 \"$path\""
        "js", "mjs", "cjs" -> "Node.js" to "node \"$path\""
        "ts", "tsx" -> "TypeScript" to "(npx tsx \"$path\" || npx ts-node \"$path\")"
        "lua" -> "Lua" to "(luajit \"$path\" || lua5.4 \"$path\" || lua \"$path\")"
        "sh", "bash", "zsh" -> "Shell" to "bash \"$path\""
        "rb" -> "Ruby" to "ruby \"$path\""
        "go" -> "Go" to "go run \"$path\""
        "c" -> "C (gcc)" to "gcc \"$path\" -o /tmp/armacy_run.out && /tmp/armacy_run.out"
        "cpp", "cc", "cxx" -> "C++ (g++)" to "g++ \"$path\" -o /tmp/armacy_run.out && /tmp/armacy_run.out"
        "rs" -> "Rust" to "rustc \"$path\" -o /tmp/armacy_run.out && /tmp/armacy_run.out"
        "php" -> "PHP" to "php \"$path\""
        "pl" -> "Perl" to "perl \"$path\""
        "java" -> "Java" to "java \"$path\""
        "kt" -> "Kotlin" to "kotlinc \"$path\" -include-runtime -d /tmp/armacy_run.jar && java -jar /tmp/armacy_run.jar"
        else -> null
    }
}
