package com.rk.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rk.build.BuildEnv
import com.rk.build.BuildRunner
import com.rk.build.LogLevel
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.exec.ShellUtils
import java.io.File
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
)

data class GradleTaskItem(
    val name: String,
    val group: String,
    val description: String,
)

object GradleMonitor {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    val processes = mutableStateListOf<GradleProcInfo>()
    var isAnyBuildRunning by mutableStateOf(false)
        private set
    var liveSummary by mutableStateOf("Ocioso")
        private set

    val tasks = mutableStateListOf<GradleTaskItem>()
    var isLoadingTasks by mutableStateOf(false)
        private set
    var tasksError by mutableStateOf<String?>(null)
        private set
    private var lastTasksProjectDir: String? = null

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

    suspend fun refreshNow() {
        val scanned = scanProcGradle()
        val runnerStatus = BuildRunner.status.value
        val runnerRunning = runnerStatus == BuildRunner.Status.RUNNING
        val currentTask =
            if (runnerRunning) {
                BuildRunner.logger.lines.value
                    .asReversed()
                    .firstOrNull {
                        it.text.startsWith("> Task ") || it.text.startsWith("> :") || it.level == LogLevel.STEP
                    }
                    ?.text
                    ?.removePrefix("> ")
                    ?.trim()
            } else null

        val anyBuild = runnerRunning || scanned.any { it.isActiveBuild }
        val summary =
            when {
                runnerRunning -> currentTask ?: strings.omarchy_gradle_running.getString()
                scanned.any { it.isActiveBuild } -> scanned.first { it.isActiveBuild }.label
                scanned.isNotEmpty() -> strings.omarchy_gradle_daemons.getFilledString(scanned.size)
                else -> strings.omarchy_gradle_idle.getString()
            }

        withContext(Dispatchers.Main) {
            processes.clear()
            processes.addAll(scanned)
            isAnyBuildRunning = anyBuild
            liveSummary = summary
        }
    }

    private fun scanProcGradle(): List<GradleProcInfo> {
        val result = mutableListOf<GradleProcInfo>()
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

                val isDaemon = cmd.contains("GradleDaemon")
                val isWorker = cmd.contains("GradleWorkerMain")
                val isActiveBuild =
                    !isDaemon &&
                        (cmd.contains("gradlew") ||
                            cmd.contains("GradleMain") ||
                            cmd.contains("GradleWrapperMain") ||
                            isWorker ||
                            cmd.contains("KotlinCompileDaemon"))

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

                result +=
                    GradleProcInfo(
                        pid = pid,
                        label = label,
                        rssMb = rssMb,
                        isDaemon = isDaemon,
                        isActiveBuild = isActiveBuild,
                    )
            }
        }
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
            val pids =
                buildSet {
                    processes.forEach { add(it.pid) }
                    File("/proc").listFiles()?.forEach { procDir ->
                        val pid = procDir.name.toIntOrNull() ?: return@forEach
                        val cmd = runCatching { File(procDir, "cmdline").readText().lowercase() }.getOrDefault("")
                        if (
                            cmd.contains("gradle") ||
                                cmd.contains("kotlincompiled") ||
                                cmd.contains("aapt2") ||
                                cmd.contains("build-apk.sh")
                        ) {
                            add(pid)
                        }
                    }
                }
            pids.forEach { pid -> forceKillPid(pid) }
            delay(400)
            refreshNow()
        }
    }

    fun loadTasks(projectDir: String, force: Boolean = false) {
        if (isLoadingTasks) return
        if (!force && lastTasksProjectDir == projectDir && tasks.isNotEmpty()) return
        isLoadingTasks = true
        tasksError = null
        lastTasksProjectDir = projectDir

        scope.launch {
            val containerDir = BuildEnv.containerPath(File(projectDir))
            val res =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "cd '$containerDir' && bash ./gradlew tasks --all --console=plain 2>&1",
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
                    tasksError = "Nenhuma task encontrada em $projectDir"
                }
            }
        }
    }

    private fun parseGradleTasks(output: String): List<GradleTaskItem> {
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
