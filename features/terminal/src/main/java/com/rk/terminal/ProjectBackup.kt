package com.rk.terminal

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProjectBackupItem(
    val file: File,
    val name: String,
    val number: Int?,
    val sizeBytes: Long,
    val lastModified: Long,
    val changeDescription: String? = null,
)

object ProjectBackup {
    /**
     * Exatamente a regra do pack.py: `if "__pycache__" in str(file) or ".git" in str(file): continue` — comparação por
     * SUBSTRING no caminho inteiro, então também caem `.github`, `.gitignore`, `.githooks`, `.gitattributes` etc.
     *
     * (O script faz o `in` no caminho absoluto; aqui fazemos no caminho relativo para não zerar o backup se a raiz do
     * projeto contiver ".git" no nome — mesmo resultado em qualquer caminho normal.)
     */
    private fun isIgnoredByPack(relPath: String): Boolean = relPath.contains("__pycache__") || relPath.contains(".git")

    /**
     * `Backup`/`backups` ficam de fora para nunca embutir ZIP dentro de ZIP. O pack.py não precisa disso porque o alvo
     * é irmão da raiz, mas aqui o diretório pode acabar dentro do projeto (fallback de permissão).
     */
    private val NEVER_ZIP_DIRS = setOf("Backup", "backups")

    /**
     * restaurar_backup.py limpa TUDO dentro da raiz exceto estes 4 nomes: `if item.name in (".gradle", ".acside",
     * "build", "Backup"): continue` — inclusive `.git` e `backups` são removidos (o pack.py nunca coloca `.git` no ZIP,
     * então restaurar sem apagá-lo deixaria o repositório dessincronizado dos arquivos restaurados).
     */
    private val PRESERVE_ON_RESTORE =
        setOf(
            ".gradle",
            ".acside",
            "build",
            "Backup",
        )

    /** Resolve a pasta raiz real do projeto, normalizando o caminho entre /sdcard e /storage/emulated/0. */
    fun resolveProjectRoot(rawPath: String?): File? {
        if (rawPath.isNullOrBlank()) return null
        val trimmed = rawPath.trim()
        val file = File(trimmed)
        if (file.exists() && file.isDirectory) {
            // pack.py/restaurar_backup.py: se a pasta for "app", a raiz do projeto
            // é a pasta mãe (current_dir.parent) — Android sempre.
            if (file.name == "app" && file.parentFile != null) {
                return file.parentFile
            }
            return file
        }

        // Tenta alternar entre /sdcard e /storage/emulated/0
        val altPath =
            when {
                trimmed.startsWith("/sdcard") -> trimmed.replaceFirst("/sdcard", "/storage/emulated/0")
                trimmed.startsWith("/storage/emulated/0") -> trimmed.replaceFirst("/storage/emulated/0", "/sdcard")
                else -> null
            }
        if (altPath != null) {
            val altFile = File(altPath)
            if (altFile.exists() && altFile.isDirectory) {
                return altFile
            }
        }

        return if (file.isDirectory) file else null
    }

    /**
     * Resolve o diretório onde os backups do projeto devem ser guardados. Regra exata do pack.py/restaurar_backup.py:
     * `target_dir = project_root.parent / "Backup"` (irmão da raiz do projeto — criado se não existir). Os fallbacks só
     * entram se o pai não puder ser usado (raiz do sistema / sem permissão).
     */
    fun resolveBackupDir(projectRoot: File): File {
        val parent = projectRoot.parentFile
        val rootPath = projectRoot.absolutePath.trimEnd('/')
        val isSystemRoot =
            rootPath.isEmpty() ||
                rootPath == "/sdcard" ||
                rootPath == "/storage/emulated/0" ||
                rootPath == "/home" ||
                rootPath == "/root"

        // 1. pack.py: project_root.parent / "Backup"
        if (parent != null && parent != projectRoot && !isSystemRoot) {
            val parentBackup = File(parent, "Backup")
            if (parentBackup.mkdirs() || parentBackup.isDirectory) return parentBackup
        }

        // 2. Fallbacks: dentro do projeto e armazenamento externo.
        val inProject = File(projectRoot, "Backup")
        for (fallback in listOf(inProject, File("/sdcard/Backup"), File("/storage/emulated/0/Backup"))) {
            if (fallback.mkdirs() || fallback.isDirectory) return fallback
        }
        return inProject
    }

    /** Obtém o próximo nome de arquivo ZIP para backup (1.zip, 2.zip, etc.) */
    fun getNextZipName(backupDir: File): String {
        if (!backupDir.exists()) {
            backupDir.mkdirs()
            return "1.zip"
        }
        val pattern = Regex("""^(\d+)\.zip$""")
        val existing =
            backupDir
                .listFiles()
                ?.mapNotNull { f -> pattern.matchEntire(f.name)?.groupValues?.get(1)?.toIntOrNull() }
                .orEmpty()

        val next = (existing.maxOrNull() ?: 0) + 1
        return "$next.zip"
    }

