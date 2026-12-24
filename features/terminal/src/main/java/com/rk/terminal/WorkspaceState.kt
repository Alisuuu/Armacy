package com.rk.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rk.resources.getString
import com.rk.resources.strings
import java.io.File
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class WorkspaceMode(val labelRes: Int, val iconResName: String) {
    /** Tela inicial: reúne todas as opções que antes ficavam no drawer lateral. */
    HOME(strings.ws_home, "widgets"),
    TERMINAL(strings.ws_terminal, "terminal"),
    FILES(strings.ws_files, "folder"),
    EDITOR(strings.ws_editor, "edit"),
    BUILD(strings.ws_build, "build"),
    DESIGN(strings.ws_design, "palette"),
    GUI(strings.ws_apps, "desktop"),
    STORE(strings.ws_store, "archive"),
    WEB(strings.ws_web, "open_in_new"),
    DEVTOOLS(strings.ws_devtools, "bolt");

    val displayName: String
        get() = labelRes.getString()
}

data class BuildRecord(
    val id: String = System.currentTimeMillis().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val status: String, // "SUCESSO", "FALHA", "CANCELADO"
    val durationSeconds: Float,
    val variant: String, // "Debug", "Release", "Bundle"
    val outputApkName: String?,
    val outputApkSize: Long = 0L,
    val projectPath: String,
    val logSnippet: String = "",
) {
    val formattedTime: String
        get() = SimpleDateFormat("HH:mm:ss - dd/MM", Locale.getDefault()).format(Date(timestamp))

    val formattedSize: String
        get() {
            if (outputApkSize <= 0) return "N/A"
            val mb = outputApkSize / (1024.0 * 1024.0)
            return String.format(Locale.US, "%.1f MB", mb)
        }
}

data class AppTabEntry(
    val id: String,
    val title: String,
    val isX11: Boolean = false,
    val owlFile: File? = null,
    val displayNum: Int = 1,
)

object WorkspaceState {
    var currentMode by mutableStateOf(WorkspaceMode.HOME)
    var isSplitMode by mutableStateOf(false)
    var splitRatio by mutableFloatStateOf(0.5f) // 0.3f, 0.5f, 0.7f
    var splitTargetMode by mutableStateOf(WorkspaceMode.EDITOR)

    val openAppTabs = mutableStateListOf<AppTabEntry>()
    var activeAppTabId by mutableStateOf<String?>(null) // null = Launcher
    var isX11Fullscreen by mutableStateOf(true)

    var activeOwlAppFile: File?
        get() = openAppTabs.firstOrNull { it.id == activeAppTabId && !it.isX11 }?.owlFile
        set(value) {
            if (value == null) {
                val cur = openAppTabs.firstOrNull { it.id == activeAppTabId }
                if (cur != null && !cur.isX11) {
                    activeAppTabId = null
                }
            } else {
                val id = "owl:${value.absolutePath}"
                if (openAppTabs.none { it.id == id }) {
                    openAppTabs.add(AppTabEntry(id = id, title = value.nameWithoutExtension, isX11 = false, owlFile = value))
                }
                activeAppTabId = id
            }
        }

    val activeX11Tab: AppTabEntry?
        get() = openAppTabs.firstOrNull { it.id == activeAppTabId && it.isX11 }

    var showX11Display: Boolean
        get() = activeX11Tab != null
        set(value) {
            if (value) {
                if (activeX11Tab == null) {
                    val existing = openAppTabs.firstOrNull { it.isX11 }
                    if (existing != null) {
                        activeAppTabId = existing.id
                    } else {
                        openX11AppTab("x11 :1")
                    }
                }
            } else if (activeX11Tab != null) {
                activeAppTabId = null
            }
        }

    fun openX11AppTab(title: String): Int {
        val used = openAppTabs.filter { it.isX11 }.map { it.displayNum }.toSet()
        val disp = (1..6).firstOrNull { it !in used } ?: 1
        val tabId = "x11:$disp"
        openAppTabs.removeAll { it.id == tabId }
        openAppTabs.add(
            AppTabEntry(
                id = tabId,
                title = title.trim().ifBlank { "x11 :$disp" },
                isX11 = true,
                displayNum = disp,
            ),
        )
        activeAppTabId = tabId
        return disp
    }

    val openModeTabs = mutableStateListOf<WorkspaceMode>()

    fun ensureModeTab(mode: WorkspaceMode) {
        if (mode != WorkspaceMode.HOME && mode != WorkspaceMode.TERMINAL && mode !in openModeTabs) {
            openModeTabs.add(mode)
        }
    }

