package com.rk.terminal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.FileObserver
import android.widget.Toast
import androidx.core.content.FileProvider
import com.rk.file.sandboxDir
import com.rk.file.sandboxHomeDir
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object OwlPhoneBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var observer: FileObserver? = null

    @Volatile
    private var installedRoot: String? = null

    @Volatile
    var activePicker: ((CompletableDeferred<List<Uri>>) -> Unit)? = null

    fun ensureStarted(context: Context) {
        val rootfs = sandboxDir()
        if (!rootfs.isDirectory) return
        if (installedRoot != rootfs.absolutePath) {
            installedRoot = rootfs.absolutePath
            scope.launch { installScripts(rootfs) }
        }
        if (observer != null) return
        synchronized(this) {
            if (observer != null) return
            val inbox = File(rootfs, "run/user/0/phone").apply { mkdirs() }
            inbox.listFiles()?.forEach { it.delete() }
            @Suppress("DEPRECATION")
            observer =
                object : FileObserver(inbox.absolutePath, CLOSE_WRITE or MOVED_TO) {
                    override fun onEvent(event: Int, path: String?) {
                        if (path == null || !path.endsWith(".req") || '/' in path) return
                        val id = path.removeSuffix(".req")
                        runCatching { File(inbox, "$id.ack").createNewFile() }
                        scope.launch { handleRequest(context.applicationContext, rootfs, inbox, id) }
                    }
                }.also { it.startWatching() }
        }
    }

    private fun installScripts(rootfs: File) {
        val binDir = File(rootfs, "usr/local/bin").apply { mkdirs() }
        val omalauncherFile = File(binDir, "omalauncher")
        val phoneFile = File(binDir, "phone")
        runCatching {
            omalauncherFile.writeText(OMALAUNCHER_SH)
            omalauncherFile.setExecutable(true, false)
            phoneFile.writeText("#!/bin/sh\nexec /usr/local/bin/omalauncher \"$@\"\n")
            phoneFile.setExecutable(true, false)
        }
    }

    private suspend fun handleRequest(context: Context, rootfs: File, inbox: File, id: String) {
        val reqFile = File(inbox, "$id.req")
        val raw = runCatching { reqFile.readText() }.getOrNull().also { runCatching { reqFile.delete() } } ?: return
        val args = raw.removeSuffix("\u0000").split('\u0000')
        val cmd = args.firstOrNull().orEmpty()

        val replyText =
            try {
                when (cmd) {
                    "version" -> {
                        val json =
                            Json.write(
                                Obj(
                                    mapOf(
                                        "version" to Str("1.0"),
                                        "versionCode" to Num(1.0),
                                        "commands" to Lst(listOf("location", "calendar", "battery", "steps", "share", "version", "notify", "pick", "screen").map(::Str)),
                                    ),
                                ),
                            ) ?: "{}"
                        "ok\n$json"
                    }
                    "battery" -> "ok\n${Json.write(readBatteryValue(context)) ?: "{}"}"
                    "location" -> "ok\n${Json.write(readLocationValue(context)) ?: "{}"}"
                    "calendar" -> "ok\n${Json.write(readCalendarValue(context)) ?: "{}"}"
                    "notify" -> {
                        val title = args.getOrNull(1).orEmpty()
                        val text = args.getOrNull(2).orEmpty()
                        val msg = if (text.isNotBlank()) "$title: $text" else title
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                        "ok"
                    }
                    "share" -> {
                        val paths = args.drop(1).filter { it.isNotBlank() }
                        val firstPath = paths.firstOrNull()
                        if (firstPath != null) {
                            val hostFile = resolveGuestPath(rootfs, firstPath)
                            if (hostFile.isFile) {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", hostFile)
                                val mime = context.contentResolver.getType(uri) ?: "*/*"
                                val intent =
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = mime
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                withContext(Dispatchers.Main) {
                                    runCatching {
                                        context.startActivity(Intent.createChooser(intent, "Compartilhar").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                                "ok"
                            } else {
                                "error: file not found: $firstPath"
                            }
                        } else {
                            "usage: omalauncher share <file>"
                        }
                    }
                    "pick" -> {
                        val picker = activePicker
                        if (picker == null) {
                            "error: no active screen to open picker"
                        } else {
                            val deferred = CompletableDeferred<List<Uri>>()
                            withContext(Dispatchers.Main) { picker(deferred) }
                            val uris = withTimeoutOrNull(120_000L) { deferred.await() }.orEmpty()
                            if (uris.isEmpty()) {
                                "ok\n[]"
                            } else {
                                val guestDestArg = args.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "/home/Downloads"
                                val hostDestDir = resolveGuestPath(rootfs, guestDestArg).apply { mkdirs() }
                                val guestPaths =
                                    uris.mapIndexedNotNull { idx, uri ->
                                        runCatching {
                                            val mime = context.contentResolver.getType(uri).orEmpty()
                                            val ext =
                                                when {
                                                    mime.contains("png") -> "png"
                                                    mime.contains("webp") -> "webp"
                                                    mime.contains("gif") -> "gif"
                                                    mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
                                                    else -> "bin"
                                                }
                                            val name = "picked_${System.currentTimeMillis()}_$idx.$ext"
                                            val outFile = File(hostDestDir, name)
                                            context.contentResolver.openInputStream(uri)?.use { inp ->
                                                outFile.outputStream().use { out -> inp.copyTo(out) }
                                            }
                                            val guestBase = guestDestArg.trimEnd('/')
                                            "$guestBase/$name"
                                        }.getOrNull()
                                    }
                                "ok\n${Json.write(Lst(guestPaths.map(::Str))) ?: "[]"}"
                            }
                        }
                    }
                    "screen" -> {
                        val sub = args.getOrNull(1).orEmpty()
                        if (sub == "open") {
                            val target = args.getOrNull(2).orEmpty()
                            if (target.startsWith("http://") || target.startsWith("https://")) {
                                withContext(Dispatchers.Main) {
                                    WorkspaceState.currentWebUrl = target
                                    WorkspaceState.currentMode = WorkspaceMode.WEB
                                }
                                "ok"
                            } else {
                                "error: unsupported screen open target"
                            }
                        } else {
                            "ok\n{}"
                        }
                    }
                    else -> "error: unsupported command '$cmd'"
                }
            } catch (t: Throwable) {
                "error: ${t.message ?: "failed"}"
            }

        val doneFile = File(inbox, "$id.done")
        val tmpFile = File(inbox, "$id.done.tmp")
        runCatching {
            tmpFile.writeText("$replyText\n")
            tmpFile.renameTo(doneFile)
        }
    }

    private fun resolveGuestPath(rootfs: File, guestPath: String): File {
        val clean = guestPath.trim()
        return when {
            clean == "/home" -> sandboxHomeDir()
            clean.startsWith("/home/") -> File(sandboxHomeDir(), clean.removePrefix("/home/"))
            clean.startsWith("~/") -> File(sandboxHomeDir(), clean.removePrefix("~/"))
            clean.startsWith("/sdcard/") || clean.startsWith("/storage/") -> File(clean)
            else -> File(rootfs, clean.trimStart('/'))
        }
    }

    private const val OMALAUNCHER_SH = """#!/bin/bash
set -u
inbox=${'$'}{OMALAUNCHER_INBOX:-/run/user/0/phone}
if [ ! -d "${'$'}inbox" ]; then
  echo "omalauncher: the launcher isn't listening; is it running?" >&2
  exit 4
fi
id="${'$'}{EPOCHREALTIME/./}-${'$'}${'$'}"
printf '%s\0' "${'$'}@" >"${'$'}inbox/${'$'}id.req"
acked=
ms=0
while :; do
  if [ -f "${'$'}inbox/${'$'}id.done" ]; then
    reply=
    IFS= read -r -d '' reply <"${'$'}inbox/${'$'}id.done"
    reply=${'$'}{reply%${'$'}'\n'}
    rm -f "${'$'}inbox/${'$'}id.done" "${'$'}inbox/${'$'}id.ack"
    case ${'$'}{reply%%${'$'}'\n'*} in
      ok)
        [ "${'$'}reply" = ok ] || printf '%s\n' "${'$'}{reply#*${'$'}'\n'}"
        exit 0
        ;;
      usage:*) code=2 ;;
      denied:*) code=3 ;;
      *) code=1 ;;
    esac
    echo "omalauncher: ${'$'}{reply#*: }" >&2
    exit ${'$'}code
  fi
  [ -n "${'$'}acked" ] || [ ! -f "${'$'}inbox/${'$'}id.ack" ] || acked=${'$'}ms
  if [ -z "${'$'}acked" ] && ((ms >= 5000)); then
    rm -f "${'$'}inbox/${'$'}id.req"
    echo "omalauncher: the launcher didn't take the request; is it running?" >&2
    exit 4
  fi
  if [ -n "${'$'}acked" ] && ((ms - acked >= 120000)); then
    rm -f "${'$'}inbox/${'$'}id.ack"
    echo "omalauncher: the launcher took the request but didn't answer in 2 minutes" >&2
    exit 4
  fi
  sleep 0.05
  ((ms += 50))
done
"""
}
