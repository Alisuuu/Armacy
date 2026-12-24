package com.rk.terminal

import android.content.Context
import android.os.StatFs
import com.rk.file.sandboxDir
import com.rk.file.sandboxHomeDir
import com.rk.resources.strings
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StorageCleanResult(
    val bytesFreed: Long,
    val details: List<String>,
)

data class GradleStorageStats(
    val totalBytes: Long,
    val gradleBytes: Long,
    val workspaceBytes: Long,
)

data class StorageCategoryEntry(
    val id: String,
    val labelRes: Int,
    val bytes: Long,
    val cleanable: Boolean,
)

data class EnvironmentStorageReport(
    val totalEnvBytes: Long,
    val deviceFreeBytes: Long,
    val deviceTotalBytes: Long,
    val categories: List<StorageCategoryEntry>,
    val workspaceEntries: List<WorkspaceCacheEntry> = emptyList(),
)

data class WorkspaceCacheEntry(
    val name: String,
    val path: String,
    val bytes: Long,
)

object StorageCleaner {
    private const val ONE_DAY_MS = 24L * 60 * 60 * 1000
    private const val MAX_BUILD_CACHE_BYTES = 600L * 1024 * 1024 // 600 MB
    private const val TARGET_BUILD_CACHE_BYTES = 350L * 1024 * 1024 // 350 MB
    private const val MAX_TOTAL_GRADLE_BUDGET_BYTES = 2_500_000_000L // 2.5 GB

    fun formatBytes(bytes: Long): String =
        when {
            bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
            bytes >= 1024L * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
            bytes >= 1024L -> String.format(Locale.US, "%.0f kB", bytes / 1024.0)
            else -> "$bytes B"
        }

    fun dirSize(file: File): Long =
        if (!file.exists()) 0L
        else if (file.isDirectory) {
            file.listFiles()?.sumOf { child -> dirSize(child) } ?: 0L
        } else {
            file.length()
        }

    /** Mede o uso atual de disco do Gradle (~/.gradle) e dos workspaces espelhados (~/.cache/azterm). */
    suspend fun getGradleStorageStats(): GradleStorageStats =
        withContext(Dispatchers.IO) {
            val home = sandboxHomeDir()
            val gradleBytes = dirSize(File(home, ".gradle"))
            val workspaceBytes = dirSize(File(home, ".cache/azterm"))
            GradleStorageStats(
                totalBytes = gradleBytes + workspaceBytes,
                gradleBytes = gradleBytes,
                workspaceBytes = workspaceBytes,
            )
        }

    suspend fun analyzeEnvironmentStorage(context: Context): EnvironmentStorageReport =
        withContext(Dispatchers.IO) {
            val home = sandboxHomeDir()
            val sandbox = sandboxDir()
            val stat = runCatching { StatFs(sandbox.absolutePath) }.getOrNull()
            val freeBytes = stat?.availableBytes ?: 0L
            val totalBytes = stat?.totalBytes ?: 0L

            val gradleBytes = dirSize(File(home, ".gradle"))
            val wsBytes = dirSize(File(home, ".cache/azterm"))
            val cacheTotal = dirSize(File(home, ".cache"))
            val otherCacheBytes = (cacheTotal - wsBytes).coerceAtLeast(0L)
            val aptBytes =
                dirSize(File(sandbox, "var/cache/apt/archives")) +
                    dirSize(File(sandbox, "var/lib/apt/lists"))
            val pkgMgrBytes =
                dirSize(File(home, ".npm")) +
                    dirSize(File(home, ".cargo/registry")) +
                    dirSize(File(home, ".cargo-target"))
            val tmpBytes =
                dirSize(File(sandbox, "tmp")) +
                    dirSize(File(home, ".local/share/Trash"))
            val appCacheBytes = dirSize(context.cacheDir) + dirSize(context.codeCacheDir)
            val rootfsBytes = dirSize(File(sandbox, "usr")) + dirSize(File(sandbox, "opt"))

            val categories =
                listOf(
                        StorageCategoryEntry("gradle", strings.storage_cat_gradle, gradleBytes, true),
                        StorageCategoryEntry("workspaces", strings.storage_cat_workspaces, wsBytes, true),
                        StorageCategoryEntry("cache", strings.storage_cat_cache, otherCacheBytes, true),
                        StorageCategoryEntry("apt", strings.storage_cat_apt, aptBytes, true),
                        StorageCategoryEntry("pkg_mgr", strings.storage_cat_pkg_managers, pkgMgrBytes, true),
                        StorageCategoryEntry("tmp", strings.storage_cat_tmp, tmpBytes, true),
                        StorageCategoryEntry("app_cache", strings.storage_cat_app_cache, appCacheBytes, true),
                        StorageCategoryEntry("rootfs", strings.storage_cat_rootfs, rootfsBytes, false),
                    )
                    .filter { it.bytes > 0L }
                    .sortedByDescending { it.bytes }

            val wsDir = File(home, ".cache/azterm")
            val workspaceEntries =
                wsDir.listFiles()
                    ?.filter { it.isDirectory && it.name != "keystore" }
                    ?.map { child ->
                        WorkspaceCacheEntry(
                            name = child.name,
                            path = child.absolutePath,
                            bytes = dirSize(child),
                        )
                    }
                    ?.filter { it.bytes > 0L }
                    ?.sortedByDescending { it.bytes }
                    ?: emptyList()

            EnvironmentStorageReport(
                totalEnvBytes = categories.sumOf { it.bytes },
                deviceFreeBytes = freeBytes,
                deviceTotalBytes = totalBytes,
                categories = categories,
                workspaceEntries = workspaceEntries,
            )
        }

