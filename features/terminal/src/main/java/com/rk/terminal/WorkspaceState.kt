package com.rk.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rk.resources.getString
import com.rk.resources.strings
import java.io.File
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

object WorkspaceState {
    var currentMode by mutableStateOf(WorkspaceMode.HOME)
    var isSplitMode by mutableStateOf(false)
    var splitRatio by mutableFloatStateOf(0.5f) // 0.3f, 0.5f, 0.7f
    var splitTargetMode by mutableStateOf(WorkspaceMode.EDITOR)
    var activeOwlAppFile by mutableStateOf<File?>(null)
    var showX11Display by mutableStateOf(false)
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
