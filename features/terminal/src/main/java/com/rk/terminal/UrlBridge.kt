package com.rk.terminal

import com.rk.activities.terminal.Terminal
import com.rk.file.child
import com.rk.file.sandboxDir
import com.rk.file.sandboxHomeDir
import com.rk.utils.application
import com.rk.utils.openUrl
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * Authenticated localhost bridge so Linux tools inside proot (xdg-open / $BROWSER)
 * can open full OAuth/web URLs directly in the Android browser.
 */
object UrlBridge {
    @Volatile
    var port: Int = 0
        private set

    val token: String by lazy {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        bytes.joinToString("") { "%02x".format(it) }
    }

    @Volatile
    private var started = false

    @Volatile
    private var serverSocket: ServerSocket? = null

    private val lock = Any()

    fun ensureStarted() {
        if (started && port > 0 && serverSocket?.isClosed == false) return
        synchronized(lock) {
            if (started && port > 0 && serverSocket?.isClosed == false) return
            runCatching {
                val ipv4Loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
                val server = ServerSocket(0, 16, ipv4Loopback)
                serverSocket = server
                port = server.localPort
                started = true
                android.util.Log.i("UrlBridge", "Listening on 127.0.0.1:$port")
                thread(isDaemon = true, name = "armacy-url-bridge") {
                    while (!server.isClosed) {
                        runCatching {
                            server.accept().use { sock ->
                                sock.soTimeout = 2000
                                val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine() ?: return@use
                                val idx = line.indexOf(' ')
                                if (idx <= 0) return@use
                                val tok = line.substring(0, idx)
                                val url = line.substring(idx + 1).trim()
                                if (tok != token) {
                                    android.util.Log.w("UrlBridge", "Rejected request with invalid token")
                                    return@use
                                }
                                if (url.startsWith("NOTIFY:")) {
                                    val payload = url.removePrefix("NOTIFY:").split("|", limit = 3)
                                    val level =
                                        when (payload.getOrNull(0)?.lowercase()) {
                                            "critical", "error" -> NotificationLevel.ERROR
                                            "low", "warn", "warning" -> NotificationLevel.WARN
                                            "success", "ok" -> NotificationLevel.SUCCESS
                                            else -> NotificationLevel.INFO
                                        }
                                    val title = payload.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "Linux"
                                    val detail = payload.getOrNull(2).orEmpty()
                                    val act = Terminal.instance
                                    if (act != null) {
                                        act.runOnUiThread { AppNotificationCenter.push(title, detail, level) }
                                    } else {
                                        AppNotificationCenter.push(title, detail, level)
                                    }
                                    return@use
                                }
                                if (!url.startsWith("https://") && !url.startsWith("http://")) return@use
                                android.util.Log.i("UrlBridge", "Opening URL: ${url.take(80)}")
                                val act = Terminal.instance
                                if (act != null) {
                                    act.runOnUiThread { act.openUrl(url) }
                                } else {
                                    application?.openUrl(url)
                                }
                            }
                        }.onFailure { err ->
                            if (!server.isClosed) {
                                android.util.Log.w("UrlBridge", "Accept/read error: ${err.message}")
                            }
                        }
                    }
                }
            }.onFailure { err ->
                android.util.Log.e("UrlBridge", "Failed to start UrlBridge", err)
            }
        }
    }

    fun installScripts() {
        val script =
            """
            #!/bin/sh
            if [ "${'$'}1" = "--" ]; then shift; fi
            URL="${'$'}1"
            [ -z "${'$'}URL" ] && exit 1
            if [ -n "${'$'}ARMACY_OPEN_PORT" ] && [ -n "${'$'}ARMACY_OPEN_TOKEN" ]; then
              if command -v python3 >/dev/null 2>&1; then
                python3 -c 'import os,socket,sys; s=socket.create_connection(("127.0.0.1",int(os.environ["ARMACY_OPEN_PORT"])),2); s.sendall((os.environ["ARMACY_OPEN_TOKEN"]+" "+sys.argv[1]+"\n").encode()); s.close()' "${'$'}URL" 2>/dev/null && exit 0
              fi
              if command -v bash >/dev/null 2>&1; then
                bash -c 'exec 3<>"/dev/tcp/127.0.0.1/${'$'}ARMACY_OPEN_PORT" 2>/dev/null && printf "%s %s\n" "${'$'}ARMACY_OPEN_TOKEN" "${'$'}1" >&3 && exec 3>&-' _ "${'$'}URL" && exit 0
              fi
            fi
            exit 1
            """.trimIndent() + "\n"

        val targets =
            listOf(
                sandboxDir().child("usr/local/bin/xdg-open"),
                sandboxDir().child("usr/local/bin/sensible-browser"),
                sandboxDir().child("usr/local/bin/x-www-browser"),
                sandboxHomeDir().child(".local/bin/xdg-open"),
            )
        targets.forEach { file ->
            writeScript(file, script)
        }

        val notifyScript =
            """
            #!/bin/sh
            URGENCY="normal"
            TITLE=""
            BODY=""
            while [ "${'$'}#" -gt 0 ]; do
              case "${'$'}1" in
                -u|--urgency) URGENCY="${'$'}2"; shift 2 ;;
                -u=*|--urgency=*) URGENCY="${'$'}{1#*=}"; shift ;;
                -t|--expire-time|-i|--icon|-c|--category|-a|--app-name) shift 2 ;;
                -t=*|--expire-time=*|-i=*|--icon=*|-c=*|--category=*|-a=*|--app-name=*) shift ;;
                --) shift; break ;;
                -*) shift ;;
                *)
                  if [ -z "${'$'}TITLE" ]; then TITLE="${'$'}1"
                  elif [ -z "${'$'}BODY" ]; then BODY="${'$'}1"
                  else BODY="${'$'}BODY ${'$'}1"; fi
                  shift ;;
              esac
            done
            [ -z "${'$'}TITLE" ] && exit 1
            PAYLOAD="NOTIFY:${'$'}URGENCY|${'$'}TITLE|${'$'}BODY"
            if [ -n "${'$'}ARMACY_OPEN_PORT" ] && [ -n "${'$'}ARMACY_OPEN_TOKEN" ]; then
              if command -v python3 >/dev/null 2>&1; then
                python3 -c 'import os,socket,sys; s=socket.create_connection(("127.0.0.1",int(os.environ["ARMACY_OPEN_PORT"])),2); s.sendall((os.environ["ARMACY_OPEN_TOKEN"]+" "+sys.argv[1]+"\n").encode()); s.close()' "${'$'}PAYLOAD" 2>/dev/null && exit 0
              fi
              if command -v bash >/dev/null 2>&1; then
                bash -c 'exec 3<>"/dev/tcp/127.0.0.1/${'$'}ARMACY_OPEN_PORT" 2>/dev/null && printf "%s %s\n" "${'$'}ARMACY_OPEN_TOKEN" "${'$'}1" >&3 && exec 3>&-' _ "${'$'}PAYLOAD" && exit 0
              fi
            fi
            exit 0
            """.trimIndent() + "\n"

        listOf(
            sandboxDir().child("usr/local/bin/notify-send"),
            sandboxHomeDir().child(".local/bin/notify-send"),
        ).forEach { file ->
            writeScript(file, notifyScript)
        }
    }

    private fun writeScript(file: File, content: String) {
        runCatching {
            file.parentFile?.mkdirs()
            if (!file.exists() || file.readText() != content) {
                file.writeText(content)
            }
            file.setExecutable(true, false)
        }
    }
}
