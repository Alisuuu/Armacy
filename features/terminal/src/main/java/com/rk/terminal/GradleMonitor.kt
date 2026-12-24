package com.rk.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rk.build.BuildEnv
import com.rk.build.BuildRunner
import com.rk.build.LogLevel
import com.rk.exec.ShellUtils
import com.rk.file.sandboxHomeDir
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import java.io.File
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GradleProcInfo(
    val pid: Int,
    val label: String,
    val rssMb: Int,
    val isDaemon: Boolean,
    val isActiveBuild: Boolean,
    val cpuActive: Boolean = false,
    val ownerProgram: String? = null,
    val projectDir: String? = null,
    val isExternal: Boolean = false,
)

enum class GradlePhase {
    IDLE,
    DAEMON_IDLE,
    CONFIGURING,
    EXECUTING,
    SUCCESS,
    FAILED,
}

data class GradleLogEntry(
    val text: String,
    val level: LogLevel,
)

data class GradleTaskItem(
    val name: String,
    val group: String,
    val description: String,
)

object GradleMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var sessionServiceRef: WeakReference<SessionService>? = null
    private val prevCpuTicks = mutableMapOf<Int, Long>()
    private var buildStartMs: Long? = null

    val processes = mutableStateListOf<GradleProcInfo>()
    var isAnyBuildRunning by mutableStateOf(false)
        private set
    var liveSummary by mutableStateOf("Ocioso")
        private set
    var phase by mutableStateOf(GradlePhase.IDLE)
        private set
    var currentTask by mutableStateOf<String?>(null)
        private set
    var activeCommand by mutableStateOf<String?>(null)
        private set
    var activeSessionId by mutableStateOf<String?>(null)
        private set
    var externalOwner by mutableStateOf<String?>(null)
        private set
    var externalProjectDir by mutableStateOf<String?>(null)
        private set
    var progressPercent by mutableStateOf<Int?>(null)
        private set
    var tasksExecuted by mutableStateOf(0)
        private set
    var upToDateCount by mutableStateOf(0)
        private set
    var warningCount by mutableStateOf(0)
        private set
    var errorCount by mutableStateOf(0)
        private set
    var elapsedSeconds by mutableStateOf(0L)
        private set
    var totalRssMb by mutableStateOf(0)
        private set
    val recentLogs = mutableStateListOf<GradleLogEntry>()

    val tasks = mutableStateListOf<GradleTaskItem>()
    var isLoadingTasks by mutableStateOf(false)
        private set
    var tasksError by mutableStateOf<String?>(null)
        private set
    var resolvedTasksProjectDir by mutableStateOf<String?>(null)
        private set
    private var lastTasksProjectDir: String? = null

    fun attachSessionService(service: SessionService?) {
        sessionServiceRef = if (service != null) WeakReference(service) else null
    }

    fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        monitorJob =
            scope.launch {
                while (isActive) {
                    refreshNow()
                    delay(1500)
                }
            }
    }

    internal data class ParsedGradleState(
        val sessionId: String? = null,
        val command: String? = null,
        val currentTask: String? = null,
        val progressPercent: Int? = null,
        val isConfiguring: Boolean = false,
        val transcriptActive: Boolean = false,
        val finishedSuccess: Boolean = false,
        val finishedFailed: Boolean = false,
        val tasksExecuted: Int = 0,
        val upToDateCount: Int = 0,
        val warningCount: Int = 0,
        val errorCount: Int = 0,
        val recentLogs: List<GradleLogEntry> = emptyList(),
    )

    private val ansiRegex = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
    private val progressRegex = Regex("""(\d{1,3})%\s+(INITIALIZING|CONFIGURING|EXECUTING)""")
    private val gradlewCmdRegex = Regex("""(?:bash\s+|\./)?gradlew\s+([^\n\r;|&]+)""")

    suspend fun refreshNow() {
        val runnerStatus = BuildRunner.status.value
        val runnerRunning = runnerStatus == BuildRunner.Status.RUNNING
        val scanned = scanProcGradle(runnerRunning)

        val sessionSnapshots =
            withContext(Dispatchers.Main) {
                val svc = sessionServiceRef?.get() ?: return@withContext emptyList<Pair<String, String>>()
                svc.sessionList.mapNotNull { id ->
                    val text = runCatching { svc.getSession(id)?.emulator?.screen?.getTranscriptText() }.getOrNull()
                    if (text.isNullOrBlank()) null else id to text.takeLast(6000)
                }
            }

        val parsed =
            resolveGradleState(
                sessionSnapshots = sessionSnapshots,
                runnerRunning = runnerRunning,
                scanned = scanned,
            )

        val anyBuild = runnerRunning || scanned.any { it.isActiveBuild } || parsed.transcriptActive
        val nowMs = System.currentTimeMillis()
        if (anyBuild) {
            if (buildStartMs == null) buildStartMs = nowMs
        } else if (buildStartMs != null && !parsed.finishedSuccess && !parsed.finishedFailed && parsed.recentLogs.isEmpty()) {
            buildStartMs = null
        }
        val elapsed =
            if (anyBuild) {
                ((nowMs - (buildStartMs ?: nowMs)) / 1000L).coerceAtLeast(0L)
            } else if (buildStartMs != null && (parsed.finishedSuccess || parsed.finishedFailed)) {
                ((nowMs - buildStartMs!!) / 1000L).coerceAtLeast(0L).also { buildStartMs = null }
            } else {
                elapsedSeconds
            }

        val newPhase =
            when {
                anyBuild && parsed.isConfiguring && parsed.currentTask == null -> GradlePhase.CONFIGURING
                anyBuild -> GradlePhase.EXECUTING
                parsed.finishedFailed -> GradlePhase.FAILED
                parsed.finishedSuccess -> GradlePhase.SUCCESS
                scanned.isNotEmpty() -> GradlePhase.DAEMON_IDLE
                else -> GradlePhase.IDLE
            }

        val summary =
            when (newPhase) {
                GradlePhase.CONFIGURING ->
                    parsed.progressPercent?.let { "Configurando projeto ($it%)..." } ?: "Configurando projeto..."
                GradlePhase.EXECUTING -> {
                    val taskTxt = parsed.currentTask?.let { "> $it" }
                    val pctTxt = parsed.progressPercent?.let { " ($it%)" } ?: ""
                    when {
                        taskTxt != null -> "$taskTxt$pctTxt"
                        scanned.any { it.isActiveBuild } -> "${scanned.first { it.isActiveBuild }.label}$pctTxt"
                        else -> strings.omarchy_gradle_running.getString()
                    }
                }
                GradlePhase.FAILED -> parsed.currentTask?.let { "Falhou em $it" } ?: "Build falhou"
                GradlePhase.SUCCESS -> "Build concluído (${parsed.tasksExecuted} tasks)"
                GradlePhase.DAEMON_IDLE -> strings.omarchy_gradle_daemons.getFilledString(scanned.size)
                GradlePhase.IDLE -> strings.omarchy_gradle_idle.getString()
            }

        val rssSum = scanned.sumOf { it.rssMb }
        val nextProgress = if (anyBuild) parsed.progressPercent else if (newPhase == GradlePhase.SUCCESS) 100 else null
        val nextElapsed = if (newPhase == GradlePhase.IDLE && parsed.recentLogs.isEmpty()) 0L else elapsed

        val extOwner =
            if (!runnerRunning && anyBuild) {
                scanned.firstOrNull { it.isActiveBuild && !it.ownerProgram.isNullOrBlank() }?.ownerProgram
                    ?: parsed.sessionId?.let { "Terminal ($it)" }
                    ?: scanned.firstOrNull { !it.ownerProgram.isNullOrBlank() }?.ownerProgram
                    ?: "Outro processo"
            } else {
                null
            }
        val extProj =
            if (extOwner != null) {
                scanned.firstOrNull { !it.projectDir.isNullOrBlank() }?.projectDir
            } else {
                null
            }

        withContext(Dispatchers.Main) {
            val prevPhase = phase
            processes.clear()
            processes.addAll(scanned)
            isAnyBuildRunning = anyBuild
            liveSummary = summary
            phase = newPhase
            currentTask = parsed.currentTask
            val resolvedCmd = parsed.command ?: scanned.firstOrNull { it.isActiveBuild }?.label
            activeCommand = resolvedCmd
            activeSessionId = parsed.sessionId
            externalOwner = extOwner
            externalProjectDir = extProj
            progressPercent = nextProgress
            tasksExecuted = parsed.tasksExecuted
            upToDateCount = parsed.upToDateCount
            warningCount = parsed.warningCount
            errorCount = parsed.errorCount
            elapsedSeconds = nextElapsed
            totalRssMb = rssSum
            recentLogs.clear()
            recentLogs.addAll(parsed.recentLogs)

            val wasRunning = prevPhase == GradlePhase.CONFIGURING || prevPhase == GradlePhase.EXECUTING
            if (wasRunning && !runnerRunning && (newPhase == GradlePhase.SUCCESS || newPhase == GradlePhase.FAILED)) {
                recordExternalBuild(
                    success = newPhase == GradlePhase.SUCCESS,
                    durationSeconds = nextElapsed.toFloat().coerceAtLeast(0.1f),
                    command = resolvedCmd,
                    rawProjectDir = extProj,
                )
            }

            sessionServiceRef?.get()?.updateBuildNotification(
                phase = newPhase,
                summary = summary,
                progressPercent = nextProgress,
                elapsedSec = nextElapsed,
            )
        }
    }

    private fun resolveGradleState(
        sessionSnapshots: List<Pair<String, String>>,
        runnerRunning: Boolean,
        scanned: List<GradleProcInfo>,
    ): ParsedGradleState {
        // 1. BuildRunner logs if active or populated
        val runnerLines = BuildRunner.logger.lines.value
        if (runnerRunning || runnerLines.size > 1) {
            val raw = runnerLines.joinToString("\n") { it.text }
            val parsed = parseGradleTranscript(raw, sessionId = null)
            if (parsed.recentLogs.isNotEmpty() || parsed.currentTask != null) return parsed
        }

        // 2. Terminal session transcripts
        val sessionParsed =
            sessionSnapshots
                .mapNotNull { (id, text) ->
                    if (!looksLikeGradleOutput(text)) return@mapNotNull null
                    parseGradleTranscript(text, sessionId = id)
                }
                .maxByOrNull { state ->
                    var score = 0
                    if (!state.finishedSuccess && !state.finishedFailed) score += 100
                    if (state.currentTask != null) score += 20
                    if (state.progressPercent != null) score += 10
                    score += state.recentLogs.size
                    score
                }
        if (sessionParsed != null) return sessionParsed

        // 3. Fallback: latest ~/.gradle/daemon/*/daemon-*.out.log when a build is active
        if (scanned.isNotEmpty()) {
            val daemonRoot = File(sandboxHomeDir(), ".gradle/daemon")
            val latestLog =
                runCatching {
                        daemonRoot
                            .walkTopDown()
                            .maxDepth(3)
                            .filter { it.isFile && it.name.startsWith("daemon-") && it.name.endsWith(".out.log") }
                            .maxByOrNull { it.lastModified() }
                    }
                    .getOrNull()
            if (latestLog != null) {
                val tail = runCatching { readFileTail(latestLog, 32768) }.getOrDefault("")
                if (tail.isNotBlank() && looksLikeGradleOutput(tail)) {
                    return parseGradleTranscript(tail, sessionId = null)
                }
            }
        }

        return ParsedGradleState()
    }

    private fun looksLikeGradleOutput(text: String): Boolean {
        return text.contains("> Task ") ||
            text.contains("> Configure project") ||
            text.contains("Starting a Gradle Daemon") ||
            text.contains("BUILD SUCCESSFUL") ||
            text.contains("BUILD FAILED") ||
            text.contains("gradlew ") ||
            text.contains("FAILURE: Build failed")
    }

    private fun readFileTail(file: File, maxBytes: Int): String {
        val len = file.length()
        if (len <= 0L) return ""
        val start = (len - maxBytes).coerceAtLeast(0L)
        return file.inputStream().use { input ->
            if (start > 0L) input.skip(start)
            input.readBytes().toString(Charsets.UTF_8)
        }
    }

    internal fun parseGradleTranscript(rawText: String, sessionId: String?): ParsedGradleState {
        val clean = ansiRegex.replace(rawText, "").replace("\r", "\n")
        val allLines = clean.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (allLines.isEmpty()) return ParsedGradleState(sessionId = sessionId)

        // Slice from the start of the most recent Gradle invocation
        val startIdx =
            allLines.indexOfLast { line ->
                line.contains("gradlew ") ||
                    line.contains("Starting a Gradle Daemon") ||
                    line.contains("=== Buildando APK ===")
            }.let { idx ->
                if (idx >= 0) idx
                else allLines.indexOfFirst { it.startsWith("> Configure project") || it.startsWith("> Task ") }.coerceAtLeast(0)
            }

        val runLines = allLines.subList(startIdx, allLines.size)
        var command: String? = null
        var lastTask: String? = null
        var progress: Int? = null
        var isConfiguring = false
        var finishedSuccess = false
        var finishedFailed = false
        var tasksCount = 0
        var upToDate = 0
        var warns = 0
        var errs = 0
        val logEntries = mutableListOf<GradleLogEntry>()

        for (line in runLines) {
            val trimmed = line.trim()
            if (command == null) {
                gradlewCmdRegex.find(trimmed)?.let { m ->
                    command = "gradlew ${m.groupValues[1].trim()}"
                }
            }

            progressRegex.find(trimmed)?.let { m ->
                progress = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
                if (m.groupValues[2] == "CONFIGURING" || m.groupValues[2] == "INITIALIZING") {
                    isConfiguring = true
                }
            }

            when {
                trimmed.startsWith("> Configure project") -> {
                    isConfiguring = true
                    logEntries += GradleLogEntry(trimmed, LogLevel.STEP)
                }
                trimmed.startsWith("> Task ") -> {
                    isConfiguring = false
                    tasksCount++
                    val taskBody = trimmed.removePrefix("> Task ").trim()
                    lastTask = taskBody.substringBefore(' ')
                    if (taskBody.contains("UP-TO-DATE") || taskBody.contains("FROM-CACHE")) {
                        upToDate++
                    }
                    logEntries += GradleLogEntry(trimmed, LogLevel.STEP)
                }
                trimmed.startsWith("BUILD SUCCESSFUL") -> {
                    finishedSuccess = true
                    finishedFailed = false
                    logEntries += GradleLogEntry(trimmed, LogLevel.STEP)
                }
                trimmed.startsWith("BUILD FAILED") || trimmed.startsWith("FAILURE: Build failed") -> {
                    finishedFailed = true
                    finishedSuccess = false
                    errs++
                    logEntries += GradleLogEntry(trimmed, LogLevel.ERROR)
                }
                trimmed.startsWith("e:") || trimmed.startsWith("ERROR:") || trimmed.contains("Execution failed for task") -> {
                    errs++
                    logEntries += GradleLogEntry(trimmed, LogLevel.ERROR)
                }
                trimmed.startsWith("w:") || trimmed.startsWith("Warning:") -> {
                    warns++
                    logEntries += GradleLogEntry(trimmed, LogLevel.WARN)
                }
                !trimmed.startsWith("<=") && !trimmed.startsWith("|") && !progressRegex.containsMatchIn(trimmed) -> {
                    if (
                        trimmed.contains("Daemon") ||
                            trimmed.contains("Configuration cache") ||
                            trimmed.contains("Deprecated") ||
                            trimmed.startsWith("*") ||
                            trimmed.startsWith(">")
                    ) {
                        logEntries += GradleLogEntry(trimmed, LogLevel.INFO)
                    }
                }
            }
        }

        // Keep up to 200 meaningful lines for full log viewing in BuildActivity
        val finalLogs =
            if (logEntries.isNotEmpty()) {
                logEntries.takeLast(200)
            } else {
                runLines
                    .filter { !progressRegex.containsMatchIn(it) }
                    .takeLast(200)
                    .map { GradleLogEntry(it.trim(), LogLevel.INFO) }
            }

        val lastLine = runLines.lastOrNull()?.trim().orEmpty()
        val looksLikePrompt =
            lastLine.endsWith("$") ||
                lastLine.endsWith("#") ||
                lastLine.endsWith("❯") ||
                lastLine.contains(":~$") ||
                lastLine.contains(":~#") ||
                lastLine.endsWith("^C")
        val transcriptActive =
            !finishedSuccess &&
                !finishedFailed &&
                !looksLikePrompt &&
                (command != null || lastTask != null || isConfiguring || progress != null)

        return ParsedGradleState(
            sessionId = sessionId,
            command = command,
            currentTask = lastTask,
            progressPercent = progress,
            isConfiguring = isConfiguring,
            transcriptActive = transcriptActive,
            finishedSuccess = finishedSuccess,
            finishedFailed = finishedFailed,
            tasksExecuted = tasksCount,
            upToDateCount = upToDate,
            warningCount = warns,
            errorCount = errs,
            recentLogs = finalLogs,
        )
    }

    private fun readCpuTicks(procDir: File): Long? {
        val stat = runCatching { File(procDir, "stat").readText() }.getOrNull() ?: return null
        val rparen = stat.lastIndexOf(')')
        if (rparen < 0 || rparen + 2 >= stat.length) return null
        val fields = stat.substring(rparen + 2).trim().split(' ')
        // fields[0] = state (field 3), so utime (14) = index 11, stime (15) = index 12
        val utime = fields.getOrNull(11)?.toLongOrNull() ?: return null
        val stime = fields.getOrNull(12)?.toLongOrNull() ?: return null
        return utime + stime
    }

    private fun readParentPid(pid: Int): Int? {
        val stat = runCatching { File("/proc/$pid/stat").readText() }.getOrNull() ?: return null
        val rparen = stat.lastIndexOf(')')
        if (rparen < 0 || rparen + 2 >= stat.length) return null
        val fields = stat.substring(rparen + 2).trim().split(' ')
        // fields[0] = state (field 3), fields[1] = ppid (field 4)
        return fields.getOrNull(1)?.toIntOrNull()
    }

    private fun resolveOwnerProgram(pid: Int, runnerRunning: Boolean): String? {
        val myPid = android.os.Process.myPid()
        var cur = pid
        val visited = mutableSetOf<Int>()
        for (depth in 0 until 8) {
            val ppid = readParentPid(cur) ?: break
            if (ppid <= 1 || !visited.add(ppid)) break
            if (ppid == myPid) {
                return if (runnerRunning) "Build interno" else "Sessão / Terminal"
            }
            val cmd =
                runCatching { File("/proc/$ppid/cmdline").readText().replace('\u0000', ' ').trim() }
                    .getOrDefault("")
            val comm = runCatching { File("/proc/$ppid/comm").readText().trim() }.getOrDefault("")
            val lower = (if (cmd.isNotBlank()) cmd else comm).lowercase()
            when {
                lower.contains("opencode") -> return "OpenCode"
                lower.contains("claude") -> return "Claude Code"
                lower.contains("codex") -> return "Codex"
                lower.contains("gemini") -> return "Gemini CLI"
                lower.contains("build-apk.sh") -> return if (runnerRunning) "Build interno" else "build-apk.sh"
                lower.contains("tui.py") -> return "azterm TUI"
                lower.contains("python") && cmd.isNotBlank() -> {
                    val script = cmd.split(' ').firstOrNull { it.endsWith(".py") }?.substringAfterLast('/')
                    return script ?: "python"
                }
                lower.contains("node") && cmd.isNotBlank() -> {
                    val script = cmd.split(' ').firstOrNull { it.endsWith(".js") || it.endsWith(".mjs") }?.substringAfterLast('/')
                    return script ?: "node"
                }
                lower.isNotBlank() &&
                    !lower.startsWith("sh") &&
                    !lower.startsWith("/bin/sh") &&
                    !lower.startsWith("bash") &&
                    !lower.startsWith("/bin/bash") &&
                    !lower.startsWith("dash") &&
                    !lower.startsWith("zsh") &&
                    !lower.contains("proot") &&
                    !lower.contains("libproot") &&
                    !lower.startsWith("env") &&
                    !lower.startsWith("java") -> {
                    return comm.ifBlank { cmd.substringBefore(' ').substringAfterLast('/') }
                }
            }
            cur = ppid
        }
        return null
    }

    private fun resolveProcProjectDir(pid: Int, cmd: String): String? {
        val projArg =
            Regex("""(?:--project-dir|-p)\s+(\S+)""").find(cmd)?.groupValues?.getOrNull(1)
        if (!projArg.isNullOrBlank()) return projArg
        val cwd = runCatching { File("/proc/$pid/cwd").canonicalPath }.getOrNull()
        if (!cwd.isNullOrBlank() && cwd != "/" && !cwd.contains("/.gradle/daemon")) {
            return cwd
        }
        return null
    }

    private fun isRecentDaemonLogActive(): Boolean {
        val daemonRoot = File(sandboxHomeDir(), ".gradle/daemon")
        val latestLog =
            runCatching {
                    daemonRoot
                        .walkTopDown()
                        .maxDepth(3)
                        .filter { it.isFile && it.name.startsWith("daemon-") && it.name.endsWith(".out.log") }
                        .maxByOrNull { it.lastModified() }
                }
                .getOrNull() ?: return false
        val ageMs = System.currentTimeMillis() - latestLog.lastModified()
        if (ageMs > 6000L) return false
        val tail = runCatching { readFileTail(latestLog, 1024) }.getOrDefault("")
        return tail.isNotBlank() && !tail.contains("BUILD SUCCESSFUL") && !tail.contains("BUILD FAILED")
    }

    private fun scanProcGradle(runnerRunning: Boolean): List<GradleProcInfo> {
        val result = mutableListOf<GradleProcInfo>()
        val seenPids = mutableSetOf<Int>()
        val recentDaemonActive = isRecentDaemonLogActive()
        runCatching {
            File("/proc").listFiles()?.forEach { procDir ->
                val pid = procDir.name.toIntOrNull() ?: return@forEach
                val cmdRaw = runCatching { File(procDir, "cmdline").readText() }.getOrDefault("")
                if (cmdRaw.isBlank()) return@forEach
                val cmd = cmdRaw.replace('\u0000', ' ').trim()
                val lower = cmd.lowercase()
                val isGradle =
                    lower.contains("gradle") || lower.contains("kotlincompiled") || lower.contains("kotlin-compiler")
                if (!isGradle) return@forEach

                seenPids += pid
                val ticks = readCpuTicks(procDir)
                val prev = prevCpuTicks[pid]
                val cpuActive = ticks != null && prev != null && ticks > prev
                if (ticks != null) prevCpuTicks[pid] = ticks

                val isDaemon = cmd.contains("GradleDaemon")
                val isWorker = cmd.contains("GradleWorkerMain")
                val isActiveBuild =
                    (isDaemon && (cpuActive || recentDaemonActive)) ||
                        (!isDaemon &&
                            (cmd.contains("gradlew") ||
                                cmd.contains("GradleMain") ||
                                cmd.contains("GradleWrapperMain") ||
                                isWorker ||
                                cmd.contains("KotlinCompileDaemon")))

                val rssKb =
                    runCatching {
                            File(procDir, "status")
                                .readLines()
                                .firstOrNull { it.startsWith("VmRSS:") }
                                ?.replace(Regex("""[^0-9]"""), "")
                                ?.toIntOrNull() ?: 0
                        }
                        .getOrDefault(0)
                val rssMb = rssKb / 1024

                val label =
                    when {
                        isDaemon -> "GradleDaemon"
                        isWorker -> "GradleWorker"
                        cmd.contains("KotlinCompileDaemon") -> "KotlinCompileDaemon"
                        cmd.contains("assembleDebug") -> "gradlew assembleDebug"
                        cmd.contains("assembleRelease") -> "gradlew assembleRelease"
                        cmd.contains("bundleRelease") -> "gradlew bundleRelease"
                        cmd.contains("gradlew") -> "gradlew build"
                        else -> "Gradle Process"
                    }

                val owner = resolveOwnerProgram(pid, runnerRunning)
                val projDir = resolveProcProjectDir(pid, cmd)
                val isExternal = !runnerRunning && (isActiveBuild || (owner != null && owner != "Build interno"))

                result +=
                    GradleProcInfo(
                        pid = pid,
                        label = label,
                        rssMb = rssMb,
                        isDaemon = isDaemon,
                        isActiveBuild = isActiveBuild,
                        cpuActive = cpuActive,
                        ownerProgram = owner,
                        projectDir = projDir,
                        isExternal = isExternal,
                    )
            }
        }
        prevCpuTicks.keys.retainAll(seenPids)
        return result.sortedWith(compareByDescending<GradleProcInfo> { it.isActiveBuild }.thenByDescending { it.rssMb })
    }

    fun killPid(pid: Int) {
        scope.launch {
            forceKillPid(pid)
            delay(300)
            refreshNow()
        }
    }

    private fun forceKillPid(pid: Int) {
        runCatching { android.os.Process.sendSignal(pid, 9) }
        runCatching { android.os.Process.killProcess(pid) }
        runCatching { Runtime.getRuntime().exec(arrayOf("kill", "-9", pid.toString())).waitFor() }
    }

    fun stopAllGradle() {
        scope.launch {
            if (BuildRunner.status.value == BuildRunner.Status.RUNNING) {
                BuildRunner.cancel()
            }
            com.rk.build.ContainerExec.cancelActive()

            // Envia Ctrl+C (SIGINT) para a sessão de terminal onde o Gradle está rodando
            val targetSessionId = activeSessionId
            withContext(Dispatchers.Main) {
                val svc = sessionServiceRef?.get()
                if (svc != null) {
                    val target = targetSessionId?.let { svc.getSession(it) }
                    if (target != null) {
                        runCatching { target.write("\u0003") }
                    } else {
                        svc.sessionList.forEach { id ->
                            val s = svc.getSession(id) ?: return@forEach
                            val tail = runCatching { s.emulator?.screen?.getTranscriptText()?.takeLast(2000) }.getOrNull().orEmpty()
                            if (looksLikeGradleOutput(tail)) {
                                runCatching { s.write("\u0003") }
                            }
                        }
                    }
                }
            }

            val pids =
                buildSet {
                    processes.forEach { add(it.pid) }
                    File("/proc").listFiles()?.forEach { procDir ->
                        val pid = procDir.name.toIntOrNull() ?: return@forEach
                        val cmd = runCatching { File(procDir, "cmdline").readText().lowercase() }.getOrDefault("")
                        if (
                            cmd.contains("gradle") ||
                                cmd.contains("kotlincompiled") ||
                                cmd.contains("kotlin-compiler") ||
                                cmd.contains("aapt2") ||
                                cmd.contains("build-apk.sh")
                        ) {
                            add(pid)
                        }
                    }
                }
            pids.forEach { pid -> forceKillPid(pid) }
            runCatching {
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "pkill -9 -f 'GradleDaemon|GradleWrapperMain|GradleWorkerMain|KotlinCompileDaemon|gradlew|build-apk.sh' >/dev/null 2>&1 || true",
                    timeoutSeconds = 5,
                )
            }
            delay(350)
            refreshNow()
        }
    }

    fun resolveGradleProjectDir(rawDir: String): File? {
        val base = File(rawDir)
        if (!base.exists()) return null
        val start = if (base.isFile) base.parentFile ?: return null else base
        if (File(start, "gradlew").isFile) return start

        // Check common subdirectories (e.g., projeto/, android/) or any direct child with gradlew
        for (subName in listOf("projeto", "android", "app")) {
            val sub = File(start, subName)
            if (File(sub, "gradlew").isFile) return sub
        }
        start.listFiles()?.firstOrNull { it.isDirectory && File(it, "gradlew").isFile }?.let { return it }

        // Walk up up to 3 levels (without escaping /sdcard or root)
        var cur = start.parentFile
        for (i in 0 until 3) {
            if (cur == null || cur.absolutePath == "/" || cur.absolutePath == "/sdcard" || cur.absolutePath == "/storage/emulated/0") {
                break
            }
            if (File(cur, "gradlew").isFile) return cur
            cur = cur.parentFile
        }
        return null
    }

    fun loadTasks(projectDir: String, force: Boolean = false) {
        if (isLoadingTasks) return
        val effectiveDir = resolveGradleProjectDir(projectDir)?.absolutePath
        if (effectiveDir == null) {
            tasks.clear()
            resolvedTasksProjectDir = null
            tasksError = "Nenhum gradlew encontrado em $projectDir"
            return
        }
        if (!force && lastTasksProjectDir == effectiveDir && tasks.isNotEmpty()) return
        isLoadingTasks = true
        tasksError = null
        lastTasksProjectDir = effectiveDir
        resolvedTasksProjectDir = effectiveDir

        scope.launch {
            val containerDir = BuildEnv.containerPath(File(effectiveDir))
            val res =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "cd '${containerDir.replace("'", "'\\''")}' && bash ./gradlew tasks --all --console=plain 2>&1",
                    timeoutSeconds = 60,
                )
            val parsed = parseGradleTasks(res.output)
            withContext(Dispatchers.Main) {
                isLoadingTasks = false
                if (parsed.isNotEmpty()) {
                    tasks.clear()
                    tasks.addAll(parsed)
                    tasksError = null
                } else if (res.exitCode != 0) {
                    tasksError =
                        res.output.lineSequence().lastOrNull { it.isNotBlank() }?.take(120)
                            ?: "Falha ao listar tasks (exit ${res.exitCode})"
                } else {
                    tasksError = "Nenhuma task encontrada em $effectiveDir"
                }
            }
        }
    }

    private fun recordExternalBuild(
        success: Boolean,
        durationSeconds: Float,
        command: String?,
        rawProjectDir: String?,
    ) {
        val home = sandboxHomeDir().absolutePath.trimEnd('/')
        val hostProj =
            rawProjectDir?.let { p ->
                if (p.startsWith("/home/")) home + p.removePrefix("/home") else p
            } ?: WorkspaceState.activeProjectDir

        val cmdLower = command.orEmpty().lowercase()
        val variant =
            when {
                cmdLower.contains("bundle") -> "Bundle"
                cmdLower.contains("release") -> "Release"
                else -> "Debug"
            }

        val outFile =
            if (success) {
                val projFile = File(hostProj)
                val candidates =
                    when (variant) {
                        "Release" ->
                            listOf(
                                File(projFile, "app/build/outputs/apk/release"),
                                File(projFile, "apks"),
                            )
                        "Bundle" ->
                            listOf(
                                File(projFile, "app/build/outputs/bundle/release"),
                                File(projFile, "apks"),
                            )
                        else ->
                            listOf(
                                File(projFile, "app/build/outputs/apk/debug"),
                                File(projFile, "apks"),
                            )
                    }
                val ext = if (variant == "Bundle") ".aab" else ".apk"
                candidates
                    .asSequence()
                    .filter { it.isDirectory }
                    .flatMap { dir -> dir.listFiles()?.asSequence() ?: emptySequence() }
                    .filter { it.isFile && it.name.endsWith(ext) && !it.name.endsWith(".idsig") }
                    .maxByOrNull { it.lastModified() }
            } else {
                null
            }

        WorkspaceState.addBuildRecord(
            status = if (success) "SUCESSO" else "FALHOU",
            durationSeconds = durationSeconds,
            variant = variant,
            outputApk = outFile,
            projectPath = hostProj,
        )
    }

    internal fun parseGradleTasks(output: String): List<GradleTaskItem> {
        val list = mutableListOf<GradleTaskItem>()
        var currentGroup = "Geral"
        val sepRegex = Regex("""^-+$""")
        val lines = output.lines()
        for (i in lines.indices) {
            val line = lines[i].trimEnd()
            if (line.endsWith(" tasks") && i + 1 < lines.size && sepRegex.matches(lines[i + 1].trim())) {
                currentGroup = line.removeSuffix(" tasks").trim()
                continue
            }
            if (line.isBlank() || sepRegex.matches(line.trim()) || line.startsWith("> ") || line.startsWith("To see")) {
                continue
            }
            // Task lines look like: "assembleDebug - Assembles main outputs and builds..." or "clean"
            if (!line.startsWith(" ") && !line.startsWith("\t")) {
                val parts = line.split(" - ", limit = 2)
                val name = parts[0].trim()
                if (name.isNotEmpty() && !name.contains(' ') && !name.endsWith(':')) {
                    val desc = parts.getOrNull(1)?.trim().orEmpty()
                    list += GradleTaskItem(name = name, group = currentGroup, description = desc)
                }
            }
        }
        return list
    }
}
