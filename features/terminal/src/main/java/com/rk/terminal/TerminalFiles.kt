package com.rk.terminal

import com.rk.file.child
import com.rk.file.createFileIfNot
import com.rk.file.localBinDir
import com.rk.file.sandboxDir
import com.rk.file.sandboxHomeDir
import com.rk.utils.application
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipInputStream
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// ponytail: one-shot per process — scripts only change at app update (which
// restarts the process), so re-reading+comparing 5 assets on every session
// spawn is pure waste. Reset to false if manual file deletion ever matters.
// Mutex (not a plain var) because setupTerminalFiles runs on Dispatchers.IO for
// every session — including N parallel restores — and the old non-atomic guard
// let concurrent first-time spawns all pass and double-write the same files.
private val installMutex = Mutex()
private var terminalFilesInstalled = false

suspend fun setupTerminalFiles() {
    if (terminalFilesInstalled) return
    installMutex.withLock {
        if (terminalFilesInstalled) return
        if (sandboxDir().exists().not() || localBinDir().exists().not()) return

        setupAssetFile("termux-x11")

        val internalFiles = listOf("init", "sandbox", "setup", "utils")
        internalFiles.forEach { setupAssetFile(it) }

        // Never let the launcher bundle block terminal startup: worst case the
        // `azterm` alias points at nothing and the user gets a clear error.
        runCatching { installAztermTool() }.onFailure { it.printStackTrace() }
        runCatching { StorageCleaner.ensureGradlePolicyFiles() }.onFailure { it.printStackTrace() }
        runCatching { UrlBridge.installScripts() }.onFailure { it.printStackTrace() }

        terminalFilesInstalled = true
    }
}

/**
 * Installs a bundled script into [localBinDir], rewriting it when the shipped copy changed (app update) so script fixes
 * reach existing installs instead of only fresh ones. Exec bit is set here — the one-time chmod in sandbox.sh predates
 * rewrites and would leave updated scripts non-executable.
 */
fun setupAssetFile(fileName: String) {
    val assetContent = application!!.assets.open("terminal/$fileName.sh").bufferedReader().use { it.readText() }

    with(localBinDir().child(fileName)) {
        parentFile?.mkdir()
        if (!exists() || readText() != assetContent) {
            createFileIfNot()
            writeText(assetContent)
            runCatching { setExecutable(true) }.onFailure { it.printStackTrace() }
        }
    }
}

/**
 * Extracts the bundled azterm launcher (curses TUI + build/backup scripts, built by `.alisu/pack_azterm.py`) into
 * `$HOME/azterm` so the tool ships inside the APK instead of living in the user's project directory. Entry point:
 * `$HOME/azterm/.alisu/tui.py` (alias `azterm`).
 *
 * Marker = CRC32 of the zip asset, so a new app bundle re-extracts while unchanged installs pay nothing. A partial or
 * failed extraction never writes the marker, which makes the next session repair it. Entries are extracted with a
 * canonical-path check so a hostile zip cannot escape the target directory (zip-slip).
 */
private fun installAztermTool() {
    val crc = CRC32()
    application!!.assets.open("terminal/azterm.zip").use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            crc.update(buf, 0, n)
        }
    }
    val marker = crc.value.toString()
    val markerFile = sandboxHomeDir().child(".azterm_crc")
    if (markerFile.exists() && markerFile.readText() == marker) return

    val target = sandboxHomeDir().child("azterm")
    target.deleteRecursively()
    val root = target.canonicalPath + File.separator

    application!!.assets.open("terminal/azterm.zip").use { raw ->
        ZipInputStream(raw).use { zip ->
            generateSequence { zip.nextEntry }
                .forEach { entry ->
                    val out = File(target, entry.name)
                    if (!out.canonicalPath.startsWith(root)) throw IOException("zip-slip blocked: ${entry.name}")
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
        }
    }

    markerFile.parentFile?.mkdirs()
    markerFile.writeText(marker)
    // Force init.sh to re-sync newly bundled skills (e.g. omarchy-*-builder) on next shell start
    runCatching { sandboxHomeDir().child(".cache/.azterm_skills_synced_v4").delete() }
}
