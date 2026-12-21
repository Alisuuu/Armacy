package com.rk.terminal

import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Monitor do ambiente Linux / Android: Coleta CPU, RAM, Armazenamento e status de conexão com baixíssimo overhead. */
object LinuxMonitor {
    var cpuUsagePercent by mutableFloatStateOf(0f)
        private set

    var ramUsedBytes by mutableLongStateOf(0L)
        private set

    var ramTotalBytes by mutableLongStateOf(0L)
        private set

    var ramFreeBytes by mutableLongStateOf(0L)
        private set

    var storageUsedBytes by mutableLongStateOf(0L)
        private set

    var storageTotalBytes by mutableLongStateOf(0L)
        private set

    var isConnected by mutableStateOf(true)
        private set

    var isMonitoringStarted = false

    // Scope do app: o loop de medição não pode morrer quando a UI sai da
    // composição (troca de aba, Activity recriada, Terminal.onStop). Antes o loop
    // rodava no rememberCoroutineScope da tela — morria lá, `isMonitoringStarted`
    // continuava true e o medidor de CPU ficava preso em 0% para sempre.
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    /**
     * Inicia (ou reinicia, se o loop anterior morreu) a coleta de métricas. Idempotente: pode ser chamada a cada
     * recomposição.
     */
    fun startMonitoring() {
        synchronized(this) {
            if (monitorJob?.isActive == true) return
            isMonitoringStarted = true
            android.util.Log.d("LinuxMonitor", "startMonitoring: launching loop")
            monitorJob = monitorScope.launch { monitorLoop() }
        }
    }

    private suspend fun CoroutineScope.monitorLoop() {
        var prevTotal = 0L
        var prevIdle = 0L
        var readIterations = 0

        while (isActive) {
            // 1. CPU Usage
            try {
                val statFile = File("/proc/stat")
                android.util.Log.d("LinuxMonitor", "exists=${statFile.exists()} canRead=${statFile.canRead()}")
                if (statFile.exists()) {
                    val firstLine = statFile.bufferedReader().use { it.readLine() }
                    if (readIterations % 10 == 0) {
                        android.util.Log.d(
                            "LinuxMonitor",
                            "stat len=${firstLine?.length ?: -1} line=${firstLine?.take(70)} prevTotal=$prevTotal",
                        )
                    }
                    readIterations++
                    if (firstLine != null && firstLine.startsWith("cpu ")) {
                        val parts = firstLine.split("\\s+".toRegex()).drop(1).mapNotNull { it.toLongOrNull() }
                        if (parts.size >= 4) {
                            val user = parts[0]
                            val nice = parts[1]
                            val system = parts[2]
                            val idle = parts[3]
                            val iowait = parts.getOrElse(4) { 0L }
                            val irq = parts.getOrElse(5) { 0L }
                            val softirq = parts.getOrElse(6) { 0L }
                            val steal = parts.getOrElse(7) { 0L }
                            // guest/guest_nice já estão contidos em user/nice:
                            // contá-los de novo inflaria o total e ajudaria o
                            // uso a ficar sempre artificialmente baixo.
                            val guest = parts.getOrElse(8) { 0L }
                            val guestNice = parts.getOrElse(9) { 0L }

                            val busy = user + nice + system + irq + softirq + steal - guest - guestNice
                            val totalIdle = idle + iowait
                            val total = busy + totalIdle

                            val diffTotal = total - prevTotal
                            val diffIdle = totalIdle - prevIdle

                            if (diffTotal > 0 && prevTotal > 0) {
                                val usage = ((diffTotal - diffIdle).toFloat() / diffTotal.toFloat()) * 100f
                                cpuUsagePercent = usage.coerceIn(0f, 100f)
                            }
                            prevTotal = total
                            prevIdle = totalIdle
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.d("LinuxMonitor", "cpu read failed: $e")
            }

            // 2. RAM Usage
            try {
                val memFile = File("/proc/meminfo")
                if (memFile.exists()) {
                    var totalKb = 0L
                    var availKb = 0L
                    memFile.forEachLine { line ->
                        if (line.startsWith("MemTotal:")) {
                            totalKb = line.filter { it.isDigit() }.toLongOrNull() ?: 0L
                        } else if (line.startsWith("MemAvailable:")) {
                            availKb = line.filter { it.isDigit() }.toLongOrNull() ?: 0L
                        }
                    }
                    if (totalKb > 0) {
                        ramTotalBytes = totalKb * 1024L
                        ramFreeBytes = availKb * 1024L
                        ramUsedBytes = (totalKb - availKb) * 1024L
                    }
                }
            } catch (_: Exception) {}

            // 3. Storage Usage
            try {
                val statFs = StatFs(Environment.getDataDirectory().path)
                val blockSize = statFs.blockSizeLong
                val totalBlocks = statFs.blockCountLong
                val availableBlocks = statFs.availableBlocksLong
                storageTotalBytes = totalBlocks * blockSize
                storageUsedBytes = (totalBlocks - availableBlocks) * blockSize
            } catch (_: Exception) {}

            isConnected = true
            delay(3000)
        }
    }

    fun formatMemory(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.1f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    val ramPercent: Float
        get() =
            if (ramTotalBytes > 0) {
                (ramUsedBytes.toFloat() / ramTotalBytes.toFloat()) * 100f
            } else 0f
}