    /**
     * Lista os backups disponíveis — `get_backups()` do restaurar_backup.py: só aceita `^(\d+)\.zip$`, ordenado
     * crescente por número.
     */
    fun listBackups(backupDir: File): List<ProjectBackupItem> {
        if (!backupDir.exists() || !backupDir.isDirectory) return emptyList()
        val numPattern = Regex("""^(\d+)\.zip$""")
        return backupDir
            .listFiles { f -> f.isFile && numPattern.matches(f.name) }
            ?.map { file ->
                val num = numPattern.matchEntire(file.name)?.groupValues?.get(1)?.toIntOrNull()
                val changeDesc = readChangeDescriptionFromZip(file)
                ProjectBackupItem(
                    file = file,
                    name = file.name,
                    number = num,
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                    changeDescription = changeDesc,
                )
            }
            ?.sortedWith(compareBy<ProjectBackupItem> { it.number ?: Int.MAX_VALUE }.thenBy { it.lastModified })
            .orEmpty()
    }

    private fun readChangeDescriptionFromZip(zipFile: File): String? {
        return runCatching {
            ZipFile(zipFile).use { zf ->
                val entry = zf.getEntry("changes.txt") ?: return@use null
                zf.getInputStream(entry).bufferedReader().use { it.readText().trim() }
            }
        }
            .getOrNull()
    }

