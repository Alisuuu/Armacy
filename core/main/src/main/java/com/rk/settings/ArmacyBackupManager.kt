package com.rk.settings

import android.content.Context
import android.os.Environment
import com.rk.file.sandboxHomeDir
import com.rk.file.themeDir
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ArmacyBackupManager {
    private val excludedDirNames =
        setOf(
            ".cache",
            "node_modules",
            ".gradle",
            ".kotlin",
            "__pycache__",
            ".dart_tool",
        )

    fun backupDir(context: Context): File {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val publicDir = File(downloads, "ArmacyBackups")
        if (runCatching { publicDir.mkdirs() || publicDir.isDirectory }.getOrDefault(false) && publicDir.canWrite()) {
            return publicDir
        }
        val ext = context.getExternalFilesDir("backups")
        if (ext != null && (ext.mkdirs() || ext.isDirectory)) return ext
        return File(context.filesDir, "backups").apply { mkdirs() }
    }

    fun listBackups(context: Context): List<File> {
        val dir = backupDir(context)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.equals("zip", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    suspend fun createFullBackupZip(context: Context): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = backupDir(context)
                dir.mkdirs()
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                val outFile = File(dir, "armacy-backup-$stamp.zip")
                val tmpFile = File(dir, ".armacy-backup-$stamp.tmp")
                var entryCount = 0

                ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { zos ->
                    val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
                    if (prefsDir.isDirectory) {
                        entryCount += zipDirectory(zos, prefsDir, "shared_prefs")
                    }
                    val tDir = themeDir()
                    if (tDir.isDirectory) {
                        entryCount += zipDirectory(zos, tDir, "themes")
                    }
                    val home = sandboxHomeDir()
                    if (home.isDirectory) {
                        entryCount += zipDirectory(zos, home, "home")
                    }
                    val meta =
                        """
                        {
                          "app": "Armacy",
                          "createdAt": "$stamp",
                          "entries": $entryCount
                        }
                        """.trimIndent()
                    zos.putNextEntry(ZipEntry("backup-meta.json"))
                    zos.write(meta.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
                outFile
            }
        }

    suspend fun restoreFromZipFile(context: Context, zipFile: File): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                FileInputStream(zipFile).use { fis ->
                    restoreFromZipStreamSync(context, fis)
                }
            }
        }

    suspend fun restoreFromZipStream(context: Context, inputStream: InputStream): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                restoreFromZipStreamSync(context, inputStream)
            }
        }

    private fun restoreFromZipStreamSync(context: Context, inputStream: InputStream): Int {
        val prefsRoot = File(context.applicationInfo.dataDir, "shared_prefs").apply { mkdirs() }
        val themesRoot = themeDir().apply { mkdirs() }
        val homeRoot = sandboxHomeDir().apply { mkdirs() }
        var restored = 0

        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            var entry = zis.nextEntry
            val buffer = ByteArray(16 * 1024)
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                val target: File? =
                    when {
                        name.startsWith("shared_prefs/") -> safeChild(prefsRoot, name.removePrefix("shared_prefs/"))
                        name.startsWith("themes/") -> safeChild(themesRoot, name.removePrefix("themes/"))
                        name.startsWith("home/") -> safeChild(homeRoot, name.removePrefix("home/"))
                        else -> null
                    }
                if (target != null) {
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                fos.write(buffer, 0, read)
                            }
                        }
                        restored++
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return restored
    }

    private fun safeChild(root: File, rel: String): File? {
        if (rel.isBlank()) return null
        val rootCanonical = root.canonicalFile
        val child = File(rootCanonical, rel).canonicalFile
        val rootPath = rootCanonical.path
        return if (child.path == rootPath || child.path.startsWith("$rootPath${File.separator}")) child else null
    }

    private fun zipDirectory(zos: ZipOutputStream, root: File, prefix: String): Int {
        var count = 0
        val stack = ArrayDeque<Pair<File, String>>()
        stack.add(root to prefix)
        val buffer = ByteArray(16 * 1024)

        while (stack.isNotEmpty()) {
            val (dir, relBase) = stack.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                val name = child.name
                if (name == "." || name == "..") continue
                if (child.isDirectory) {
                    if (name in excludedDirNames) continue
                    // Skip installed azterm repo caches inside $HOME/azterm except skills
                    if (relBase == "home" && name == "azterm") continue
                    stack.add(child to "$relBase/$name")
                } else if (child.isFile) {
                    if (child.length() > 50L * 1024L * 1024L && child.extension.equals("apk", ignoreCase = true)) {
                        continue
                    }
                    val entryPath = "$relBase/$name"
                    runCatching {
                        zos.putNextEntry(ZipEntry(entryPath))
                        FileInputStream(child).use { fis ->
                            while (true) {
                                val read = fis.read(buffer)
                                if (read <= 0) break
                                zos.write(buffer, 0, read)
                            }
                        }
                        zos.closeEntry()
                        count++
                    }
                }
            }
        }
        return count
    }
}