    fun closeModeTab(mode: WorkspaceMode) {
        openModeTabs.remove(mode)
        if (mode == WorkspaceMode.GUI) {
            openAppTabs.clear()
            activeAppTabId = null
        }
        val win = TilingManager.windows.firstOrNull { it.mode == mode }
        if (win != null && TilingManager.windows.size > 1) {
            TilingManager.closeWindow(win.id)
        } else if (currentMode == mode) {
            val fallback = openModeTabs.lastOrNull() ?: WorkspaceMode.TERMINAL
            TilingManager.focusOrOpenSingle(fallback)
        }
    }

    fun closeAppTab(id: String, context: android.content.Context? = null) {
        val idx = openAppTabs.indexOfFirst { it.id == id }
        if (idx >= 0) {
            val tab = openAppTabs[idx]
            openAppTabs.removeAt(idx)
            if (tab.isX11) {
                val disp = tab.displayNum
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    runCatching {
                        com.rk.exec.ShellUtils.runUbuntu(
                            "/bin/bash",
                            "-c",
                            "if [ -f /tmp/x11-app-$disp.pid ]; then PID=\$(cat /tmp/x11-app-$disp.pid 2>/dev/null); [ -n \"\$PID\" ] && kill -TERM \"\$PID\" 2>/dev/null; sleep 0.2; [ -n \"\$PID\" ] && kill -KILL \"\$PID\" 2>/dev/null; rm -f /tmp/x11-app-$disp.pid; fi",
                            timeoutSeconds = 6,
                        )
                    }
                    if (context != null) {
                        X11ProcessPool.stopDisplay(context, disp)
                    }
                }
            }
            if (activeAppTabId == id) {
                activeAppTabId =
                    if (openAppTabs.isEmpty()) null
                    else openAppTabs[idx.coerceAtMost(openAppTabs.lastIndex)].id
            }
        }
    }

    var pendingTerminalCommand by mutableStateOf<String?>(null)

    var activeProjectDir by mutableStateOf<String>("/sdcard/Download/dev/azterm/projeto")
    var currentGitBranch by mutableStateOf<String?>(null)

    val openEditorFiles = mutableStateListOf<File>()
    private var _currentEditorFile by mutableStateOf<File?>(null)
    var currentEditorFile: File?
        get() = _currentEditorFile
        set(value) {
            _currentEditorFile = value
            if (value != null && openEditorFiles.none { it.absolutePath == value.absolutePath }) {
                openEditorFiles.add(value)
            }
        }

    fun closeEditorFile(file: File) {
        val idx = openEditorFiles.indexOfFirst { it.absolutePath == file.absolutePath }
        if (idx >= 0) {
            openEditorFiles.removeAt(idx)
            if (_currentEditorFile?.absolutePath == file.absolutePath) {
                _currentEditorFile =
                    if (openEditorFiles.isEmpty()) null
                    else openEditorFiles[idx.coerceAtMost(openEditorFiles.lastIndex)]
            }
        }
    }
    var currentWebUrl by mutableStateOf<String?>(null)
    var currentWebFile by mutableStateOf<File?>(null)

    var lastBuildRecord by mutableStateOf<BuildRecord?>(null)
    val buildHistory = mutableStateListOf<BuildRecord>()

    fun detectGitBranch(dirPath: String?): String? {
        if (dirPath.isNullOrBlank()) return null
        val dir = File(dirPath)
        val gitDir = if (dir.name == ".git") dir else File(dir, ".git")
        if (!gitDir.exists()) {
            val parent = dir.parentFile
            if (parent != null && File(parent, ".git").exists()) {
                return detectGitBranch(parent.absolutePath)
            }
            return null
        }

        try {
            val headFile = File(gitDir, "HEAD")
            if (headFile.exists() && headFile.isFile) {
                val content = headFile.readText().trim()
                if (content.startsWith("ref: refs/heads/")) {
                    return content.removePrefix("ref: refs/heads/")
                }
                return if (content.length >= 7) content.substring(0, 7) else "detached"
            }
        } catch (_: Exception) {}
        return null
    }

    fun updateProjectContext(path: String?) {
        if (!path.isNullOrBlank()) {
            activeProjectDir = path
            currentGitBranch = detectGitBranch(path)
        }
    }

    fun addBuildRecord(
        status: String,
        durationSeconds: Float,
        variant: String,
        outputApk: File?,
        projectPath: String,
        logSnippet: String = "",
    ) {
        val record =
            BuildRecord(
                status = status,
                durationSeconds = durationSeconds,
                variant = variant,
                outputApkName = outputApk?.name,
                outputApkSize = outputApk?.length() ?: 0L,
                projectPath = projectPath,
                logSnippet = logSnippet,
            )
        lastBuildRecord = record
        if (buildHistory.size > 20) {
            buildHistory.removeAt(buildHistory.lastIndex)
        }
        buildHistory.add(0, record)
    }

    val activeProjectName: String
        get() {
            ProjectsManager.displayNameFor(activeProjectDir)?.let {
                return it
            }
            val f = File(activeProjectDir)
            return if (f.name.isNotBlank()) f.name else "Workspace"
        }
}