    /** Executa o backup nativo do projeto para um ZIP. Retorna o arquivo ZIP gerado ou falha com exception. */
    suspend fun createBackup(
        projectRoot: File,
        changeDescription: String? = null,
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val backupDir = resolveBackupDir(projectRoot)
                val zipName = getNextZipName(backupDir)
                val targetZip = File(backupDir, zipName)
                val tempZip = File(backupDir, "$zipName.part")

                // 1. Limpeza de pastas temporárias de cache antes do backup
                File(projectRoot, "app/.gradle").deleteRecursively()
                File(projectRoot, "app/.cxx").deleteRecursively()
                File(projectRoot, "app/.acside").deleteRecursively()

                // 2. Grava changes.txt temporário se fornecido
                val changesFile = File(projectRoot, "changes.txt")
                val wroteChanges =
                    if (!changeDescription.isNullOrBlank()) {
                        changesFile.writeText(changeDescription.trim())
                        true
                    } else false

                try {
                    if (tempZip.exists()) tempZip.delete()

                    ZipOutputStream(FileOutputStream(tempZip).buffered()).use { zos ->
                        val rootPath = projectRoot.canonicalPath

                        /** Caminho relativo à raiz — mesmo cálculo de `file.relative_to(project_root)`. */
                        fun relOf(file: File): String {
                            val canonical = file.canonicalPath
                            return if (canonical.startsWith(rootPath)) {
                                canonical.substring(rootPath.length).trimStart(File.separatorChar, '/')
                            } else {
                                file.path.removePrefix(projectRoot.path).trimStart(File.separatorChar, '/')
                            }
                        }

                        fun addFileToZip(file: File) {
                            val relPath = relOf(file)
                            if (relPath.isEmpty()) return

                            // pack.py: "__pycache__" in str(file) or ".git" in str(file)
                            if (isIgnoredByPack(relPath)) return

                            val segments = relPath.split('/', File.separatorChar)
                            if (segments.any { it in NEVER_ZIP_DIRS }) return

                            // pack.py: dentro de "build" só entram arquivos .apk
                            if ("build" in segments) {
                                if (!file.isFile || !file.name.endsWith(".apk")) return
                            }

                            if (file.isDirectory) return

                            // Não embutir o próprio ZIP (nem o .part) no pacote
                            if (
                                file.canonicalPath == tempZip.canonicalPath ||
                                    file.canonicalPath == targetZip.canonicalPath
                            ) {
                                return
                            }

                            val entry = ZipEntry(relPath.replace('\\', '/'))
                            entry.time = file.lastModified()
                            zos.putNextEntry(entry)
                            file.inputStream().buffered().use { fis -> fis.copyTo(zos) }
                            zos.closeEntry()
                        }

                        fun walk(dir: File) {
                            val children = dir.listFiles() ?: return
                            for (child in children) {
                                val name = child.name
                                if (name in NEVER_ZIP_DIRS) continue
                                // Poda cedo pastas ignoradas pelo pack.py (ex.: .git com milhares de objetos)
                                if (child.isDirectory && isIgnoredByPack(relOf(child))) continue
                                if (child.isDirectory) {
                                    if (name == "build") {
                                        // pack.py: só APKs dentro de diretórios build
                                        child
                                            .walkTopDown()
                                            .filter { it.isFile && it.name.endsWith(".apk") }
                                            .forEach { addFileToZip(it) }
                                    } else {
                                        walk(child)
                                    }
                                } else {
                                    addFileToZip(child)
                                }
                            }
                        }

                        walk(projectRoot)
                    }

                    if (tempZip.renameTo(targetZip)) {
                        targetZip
                    } else {
                        tempZip.copyTo(targetZip, overwrite = true)
                        tempZip.delete()
                        targetZip
                    }
                } finally {
                    if (wroteChanges && changesFile.exists()) {
                        changesFile.delete()
                    }
                    if (tempZip.exists()) tempZip.delete()
                }
            }
        }

    /** Restaura o arquivo de backup para o projeto nativamente. */
    suspend fun restoreBackup(
        projectRoot: File,
        backupZip: File,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(backupZip.exists() && backupZip.isFile) {
                    "Arquivo de backup não encontrado: ${backupZip.name}"
                }
                if (!projectRoot.exists()) projectRoot.mkdirs()

                // 1. Limpa os arquivos atuais do projeto, preservando pastas de backup e caches locais
                projectRoot.listFiles()?.forEach { item ->
                    if (item.name !in PRESERVE_ON_RESTORE) {
                        if (item.isDirectory) {
                            item.deleteRecursively()
                        } else {
                            item.delete()
                        }
                    }
                }

                // 2. Extrai o ZIP diretamente em projectRoot com verificação de zip-slip
                val rootCanonical = projectRoot.canonicalPath + File.separator
                ZipInputStream(FileInputStream(backupZip).buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(projectRoot, entry.name)
                        if (
                            !outFile.canonicalPath.startsWith(rootCanonical) &&
                                outFile.canonicalPath != projectRoot.canonicalPath
                        ) {
                            throw SecurityException("Zip slip detectado na entrada: ${entry.name}")
                        }

                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).buffered().use { fos -> zis.copyTo(fos) }
                            if (outFile.name == "gradlew") {
                                outFile.setExecutable(true)
                            }
                        }
                        entry = zis.nextEntry
                    }
                }
            }
        }

    /** Extrai qualquer arquivo ZIP para um diretório de destino de forma segura (com proteção anti-zip slip). */
    suspend fun extractZipToDir(
        zipFile: File,
        destDir: File,
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(zipFile.exists() && zipFile.isFile) { "Arquivo ZIP não encontrado: ${zipFile.name}" }
                if (!destDir.exists()) destDir.mkdirs()
                val destCanonical = destDir.canonicalPath + File.separator
                var count = 0
                ZipInputStream(FileInputStream(zipFile).buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(destDir, entry.name)
                        if (
                            !outFile.canonicalPath.startsWith(destCanonical) &&
                                outFile.canonicalPath != destDir.canonicalPath
                        ) {
                            throw SecurityException("Zip slip detectado na entrada: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).buffered().use { fos -> zis.copyTo(fos) }
                            count++
                        }
                        entry = zis.nextEntry
                    }
                }
                count
            }
        }

    /** Compacta um arquivo ou diretório individual em um arquivo ZIP. */
    suspend fun compressToZip(
        source: File,
        destZip: File,
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(source.exists()) { "Arquivo/Pasta de origem não existe: ${source.name}" }
                destZip.parentFile?.mkdirs()
                val tempZip = File(destZip.parentFile, ".${destZip.name}.tmp")
                ZipOutputStream(FileOutputStream(tempZip).buffered()).use { zos ->
                    if (source.isFile) {
                        val entry = ZipEntry(source.name)
                        entry.time = source.lastModified()
                        zos.putNextEntry(entry)
                        source.inputStream().buffered().use { fis -> fis.copyTo(zos) }
                        zos.closeEntry()
                    } else {
                        val basePrefix = source.absolutePath.trimEnd(File.separatorChar) + File.separator
                        source
                            .walkTopDown()
                            .filter { it.isFile }
                            .forEach { f ->
                                val relPath = f.absolutePath.removePrefix(basePrefix).replace('\\', '/')
                                val entry = ZipEntry(relPath)
                                entry.time = f.lastModified()
                                zos.putNextEntry(entry)
                                f.inputStream().buffered().use { fis -> fis.copyTo(zos) }
                                zos.closeEntry()
                            }
                    }
                }
                if (tempZip.renameTo(destZip)) {
                    destZip
                } else {
                    tempZip.copyTo(destZip, overwrite = true)
                    tempZip.delete()
                    destZip
                }
            }
        }
}