    suspend fun cleanCategory(categoryId: String, context: Context, projectDir: File? = null): Long =
        withContext(Dispatchers.IO) {
            val home = sandboxHomeDir()
            val sandbox = sandboxDir()
            when (categoryId) {
                "gradle" -> cleanDeepStorage(projectDir = projectDir, cleanProjectBuild = true, context = null, cleanExtraCaches = false).bytesFreed
                "workspaces" -> {
                    val dir = File(home, ".cache/azterm")
                    var freed = 0L
                    dir.listFiles()?.forEach { child ->
                        if (child.name != "keystore") {
                            val sz = dirSize(child)
                            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) freed += sz
                        }
                    }
                    freed
                }
                "cache" -> {
                    val dir = File(home, ".cache")
                    var freed = 0L
                    dir.listFiles()?.forEach { child ->
                        if (child.name != "azterm") {
                            val sz = dirSize(child)
                            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) freed += sz
                        }
                    }
                    freed
                }
                "apt" -> {
                    var freed = 0L
                    val archives = File(sandbox, "var/cache/apt/archives")
                    archives.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.endsWith(".deb")) {
                            val sz = f.length()
                            if (f.delete()) freed += sz
                        }
                    }
                    listOf(File(sandbox, "var/cache/apt/pkgcache.bin"), File(sandbox, "var/cache/apt/srcpkgcache.bin")).forEach { f ->
                        if (f.isFile) {
                            val sz = f.length()
                            if (f.delete()) freed += sz
                        }
                    }
                    freed
                }
                "pkg_mgr" -> {
                    var freed = 0L
                    listOf(
                            File(home, ".npm/_cacache"),
                            File(home, ".cargo/registry/cache"),
                            File(home, ".cargo-target"),
                        )
                        .forEach { target ->
                            if (target.exists()) {
                                val sz = dirSize(target)
                                if (runCatching { target.deleteRecursively() }.getOrDefault(false)) freed += sz
                            }
                        }
                    freed
                }
                "tmp" -> {
                    var freed = 0L
                    val tmp = File(sandbox, "tmp")
                    tmp.listFiles()?.forEach { f ->
                        if (f.name != ".X11-unix" && f.name != ".X1-lock" && f.name != "xdg") {
                            val sz = dirSize(f)
                            if (runCatching { f.deleteRecursively() }.getOrDefault(false)) freed += sz
                        }
                    }
                    val trash = File(home, ".local/share/Trash")
                    if (trash.exists()) {
                        val sz = dirSize(trash)
                        if (runCatching { trash.deleteRecursively() }.getOrDefault(false)) freed += sz
                    }
                    freed
                }
                "app_cache" -> {
                    var freed = 0L
                    listOf(context.cacheDir, context.codeCacheDir).forEach { dir ->
                        dir.listFiles()?.forEach { child ->
                            val sz = dirSize(child)
                            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) freed += sz
                        }
                    }
                    freed
                }
                else -> 0L
            }
        }

    /**
     * Instala política global do Gradle em `~/.gradle/init.d/azterm-cache-policy.gradle` e limites em
     * `~/.gradle/gradle.properties` para impedir crescimento infinito (>30GB) mesmo em builds manuais no terminal.
     */
    fun ensureGradlePolicyFiles() {
        runCatching {
            val home = sandboxHomeDir()
            val initDir = File(home, ".gradle/init.d").apply { mkdirs() }
            val initFile = File(initDir, "azterm-cache-policy.gradle")
            val initContent =
                """
                // Gerado automaticamente pelo Azterm para evitar acúmulo excessivo de cache (>30GB)
                gradle.settingsEvaluated { settings ->
                    settings.buildCache {
                        local {
                            removeUnusedEntriesAfterDays = 2
                        }
                    }
                }
                """.trimIndent() + "\n"
            if (!initFile.exists() || initFile.readText() != initContent) {
                initFile.writeText(initContent)
            }

            val globalProps = File(home, ".gradle/gradle.properties")
            val existing = if (globalProps.isFile) globalProps.readText() else ""
            val desired =
                listOf(
                    "org.gradle.daemon.idletimeout=300000",
                    "org.gradle.vfs.watch=false",
                    "org.gradle.workers.max=2",
                    "kotlin.daemon.jvm.options=-Xmx1024m",
                )
            val additions =
                desired.filter { prop ->
                    val key = prop.substringBefore('=')
                    !existing.contains("$key=")
                }
            if (additions.isNotEmpty()) {
                val sep = if (existing.isNotEmpty() && !existing.endsWith("\n")) "\n" else ""
                globalProps.parentFile?.mkdirs()
                globalProps.writeText(existing + sep + additions.joinToString("\n") + "\n")
            }
        }
    }

    /**
     * Aplica orçamento automático de armazenamento após cada build para que `~/.gradle` + `~/.cache/azterm` nunca
     * passem de [maxTotalBytes] (padrão 2.5 GB), preservando o cache incremental do [activeBuildDir].
     */
    suspend fun enforceGradleStorageBudget(
        activeBuildDir: File? = null,
        maxTotalBytes: Long = MAX_TOTAL_GRADLE_BUDGET_BYTES,
    ): Long =
        withContext(Dispatchers.IO) {
            var freed = 0L
            val home = sandboxHomeDir()
            val now = System.currentTimeMillis()
            val activeCanonical = runCatching { activeBuildDir?.canonicalPath }.getOrNull()

            // 1. Limpa temporários e logs voláteis que não afetam builds incrementais
            listOf(
                    File(home, ".gradle/.tmp"),
                    File(home, ".gradle/caches/.tmp"),
                    File(home, ".gradle/caches/journal-1"),
                    File(home, ".gradle/kotlin-profile"),
                )
                .forEach { target ->
                    if (target.exists()) {
                        val sz = dirSize(target)
                        if (runCatching { target.deleteRecursively() }.getOrDefault(false)) freed += sz
                    }
                }

            // Logs antigos de daemon (> 1 dia)
            val daemonDir = File(home, ".gradle/daemon")
            if (daemonDir.isDirectory) {
                daemonDir.listFiles()?.forEach { verDir ->
                    if (verDir.isDirectory) {
                        verDir.listFiles()?.forEach { f ->
                            if (f.name.endsWith(".out.log") && now - f.lastModified() > ONE_DAY_MS) {
                                val sz = f.length()
                                if (f.delete()) freed += sz
                            }
                        }
                    }
                }
            }

            // 2. Mantém apenas as 2 distribuições de wrapper mais recentes
            val distsDir = File(home, ".gradle/wrapper/dists")
            if (distsDir.isDirectory) {
                val dists = distsDir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.lastModified() }
                if (dists != null && dists.size > 2) {
                    dists.drop(2).forEach { oldDist ->
                        val sz = dirSize(oldDist)
                        if (runCatching { oldDist.deleteRecursively() }.getOrDefault(false)) freed += sz
                    }
                }
            }

            // 3. Remove caches de versões antigas do Gradle (mantém só a mais recente)
            val gradleCaches = File(home, ".gradle/caches")
            if (gradleCaches.isDirectory) {
                val versionDirs =
                    gradleCaches
                        .listFiles()
                        ?.filter { it.isDirectory && it.name.matches(Regex("""^\d+\.\d+.*""")) }
                        ?.sortedByDescending { it.lastModified() }
                if (versionDirs != null && versionDirs.size > 1) {
                    versionDirs.drop(1).forEach { oldVer ->
                        val sz = dirSize(oldVer)
                        if (runCatching { oldVer.deleteRecursively() }.getOrDefault(false)) freed += sz
                    }
                }

                // Remove transforms-* não usados há mais de 3 dias
                gradleCaches
                    .listFiles()
                    ?.filter { it.isDirectory && it.name.startsWith("transforms-") }
                    ?.forEach { trDir ->
                        if (now - trDir.lastModified() > 3 * ONE_DAY_MS) {
                            val sz = dirSize(trDir)
                            if (runCatching { trDir.deleteRecursively() }.getOrDefault(false)) freed += sz
                        }
                    }
            }

            // 4. Limita ~/.gradle/caches/build-cache-1 (LRU) a 600 MB -> poda até 350 MB
            val buildCache = File(home, ".gradle/caches/build-cache-1")
            if (buildCache.isDirectory) {
                freed += trimDirectoryLru(buildCache, MAX_BUILD_CACHE_BYTES, TARGET_BUILD_CACHE_BYTES)
            }

            // 5. Poda workspaces inativos em ~/.cache/azterm
            val aztermCache = File(home, ".cache/azterm")
            if (aztermCache.isDirectory) {
                val workspaces =
                    aztermCache
                        .listFiles()
                        ?.filter { it.isDirectory && it.name != "keystore" }
                        ?.sortedByDescending { it.lastModified() }
                        ?: emptyList()

                workspaces.forEach { ws ->
                    val isCurrent = activeCanonical != null && runCatching { ws.canonicalPath }.getOrNull() == activeCanonical
                    if (!isCurrent) {
                        val ageMs = now - ws.lastModified()
                        if (ageMs > 7 * ONE_DAY_MS) {
                            val sz = dirSize(ws)
                            if (runCatching { ws.deleteRecursively() }.getOrDefault(false)) freed += sz
                        } else if (ageMs > 2 * ONE_DAY_MS || dirSize(aztermCache) > 1024L * 1024 * 1024) {
                            listOf("build", ".gradle", ".cxx", "app/build", "app/.cxx").forEach { sub ->
                                val target = File(ws, sub)
                                if (target.exists()) {
                                    val sz = dirSize(target)
                                    if (runCatching { target.deleteRecursively() }.getOrDefault(false)) freed += sz
                                }
                            }
                        }
                    }
                }
            }

            // 6. Se o total ainda passar do orçamento máximo, poda artefatos antigos de modules-2
            val currentTotal = dirSize(File(home, ".gradle")) + dirSize(File(home, ".cache/azterm"))
            if (currentTotal > maxTotalBytes) {
                val modulesFiles = File(home, ".gradle/caches/modules-2/files-2.1")
                if (modulesFiles.isDirectory) {
                    val excess = currentTotal - (maxTotalBytes * 8 / 10)
                    val files =
                        modulesFiles.walkTopDown().filter { it.isFile }.sortedBy { it.lastModified() }.toList()
                    var trimmed = 0L
                    for (f in files) {
                        if (trimmed >= excess) break
                        val sz = f.length()
                        if (f.delete()) {
                            trimmed += sz
                            freed += sz
                        }
                    }
                }
            }

            freed
        }

    private fun trimDirectoryLru(dir: File, maxBytes: Long, targetBytes: Long): Long {
        val total = dirSize(dir)
        if (total <= maxBytes) return 0L
        val files =
            dir.listFiles()?.filter { it.isFile && it.name != "gc.properties" && it.name != "build-cache-1.lock" }
                ?.sortedBy { it.lastModified() }
                ?: return 0L
        var current = total
        var freed = 0L
        for (f in files) {
            if (current <= targetBytes) break
            val sz = f.length()
            if (f.delete()) {
                current -= sz
                freed += sz
            }
        }
        return freed
    }

    /**
     * Realiza limpeza profunda do armazenamento do app e do ambiente de build:
     * - Para daemons do Gradle
     * - Limpa caches acumulados do Gradle (/home/.gradle/caches, transforms, build-cache, wrapper/dists antigos)
     * - Limpa workspaces temporários de build (/home/.cache/azterm)
     * - Limpa temporários (.tmp, daemon logs, kotlin-profile)
     * - Opcionalmente limpa pastas de build de projetos locais
     */
    suspend fun cleanDeepStorage(
        projectDir: File? = null,
        cleanProjectBuild: Boolean = true,
        context: Context? = null,
        cleanExtraCaches: Boolean = true,
    ): StorageCleanResult =
        withContext(Dispatchers.IO) {
            var totalFreed = 0L
            val details = mutableListOf<String>()
            val home = sandboxHomeDir()

            // 1. Mata processos/daemons do Gradle para liberar travas de arquivo no Linux
            runCatching {
                val pidsToKill = mutableListOf<Int>()
                File("/proc").listFiles()?.forEach { f ->
                    val pid = f.name.toIntOrNull() ?: return@forEach
                    val cmd = runCatching { File(f, "cmdline").readText() }.getOrDefault("")
                    if (cmd.contains("gradle") && cmd.contains("daemon")) {
                        pidsToKill.add(pid)
                    }
                }
                pidsToKill.forEach { pid -> runCatching { android.os.Process.killProcess(pid) } }
            }

            // 2. Limpar workspaces espelhados do azterm (/home/.cache/azterm)
            val aztermCache = File(home, ".cache/azterm")
            if (aztermCache.exists()) {
                val sz = dirSize(aztermCache)
                if (sz > 0) {
                    runCatching { aztermCache.deleteRecursively() }
                    totalFreed += sz
                    details.add("Workspaces de build: ${formatBytes(sz)}")
                }
            }

            // 3. Limpar /home/.gradle/caches/build-cache-1 (o maior acumulador de GBs entre builds)
            val buildCache = File(home, ".gradle/caches/build-cache-1")
            if (buildCache.exists()) {
                val sz = dirSize(buildCache)
                if (sz > 0) {
                    runCatching { buildCache.deleteRecursively() }
                    totalFreed += sz
                    details.add("Gradle build-cache: ${formatBytes(sz)}")
                }
            }

            // 4. Limpar /home/.gradle/caches/transforms-*, caches de versões antigas e caches temporários
            val gradleCaches = File(home, ".gradle/caches")
            if (gradleCaches.exists() && gradleCaches.isDirectory) {
                gradleCaches.listFiles()?.forEach { item ->
                    if (
                        item.name.startsWith("transforms-") ||
                            item.name.startsWith("build-cache-") ||
                            item.name.matches(Regex("""^\d+\.\d+.*""")) ||
                            item.name == "jars-9" ||
                            item.name == "journal-1" ||
                            item.name == ".tmp"
                    ) {
                        val sz = dirSize(item)
                        if (sz > 0) {
                            runCatching { item.deleteRecursively() }
                            totalFreed += sz
                        }
                    }
                }
            }

            // 5. Limpar /home/.gradle/daemon, .tmp e kotlin-profile
            listOf(
                    File(home, ".gradle/daemon"),
                    File(home, ".gradle/.tmp"),
                    File(home, ".gradle/kotlin-profile"),
                )
                .forEach { target ->
                    if (target.exists()) {
                        val sz = dirSize(target)
                        runCatching { target.deleteRecursively() }
                        totalFreed += sz
                    }
                }

            // 6. Limpar build/, .gradle/ e .cxx/ do projeto ativo se fornecido
            if (cleanProjectBuild && projectDir != null && projectDir.isDirectory) {
                listOf(
                        File(projectDir, "build"),
                        File(projectDir, "app/build"),
                        File(projectDir, "app/.cxx"),
                        File(projectDir, ".gradle"),
                    )
                    .forEach { target ->
                        if (target.exists()) {
                            val sz = dirSize(target)
                            runCatching { target.deleteRecursively() }
                            totalFreed += sz
                        }
                    }
            }

            // 7. Limpar caches extras do ambiente (APT, .cache, NPM/Cargo, /tmp, Lixeira e cache do app)
            if (cleanExtraCaches) {
                val sandbox = sandboxDir()
                val aptArchives = File(sandbox, "var/cache/apt/archives")
                aptArchives.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.endsWith(".deb")) {
                        val sz = f.length()
                        if (f.delete()) totalFreed += sz
                    }
                }
                File(home, ".cache").listFiles()?.forEach { child ->
                    if (child.name != "azterm") {
                        val sz = dirSize(child)
                        if (runCatching { child.deleteRecursively() }.getOrDefault(false)) totalFreed += sz
                    }
                }
                listOf(
                        File(home, ".npm/_cacache"),
                        File(home, ".cargo/registry/cache"),
                        File(home, ".cargo-target"),
                        File(home, ".local/share/Trash"),
                    )
                    .forEach { target ->
                        if (target.exists()) {
                            val sz = dirSize(target)
                            if (runCatching { target.deleteRecursively() }.getOrDefault(false)) totalFreed += sz
                        }
                    }
                File(sandbox, "tmp").listFiles()?.forEach { f ->
                    if (f.name != ".X11-unix" && f.name != ".X1-lock" && f.name != "xdg") {
                        val sz = dirSize(f)
                        if (runCatching { f.deleteRecursively() }.getOrDefault(false)) totalFreed += sz
                    }
                }
                if (context != null) {
                    listOf(context.cacheDir, context.codeCacheDir).forEach { dir ->
                        dir.listFiles()?.forEach { child ->
                            val sz = dirSize(child)
                            if (runCatching { child.deleteRecursively() }.getOrDefault(false)) totalFreed += sz
                        }
                    }
                }
            }

            ensureGradlePolicyFiles()

            if (totalFreed > 0 && details.isEmpty()) {
                details.add("Caches do Gradle e build: ${formatBytes(totalFreed)}")
            }

            StorageCleanResult(bytesFreed = totalFreed, details = details)
        }
}
