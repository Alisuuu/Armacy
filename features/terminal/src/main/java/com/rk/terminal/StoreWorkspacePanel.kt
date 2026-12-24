package com.rk.terminal

import android.graphics.BitmapFactory
import android.widget.Toast
import com.rk.file.sandboxHomeDir
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.activities.terminal.Terminal
import com.rk.exec.ShellUtils
import com.rk.file.sandboxDir
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class StoreAppItem(
    val pkg: String,
    val name: String,
    val category: String,
    val desc: String,
    val launchCmd: String,
    val installed: Boolean = false,
)

data class FlatpakAppItem(
    val appId: String,
    val name: String,
    val category: String,
    val summary: String,
    val iconUrl: String = "https://dl.flathub.org/media/icons/128x128/$appId.png",
)

data class StoreUpdateEntry(
    val source: String, // "apt" | "flatpak" | "widget" | "owl"
    val id: String,
    val name: String,
    val currentVer: String,
    val newVer: String,
)

object FlatpakManager {
    @Volatile
    private var cachedFeed: List<FlatpakAppItem>? = null

    private fun appImagesBaseDir(): File = File(sandboxHomeDir(), ".local/share/armacy-appimages")
    private fun flatpakAppsDir(): File = File(sandboxHomeDir(), ".local/share/flatpak/app")

    suspend fun isFlatpakInstalled(): Boolean {
        val res = ShellUtils.runUbuntu("/bin/bash", "-c", "command -v flatpak >/dev/null 2>&1", timeoutSeconds = 10)
        return res.exitCode == 0 || appImagesBaseDir().isDirectory
    }

    fun buildSetupFlatpakScript(): String =
        """
        set -e
        if ! command -v flatpak >/dev/null 2>&1 || ! command -v ostree >/dev/null 2>&1; then
            echo "=== Instalando Flatpak + OSTree ==="
            DEBIAN_FRONTEND=noninteractive apt-get update -qq
            DEBIAN_FRONTEND=noninteractive apt-get install -y -qq flatpak ostree ca-certificates python3
        fi
        flatpak remote-add --user --if-not-exists flathub https://dl.flathub.org/repo/flathub.flatpakrepo
        cat << 'EOF' > /usr/local/bin/flatpak-proot-run
        #!/usr/bin/env python3
        import configparser, os, sys

        if len(sys.argv) < 2:
            print("Uso: flatpak-proot-run <app_id> [args...]", file=sys.stderr)
            sys.exit(1)

        app_id = sys.argv[1]
        extra_args = sys.argv[2:]
        home = os.path.expanduser("~")
        fp_base = os.path.join(home, ".local", "share", "flatpak")
        app_active = os.path.join(fp_base, "app", app_id, "current", "active")
        meta_path = os.path.join(app_active, "metadata")
        if not os.path.isfile(meta_path):
            print(f"Flatpak nao instalado: {app_id}", file=sys.stderr)
            sys.exit(1)

        cp = configparser.ConfigParser(interpolation=None)
        cp.read(meta_path)
        runtime_ref = cp.get("Application", "runtime", fallback="").strip()
        cmd_name = cp.get("Application", "command", fallback=app_id.split(".")[-1]).strip()
        app_files = os.path.join(app_active, "files")

        rt_files = ""
        gl_files = ""
        if runtime_ref:
            rt_parts = runtime_ref.split("/")
            rt_id = rt_parts[0]
            rt_arch = rt_parts[1] if len(rt_parts) > 1 else "aarch64"
            rt_branch = rt_parts[2] if len(rt_parts) > 2 else "stable"
            cand = os.path.join(fp_base, "runtime", rt_id, rt_arch, rt_branch, "active", "files")
            if os.path.isdir(cand):
                rt_files = cand
            for gl_cand in (
                os.path.join(fp_base, "runtime", "org.freedesktop.Platform.GL.default", rt_arch, rt_branch, "active", "files"),
                os.path.join(fp_base, "runtime", "org.freedesktop.Platform.GL.default", rt_arch, f"{rt_branch}-extra", "active", "files"),
            ):
                if os.path.isdir(gl_cand):
                    gl_files = gl_cand
                    break
            if not gl_files:
                gl_arch_dir = os.path.join(fp_base, "runtime", "org.freedesktop.Platform.GL.default", rt_arch)
                if os.path.isdir(gl_arch_dir):
                    for br in sorted(os.listdir(gl_arch_dir), reverse=True):
                        cand_gl = os.path.join(gl_arch_dir, br, "active", "files")
                        if os.path.isdir(cand_gl):
                            gl_files = cand_gl
                            break

        try:
            if os.path.islink("/app") or not os.path.exists("/app"):
                if os.path.islink("/app"):
                    os.unlink("/app")
                os.symlink(app_files, "/app")
        except OSError:
            pass

        lib_dirs = [
            os.path.join(app_files, "lib"),
            os.path.join(app_files, "lib", "aarch64-linux-gnu"),
        ]
        if gl_files:
            lib_dirs += [
                os.path.join(gl_files, "lib"),
                os.path.join(gl_files, "lib", "aarch64-linux-gnu"),
            ]
        if rt_files:
            lib_dirs += [
                os.path.join(rt_files, "lib"),
                os.path.join(rt_files, "lib", "aarch64-linux-gnu"),
                os.path.join(rt_files, "lib", "GL", "default", "lib"),
            ]
        lib_dirs = [d for d in lib_dirs if os.path.isdir(d)]

        bin_dirs = [os.path.join(app_files, "bin")]
        if rt_files:
            bin_dirs.append(os.path.join(rt_files, "bin"))

        env = os.environ.copy()
        env["PATH"] = ":".join(bin_dirs + [env.get("PATH", "/usr/bin:/bin")])
        env["LD_LIBRARY_PATH"] = ":".join(lib_dirs + ([env["LD_LIBRARY_PATH"]] if env.get("LD_LIBRARY_PATH") else []))
        share_dirs = [os.path.join(app_files, "share")]
        if rt_files:
            share_dirs.append(os.path.join(rt_files, "share"))
        env["XDG_DATA_DIRS"] = ":".join(share_dirs + ["/usr/local/share", "/usr/share"])

        schema_dirs = [os.path.join(d, "glib-2.0", "schemas") for d in share_dirs + ["/usr/share"] if os.path.isdir(os.path.join(d, "glib-2.0", "schemas"))]
        if schema_dirs:
            env["GSETTINGS_SCHEMA_DIR"] = ":".join(schema_dirs)
        if not env.get("DBUS_SESSION_BUS_ADDRESS"):
            env.setdefault("GSETTINGS_BACKEND", "memory")

        gi_dirs = []
        for base in [app_files, rt_files]:
            if not base:
                continue
            for sub in ("lib/girepository-1.0", "lib/aarch64-linux-gnu/girepository-1.0"):
                p = os.path.join(base, sub)
                if os.path.isdir(p):
                    gi_dirs.append(p)
        if gi_dirs:
            env["GI_TYPELIB_PATH"] = ":".join(gi_dirs)

        if gl_files or rt_files:
            dri_cands = []
            if gl_files:
                dri_cands += [
                    os.path.join(gl_files, "lib", "dri"),
                    os.path.join(gl_files, "lib", "aarch64-linux-gnu", "dri"),
                ]
            if rt_files:
                dri_cands += [
                    os.path.join(rt_files, "lib", "GL", "default", "lib", "dri"),
                    os.path.join(rt_files, "lib", "aarch64-linux-gnu", "GL", "default", "lib", "dri"),
                ]
            for dri in dri_cands:
                if os.path.isdir(dri):
                    env["LIBGL_DRIVERS_PATH"] = dri
                    break
            import glob
            if rt_files:
                loaders = glob.glob(os.path.join(rt_files, "lib", "**", "gdk-pixbuf-2.0", "*", "loaders"), recursive=True)
                if loaders:
                    env["GDK_PIXBUF_MODULEDIR"] = loaders[0]
                if os.path.isdir(os.path.join(rt_files, "etc", "fonts")):
                    env.setdefault("FONTCONFIG_PATH", os.path.join(rt_files, "etc", "fonts"))
            for base_gl in [gl_files, rt_files]:
                if not base_gl:
                    continue
                lvp = glob.glob(os.path.join(base_gl, "**", "lvp_icd*.json"), recursive=True)
                if lvp:
                    env["VK_ICD_FILENAMES"] = lvp[0]
                    break
            egl_dirs = []
            for base_gl in [gl_files, rt_files]:
                if not base_gl:
                    continue
                egl_dirs.extend(glob.glob(os.path.join(base_gl, "**", "egl_vendor.d"), recursive=True))
            if egl_dirs:
                env["__EGL_VENDOR_LIBRARY_DIRS"] = ":".join(egl_dirs)
        env.setdefault("EGL_PLATFORM", "x11")
        env.setdefault("GDK_BACKEND", "x11")
        env.setdefault("XDG_SESSION_TYPE", "x11")
        env.setdefault("GALLIUM_DRIVER", "llvmpipe")

        env["XDG_CONFIG_HOME"] = os.path.join(home, ".var", "app", app_id, "config")
        env["XDG_DATA_HOME"] = os.path.join(home, ".var", "app", app_id, "data")
        env["XDG_CACHE_HOME"] = os.path.join(home, ".var", "app", app_id, "cache")
        for d in (env["XDG_CONFIG_HOME"], env["XDG_DATA_HOME"], env["XDG_CACHE_HOME"]):
            os.makedirs(d, exist_ok=True)
        env.setdefault("LIBGL_ALWAYS_SOFTWARE", "1")
        env.setdefault("MESA_GL_VERSION_OVERRIDE", "3.3")
        env.setdefault("QV4_FORCE_INTERPRETER", "1")
        env.setdefault("QTWEBENGINE_DISABLE_SANDBOX", "1")
        env.setdefault("QT_QUICK_BACKEND", "software")
        env.setdefault("QT_XCB_GL_INTEGRATION", "none")

        target_bin = cmd_name if os.path.isabs(cmd_name) else os.path.join(app_files, "bin", cmd_name)
        if not os.path.exists(target_bin) and rt_files:
            alt = os.path.join(rt_files, "bin", cmd_name)
            if os.path.exists(alt):
                target_bin = alt

        is_elf = False
        try:
            with open(target_bin, "rb") as fh:
                is_elf = fh.read(4) == b"\x7fELF"
        except OSError:
            pass

        ld_so = os.path.join(rt_files, "lib", "ld-linux-aarch64.so.1") if rt_files else ""
        if is_elf and ld_so and os.path.exists(ld_so) and lib_dirs:
            os.execvpe(ld_so, [ld_so, "--library-path", ":".join(lib_dirs), target_bin] + extra_args, env)
        else:
            os.execvpe(target_bin, [target_bin] + extra_args, env)
        EOF
        chmod +x /usr/local/bin/flatpak-proot-run
        cat << 'EOF' > /usr/local/bin/flatpak
        #!/bin/sh
        if [ "${'$'}{1:-}" = "run" ] && [ -n "${'$'}{2:-}" ]; then
            shift
            APP_ID=""
            for a in "${'$'}@"; do
                case "${'$'}a" in
                    -*) ;;
                    *)
                        if [ -z "${'$'}APP_ID" ]; then
                            APP_ID="${'$'}a"
                        fi
                        ;;
                esac
            done
            if [ -n "${'$'}APP_ID" ] && [ -x /usr/local/bin/flatpak-proot-run ]; then
                exec /usr/local/bin/flatpak-proot-run "${'$'}APP_ID"
            fi
        fi
        exec /usr/bin/flatpak "${'$'}@"
        EOF
        chmod +x /usr/local/bin/flatpak
        """.trimIndent()

    suspend fun listInstalledApps(): List<FlatpakAppItem> {
        val result = mutableListOf<FlatpakAppItem>()
        val fpDir = flatpakAppsDir()
        if (fpDir.isDirectory) {
            fpDir.listFiles { f -> f.isDirectory && File(f, "current/active/metadata").exists() }?.forEach { dir ->
                val appId = dir.name
                result +=
                    FlatpakAppItem(
                        appId = appId,
                        name = appId.substringAfterLast('.'),
                        category = "flatpak",
                        summary = "Flatpak ($appId)",
                    )
            }
        }
        val base = appImagesBaseDir()
        if (base.isDirectory) {
            base.listFiles { f -> f.isDirectory && File(f, "squashfs-root/AppRun").exists() }?.forEach { dir ->
                val slug = dir.name
                val nameFile = File(dir, ".name")
                val name = if (nameFile.isFile) nameFile.readText().trim().ifBlank { slug } else slug
                result += FlatpakAppItem(appId = slug, name = name, category = "appimage", summary = "AppImage ARM64")
            }
        }
        return result.sortedBy { it.name.lowercase() }
    }

    fun searchFlathub(query: String, limit: Int = 35): Result<List<FlatpakAppItem>> = runCatching {
        val q = query.trim()
        val items =
            if (q.isBlank()) {
                val url = URL("https://flathub.org/api/v2/collection/popular?page=1&per_page=$limit")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Armacy/1.0")
                }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) error("Flathub HTTP $code")
                JSONObject(text).optJSONArray("hits") ?: org.json.JSONArray()
            } else {
                val url = URL("https://flathub.org/api/v2/search")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "Armacy/1.0")
                }
                val body = JSONObject().put("query", q).put("hits_per_page", limit).toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) error("Flathub HTTP $code")
                JSONObject(text).optJSONArray("hits") ?: org.json.JSONArray()
            }
        buildList {
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val appId = obj.optString("app_id").trim()
                val name = obj.optString("name").trim()
                if (appId.isBlank() || name.isBlank()) continue
                val desc = obj.optString("summary", appId).trim().ifBlank { appId }
                val iconUrl =
                    obj.optString("icon").trim().ifBlank {
                        "https://dl.flathub.org/media/icons/128x128/$appId.png"
                    }
                val cats = obj.optJSONArray("categories")
                val cat = if (cats != null && cats.length() > 0) cats.optString(0).lowercase() else "flathub"
                add(
                    FlatpakAppItem(
                        appId = appId,
                        name = name,
                        category = cat,
                        summary = desc,
                        iconUrl = iconUrl,
                    ),
                )
            }
        }
    }

    fun resolveArm64AppImageUrl(githubRepo: String): String? = runCatching {
        val cleanRepo = githubRepo.trim().removePrefix("https://github.com/").trim('/')
        val endpoints =
            listOf(
                "https://api.github.com/repos/$cleanRepo/releases/latest",
                "https://api.github.com/repos/$cleanRepo/releases?per_page=3",
            )
        for (ep in endpoints) {
            val url = URL(ep)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Armacy/1.0")
            }
            if (conn.responseCode !in 200..299) continue
            val raw = conn.inputStream.bufferedReader().use { it.readText() }.trim()
            val releases =
                if (raw.startsWith("[")) org.json.JSONArray(raw)
                else org.json.JSONArray().put(JSONObject(raw))
            for (r in 0 until releases.length()) {
                val assets = releases.optJSONObject(r)?.optJSONArray("assets") ?: continue
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    if (name.endsWith(".appimage") && (name.contains("aarch64") || name.contains("arm64"))) {
                        return@runCatching asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                    }
                }
            }
        }
        null
    }.getOrNull()

    fun buildLaunchX11Command(appId: String, displayNum: Int = 1): String {
        val slug = appId.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        val fpMeta = File(flatpakAppsDir(), "$appId/current/active/metadata")
        val env =
            "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; " +
                "export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy ALSOFT_DRIVERS=null SDL_VIDEODRIVER=x11 " +
                "LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3 ELECTRON_DISABLE_SANDBOX=1 QTWEBENGINE_DISABLE_SANDBOX=1 " +
                "QV4_FORCE_INTERPRETER=1 QT_QUICK_BACKEND=software QT_XCB_GL_INTEGRATION=none NO_AT_BRIDGE=1 GTK_A11Y=none; " +
                "i=0; while [ ! -S /tmp/.X11-unix/X$displayNum ] && [ \$i -lt 30 ]; do sleep 0.15; i=\$((i+1)); done; "
        return if (fpMeta.isFile) {
            env + "DISPLAY=:$displayNum nohup /usr/local/bin/flatpak-proot-run \"$appId\" >/tmp/flatpak-${slug}.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-$displayNum.pid"
        } else {
            val root = "\$HOME/.local/share/armacy-appimages/$slug/squashfs-root"
            val appRun = "$root/AppRun"
            env + "EXTRA=''; [ -e \"$root/chrome-sandbox\" ] && EXTRA='--no-sandbox'; " +
                "DISPLAY=:$displayNum nohup \"$appRun\" \$EXTRA >/tmp/appimage-${slug}.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-$displayNum.pid"
        }
    }
}

private val storeIconCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun StoreRemoteIcon(
    url: String,
    fallbackGlyph: String,
    accent: Color,
    sizeDp: Int = 46,
) {
    var bmp by remember(url) { mutableStateOf(storeIconCache[url]) }
    LaunchedEffect(url) {
        if (bmp == null && url.isNotBlank()) {
            val loaded =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 6_000
                            readTimeout = 8_000
                            setRequestProperty("User-Agent", "Armacy/1.0")
                        }
                        conn.inputStream.use { stream ->
                            BitmapFactory.decodeStream(stream)?.asImageBitmap()
                        }
                    }.getOrNull()
                }
            if (loaded != null) {
                storeIconCache[url] = loaded
                bmp = loaded
            }
        }
    }
    Surface(
        shape = OmarchyTokens.TagShape,
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier.width(sizeDp.dp).height(sizeDp.dp),
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp!!,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(5.dp),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = fallbackGlyph,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
            }
        }
    }
}

private object StoreCache {
    var selectedSection by mutableIntStateOf(0)
    var aptLoadedOnce by mutableStateOf(false)
    val aptPackages = mutableStateListOf<StoreAppItem>()

    var flatpakReady by mutableStateOf(false)
    var flatpakLoadedOnce by mutableStateOf(false)
    val installedFlatpakIds = mutableStateListOf<String>()
    val installedFlatpakItems = mutableStateListOf<FlatpakAppItem>()
    val flathubApps = mutableStateListOf<FlatpakAppItem>()

    val storeWidgets = mutableStateListOf<StoreWidgetEntry>()
    val storeOwlApps = mutableStateListOf<StoreWidgetEntry>()

    val updatesList = mutableStateListOf<StoreUpdateEntry>()
    var updatesCheckedOnce by mutableStateOf(false)
}

private val localAptIconCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun AptPackageIcon(pkg: String, desc: String, installed: Boolean) {
    var localBmp by remember(pkg) { mutableStateOf(localAptIconCache[pkg]) }
    LaunchedEffect(pkg) {
        if (localBmp == null) {
            val loaded =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val sb = sandboxDir()
                        val candidates =
                            listOf(
                                File(sb, "usr/share/pixmaps/$pkg.png"),
                                File(sb, "usr/share/icons/hicolor/128x128/apps/$pkg.png"),
                                File(sb, "usr/share/icons/hicolor/64x64/apps/$pkg.png"),
                                File(sb, "usr/share/icons/hicolor/48x48/apps/$pkg.png"),
                            )
                        val found = candidates.firstOrNull { it.isFile }
                        found?.inputStream()?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
                    }.getOrNull()
                }
            if (loaded != null) {
                localAptIconCache[pkg] = loaded
                localBmp = loaded
            }
        }
    }
    val lower = "${pkg.lowercase()} ${desc.lowercase()}"
    val (glyph, accent) =
        when {
            installed && localBmp == null -> "✓" to OmarchyTokens.Green
            pkg.contains("love") || pkg.contains("game") -> "♥" to OmarchyTokens.Red
            pkg.startsWith("lib") -> "▤" to OmarchyTokens.Blue
            lower.contains("python") || lower.contains("lua") || lower.contains("node") || lower.contains("rust") || lower.contains("git") -> "{ }" to OmarchyTokens.Mauve
            lower.contains("edit") || lower.contains("vim") || lower.contains("nano") -> "✎" to OmarchyTokens.Green
            lower.contains("audio") || lower.contains("video") || lower.contains("media") || lower.contains("ffmpeg") -> "♪" to OmarchyTokens.Cyan
            lower.contains("http") || lower.contains("web") || lower.contains("net") || lower.contains("ssh") || lower.contains("curl") -> "◎" to OmarchyTokens.Yellow
            lower.contains("font") -> "Aa" to OmarchyTokens.Blue
            else -> ">_" to OmarchyTokens.Cyan
        }
    Surface(
        shape = OmarchyTokens.TagShape,
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.width(42.dp).height(42.dp),
    ) {
        if (localBmp != null) {
            Image(
                bitmap = localBmp!!,
                contentDescription = pkg,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = glyph,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
            }
        }
    }
}

@Composable
fun StoreWorkspacePanel(
    scope: CoroutineScope,
    terminalActivity: Terminal? = null,
    onRunInTerminal: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // 0 = APT, 1 = Flatpak, 2 = Widgets, 3 = OWL Apps, 4 = Updates
    var storeSection by remember { StoreCache::selectedSection }
    var searchQuery by remember { mutableStateOf("") }

    // APT state (cacheado em StoreCache para carregar sob demanda sem recarregar ao trocar de aba)
    var aptFilter by remember { mutableStateOf("all") }
    var isSearchingApt by remember { mutableStateOf(false) }
    var installingAptPkg by remember { mutableStateOf<String?>(null) }
    var aptLoadedOnce by remember { StoreCache::aptLoadedOnce }
    val aptPackages = StoreCache.aptPackages

    // Flatpak state (cacheado em StoreCache)
    var flatpakReady by remember { StoreCache::flatpakReady }
    var flatpakFilter by remember { mutableStateOf("all") }
    var isLoadingFlatpak by remember { mutableStateOf(false) }
    var busyFlatpakId by remember { mutableStateOf<String?>(null) }
    var flatpakStatusMsg by remember { mutableStateOf<String?>(null) }
    var flatpakLoadedOnce by remember { StoreCache::flatpakLoadedOnce }
    val installedFlatpakIds = StoreCache.installedFlatpakIds
    val installedFlatpakItems = StoreCache.installedFlatpakItems
    val flathubApps = StoreCache.flathubApps

    // Widgets & OWL Apps state (cacheado em StoreCache)
    val storeWidgets = StoreCache.storeWidgets
    val storeOwlApps = StoreCache.storeOwlApps
    var isLoadingWidgets by remember { mutableStateOf(false) }
    var widgetStoreError by remember { mutableStateOf<String?>(null) }
    var selectedWidgetCategory by remember { mutableStateOf("all") }
    var busyWidgetId by remember { mutableStateOf<String?>(null) }
    var widgetInstallNonce by remember { mutableIntStateOf(0) }
    var previewModalWidget by remember { mutableStateOf<StoreWidgetEntry?>(null) }

    // Updates state (cacheado em StoreCache)
    val updatesList = StoreCache.updatesList
    var isCheckingUpdates by remember { mutableStateOf(false) }
    var updatesFilter by remember { mutableStateOf("all") }
    var updatesCheckedOnce by remember { StoreCache::updatesCheckedOnce }
    var busyUpdateId by remember { mutableStateOf<String?>(null) }

    fun loadAptPackages(query: String = "", forceUpdate: Boolean = false) {
        if (isSearchingApt) return
        isSearchingApt = true
        scope.launch(Dispatchers.IO) {
            val safeQ = query.trim().replace(Regex("""[^a-zA-Z0-9._+-]"""), "")
            val installedRes =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "dpkg-query -W -f='\${Package}\n' 2>/dev/null",
                    timeoutSeconds = 10,
                )
            val installedSet = installedRes.output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()

            val searchPattern =
                if (safeQ.isNotEmpty()) safeQ
                else "gimp|vlc|geany|mousepad|thunar|synaptic|audacity|inkscape|neovim|tmux|htop|ffmpeg|git|python3|curl|nodejs|blender|obs-studio|libreoffice|filezilla|transmission|keepassxc|featherpad|qterminal|lxterminal|mpv|imagemagick"
            val updatePrefix = if (forceUpdate) "apt-get update -qq 2>/dev/null; " else ""
            val cmd =
                "${updatePrefix}" +
                    "HAS_MOZ=0; [ -f /etc/apt/sources.list.d/mozilla.list ] && HAS_MOZ=1; echo \"__MOZ__=\$HAS_MOZ\"; " +
                    "OUT=\$(apt-cache search --names-only '$searchPattern' 2>/dev/null | head -n 160); " +
                    "if [ -z \"\$OUT\" ]; then OUT=\$(apt-cache search '$searchPattern' 2>/dev/null | head -n 160); fi; " +
                    "if [ -z \"\$OUT\" ]; then apt-get update -qq 2>/dev/null; OUT=\$(apt-cache search --names-only '$searchPattern' 2>/dev/null | head -n 160); fi; " +
                    "printf '%s\\n' \"\$OUT\""
            val res = ShellUtils.runUbuntu("/bin/bash", "-c", cmd, timeoutSeconds = 45)
            val lines = res.output.lines()
            val hasMozRepo = lines.any { it.trim() == "__MOZ__=1" }
            val snapOnlyStubs =
                buildSet {
                    add("chromium-browser")
                    add("chromium")
                    if (!hasMozRepo) add("firefox")
                }
            val seenPkgs = HashSet<String>()
            val found =
                lines.mapNotNull { line ->
                    val idx = line.indexOf(" - ")
                    if (idx > 0) {
                        val p = line.substring(0, idx).trim()
                        val d = line.substring(idx + 3).trim()
                        if (!seenPkgs.add(p)) return@mapNotNull null
                        if (p in snapOnlyStubs) return@mapNotNull null
                        if (d.contains("transitional package", ignoreCase = true) && d.contains("snap", ignoreCase = true)) {
                            return@mapNotNull null
                        }
                        if (
                            p.contains("-l10n") ||
                                p.contains("-locale") ||
                                p.contains("-langpack") ||
                                p.contains("-i18n") ||
                                p.contains("-help-") ||
                                p.endsWith("-data") ||
                                p.endsWith("-common") ||
                                p.endsWith("-dbg") ||
                                p.endsWith("-dbgsym")
                        ) {
                            return@mapNotNull null
                        }
                        if (safeQ.isEmpty() && (p.startsWith("lib") || p.endsWith("-dev") || p.endsWith("-doc") || p.endsWith("-plugins"))) {
                            return@mapNotNull null
                        }
                        StoreAppItem(
                            pkg = p,
                            name = p,
                            category = if (p in installedSet) "installed" else "apt",
                            desc = d,
                            launchCmd = p,
                            installed = p in installedSet,
                        )
                    } else null
                }.sortedWith(compareBy<StoreAppItem>({ !it.installed }, { it.name.lowercase() })).take(60).toList()
            withContext(Dispatchers.Main) {
                aptPackages.clear()
                aptPackages.addAll(found)
                aptLoadedOnce = true
                isSearchingApt = false
            }
        }
    }

    fun loadFlathubCatalog(query: String = "") {
        if (isLoadingFlatpak) return
        isLoadingFlatpak = true
        flatpakStatusMsg = null
        scope.launch(Dispatchers.IO) {
            val ready = FlatpakManager.isFlatpakInstalled()
            val installed = if (ready) FlatpakManager.listInstalledApps() else emptyList()
            val searchRes = FlatpakManager.searchFlathub(query.trim(), limit = 40)
            withContext(Dispatchers.Main) {
                flatpakReady = ready
                installedFlatpakItems.clear()
                installedFlatpakItems.addAll(installed)
                installedFlatpakIds.clear()
                installedFlatpakIds.addAll(installed.map { it.appId })
                searchRes.onSuccess { list ->
                    flathubApps.clear()
                    flathubApps.addAll(list)
                    if (list.isEmpty() && query.isNotBlank()) {
                        flatpakStatusMsg = strings.store_flatpak_no_results.getFilledString(query.trim())
                    }
                }.onFailure { err ->
                    flatpakStatusMsg = strings.store_flatpak_error.getFilledString(err.message ?: "")
                }
                flatpakLoadedOnce = true
                isLoadingFlatpak = false
            }
        }
    }

    fun checkAllUpdates() {
        if (isCheckingUpdates) return
        isCheckingUpdates = true
        scope.launch(Dispatchers.IO) {
            val found = mutableListOf<StoreUpdateEntry>()

            val aptRes =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "apt-get update -qq 2>/dev/null; apt list --upgradable 2>/dev/null | grep -v '^Listing'",
                    timeoutSeconds = 60,
                )
            if (aptRes.exitCode == 0) {
                aptRes.output.lineSequence().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) return@forEach
                    val pkg = trimmed.substringBefore('/').trim()
                    if (pkg.isEmpty()) return@forEach
                    val rest = trimmed.substringAfter(' ', "")
                    val newVer = rest.substringBefore(' ').trim().ifEmpty { "new" }
                    val curVer =
                        Regex("""\[upgradable from:\s*([^\]]+)\]""")
                            .find(trimmed)
                            ?.groupValues
                            ?.getOrNull(1)
                            ?.trim()
                            ?: "-"
                    found += StoreUpdateEntry("apt", pkg, pkg, curVer, newVer)
                }
            }

            WidgetStore.fetchCatalog(forceRefresh = true).onSuccess { list ->
                list.filter { WidgetStore.isInstalled(it) }.forEach { w ->
                    found += StoreUpdateEntry("widget", w.id, w.name, "installed", "sync")
                }
            }
            WidgetStore.fetchAppsCatalog(forceRefresh = true).onSuccess { list ->
                list.filter { WidgetStore.isAppInstalled(it) }.forEach { a ->
                    found += StoreUpdateEntry("owl", a.id, a.name, "installed", "sync")
                }
            }

            withContext(Dispatchers.Main) {
                updatesList.clear()
                updatesList.addAll(found)
                updatesCheckedOnce = true
                isCheckingUpdates = false
            }
        }
    }

    LaunchedEffect(storeSection) {
        if (storeSection == 1) storeSection = 0
        when (storeSection) {
            0 -> if (!aptLoadedOnce && !isSearchingApt) loadAptPackages()
            1 -> if (!flatpakLoadedOnce && !isLoadingFlatpak) loadFlathubCatalog()
            2 -> if (storeWidgets.isEmpty() && !isLoadingWidgets) {
                isLoadingWidgets = true
                widgetStoreError = null
                WidgetStore.fetchCatalog().onSuccess { list ->
                    storeWidgets.clear()
                    storeWidgets.addAll(list)
                }.onFailure { err ->
                    widgetStoreError = err.message ?: strings.omarchy_err_load_store.getString()
                }
                isLoadingWidgets = false
            }
            3 -> if (storeOwlApps.isEmpty() && !isLoadingWidgets) {
                isLoadingWidgets = true
                widgetStoreError = null
                WidgetStore.fetchAppsCatalog().onSuccess { list ->
                    storeOwlApps.clear()
                    storeOwlApps.addAll(list)
                }.onFailure { err ->
                    widgetStoreError = err.message ?: strings.omarchy_err_load_app_store.getString()
                }
                isLoadingWidgets = false
            }
            4 -> if (!updatesCheckedOnce && !isCheckingUpdates) {
                checkAllUpdates()
            }
        }
    }

    fun installAptPackage(pkg: String, displayName: String, launchCmd: String) {
        if (installingAptPkg != null) return
        installingAptPkg = pkg
        scope.launch(Dispatchers.IO) {
            val safePkg = pkg.replace(Regex("""[^a-zA-Z0-9._+-]"""), "")
            val mozSetup =
                if (safePkg == "firefox" || safePkg == "firefox-esr") {
                    "if apt-cache policy firefox 2>/dev/null | grep -q '1snap1'; then " +
                        "install -d -m 0755 /etc/apt/keyrings && " +
                        "wget -q https://packages.mozilla.org/apt/repo-signing-key.gpg -O- > /etc/apt/keyrings/packages.mozilla.org.asc && " +
                        "echo 'deb [signed-by=/etc/apt/keyrings/packages.mozilla.org.asc] https://packages.mozilla.org/apt mozilla main' > /etc/apt/sources.list.d/mozilla.list && " +
                        "printf 'Package: *\\nPin: origin packages.mozilla.org\\nPin-Priority: 1000\\n' > /etc/apt/preferences.d/mozilla; " +
                        "fi; "
                } else ""
            val res =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "mkdir -p /usr/share/man/man6 && [ -e /usr/share/man/man6/love-11.5.6.gz ] || touch /usr/share/man/man6/love-11.5.6.gz; " +
                        "DEBIAN_FRONTEND=noninteractive dpkg --configure -a >/dev/null 2>&1; " +
                        "${mozSetup}DEBIAN_FRONTEND=noninteractive apt-get update -qq && " +
                        "DEBIAN_FRONTEND=noninteractive apt-get install -y -qq $safePkg 2>&1 | tail -n 8",
                    timeoutSeconds = 240,
                )
            var detectedType = "tui"
            var detectedExec = launchCmd
            var isSnapStub = false
            if (res.exitCode == 0) {
                val probe =
                    ShellUtils.runUbuntu(
                        "/bin/bash",
                        "-c",
                        "BIN=\$(command -v $safePkg 2>/dev/null || true); " +
                            "if [ -n \"\$BIN\" ] && grep -q 'requires the .* snap to be installed' \"\$BIN\" 2>/dev/null; then echo 'SNAP_STUB'; fi; " +
                            "DESK=\$(dpkg -L $safePkg 2>/dev/null | grep -E '^/usr/share/applications/.*\\.desktop\$' | head -n 1); " +
                            "if [ -n \"\$DESK\" ] && ! grep -qi '^Terminal=true' \"\$DESK\"; then " +
                            "  echo 'GUI_X11'; " +
                            "  grep -m1 '^Exec=' \"\$DESK\" | sed -E 's/^Exec=//; s/ %[fFuUdDnNickvm]//g'; " +
                            "fi",
                        timeoutSeconds = 15,
                    )
                val probeLines = probe.output.lines().map { it.trim() }.filter { it.isNotEmpty() }
                isSnapStub = probeLines.any { it == "SNAP_STUB" }
                val guiIdx = probeLines.indexOf("GUI_X11")
                if (guiIdx >= 0 && !isSnapStub) {
                    detectedType = "x11"
                    val deskExec = probeLines.getOrNull(guiIdx + 1)?.trim().orEmpty()
                    if (deskExec.isNotBlank()) detectedExec = deskExec
                }
                if (!isSnapStub) {
                    saveArmacyAppManifest(
                        id = safePkg.replace(Regex("""[^a-zA-Z0-9_-]"""), "_"),
                        name = displayName,
                        exec = detectedExec,
                        type = detectedType,
                        summary = safePkg,
                    )
                }
            }
            withContext(Dispatchers.Main) {
                installingAptPkg = null
                if (res.exitCode == 0 && isSnapStub) {
                    Toast.makeText(context, strings.store_snap_stub_toast.getFilledString(displayName), Toast.LENGTH_LONG).show()
                    loadAptPackages(searchQuery)
                } else if (res.exitCode == 0) {
                    Toast.makeText(context, strings.store_installed_toast.getFilledString(displayName), Toast.LENGTH_SHORT).show()
                    loadAptPackages(searchQuery)
                } else {
                    val lastErr = res.output.lines().lastOrNull { it.isNotBlank() }?.take(120).orEmpty()
                    val msg =
                        if (lastErr.isNotBlank()) "${strings.omarchy_err_install_pkg.getFilledString(pkg)}: $lastErr"
                        else strings.omarchy_err_install_pkg.getFilledString(pkg)
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun setupFlatpakInTerminal() {
        onRunInTerminal(FlatpakManager.buildSetupFlatpakScript() + "\n")
        WorkspaceState.currentMode = WorkspaceMode.TERMINAL
    }

    fun installFlatpakApp(item: FlatpakAppItem) {
        if (busyFlatpakId != null) return
        busyFlatpakId = item.appId
        val slug = item.appId.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        scope.launch(Dispatchers.IO) {
            val setup = FlatpakManager.buildSetupFlatpakScript()
            val installScript =
                setup + "\n" +
                    "flatpak install --user -y flathub \"${item.appId}\"\n"
            val res = ShellUtils.runUbuntu("/bin/bash", "-c", installScript, timeoutSeconds = 600)
            if (res.exitCode == 0) {
                saveArmacyAppManifest(
                    id = "flatpak_$slug",
                    name = item.name,
                    exec = "/usr/local/bin/flatpak-proot-run \"${item.appId}\"",
                    type = "flatpak",
                    summary = item.summary,
                )
            }
            withContext(Dispatchers.Main) {
                busyFlatpakId = null
                if (res.exitCode == 0) {
                    Toast.makeText(context, strings.store_installed_toast.getFilledString(item.name), Toast.LENGTH_SHORT).show()
                    loadFlathubCatalog(searchQuery)
                } else {
                    val errLine = res.output.lineSequence().lastOrNull { it.isNotBlank() }?.take(120).orEmpty()
                    val msg =
                        if (errLine.isNotBlank()) "${strings.omarchy_err_install_pkg.getFilledString(item.name)}: $errLine"
                        else strings.omarchy_err_install_pkg.getFilledString(item.name)
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun uninstallFlatpakApp(appId: String) {
        if (busyFlatpakId != null) return
        busyFlatpakId = appId
        val slug = appId.replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
        scope.launch(Dispatchers.IO) {
            val res =
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    "flatpak uninstall --user -y \"$appId\" >/dev/null 2>&1 || true; " +
                        "rm -rf \"\$HOME/.local/share/armacy-appimages/$slug\" " +
                        "\"\$HOME/.config/armacy/apps/flatpak_$slug.json\" " +
                        "\"\$HOME/.config/armacy/apps/appimage_$slug.json\"",
                    timeoutSeconds = 60,
                )
            withContext(Dispatchers.Main) {
                busyFlatpakId = null
                if (res.exitCode == 0) {
                    Toast.makeText(context, strings.store_removed_toast.getFilledString(appId), Toast.LENGTH_SHORT).show()
                    loadFlathubCatalog(searchQuery)
                } else {
                    Toast.makeText(context, strings.store_remove_error_toast.getFilledString(appId), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun runFlatpakApp(appId: String, appTitle: String = appId.substringAfterLast('/')) {
        WorkspaceState.activeOwlAppFile = null
        val disp = WorkspaceState.openX11AppTab(appTitle)
        TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
        val fpMeta = File(sandboxHomeDir(), ".local/share/flatpak/app/$appId/current/active/metadata")
        if (fpMeta.isFile) {
            scope.launch(Dispatchers.IO) {
                ShellUtils.runUbuntu(
                    "/bin/bash",
                    "-c",
                    FlatpakManager.buildSetupFlatpakScript(),
                    timeoutSeconds = 120,
                )
                withContext(Dispatchers.Main) {
                    onRunInTerminal(FlatpakManager.buildLaunchX11Command(appId, disp) + "\n")
                }
            }
        } else {
            onRunInTerminal(FlatpakManager.buildLaunchX11Command(appId, disp) + "\n")
        }
    }

    val modalW = previewModalWidget
    if (modalW != null) {
        val isOwlMode = storeSection == 3
        val modalInstalled =
            remember(modalW.id, widgetInstallNonce, isOwlMode) {
                if (isOwlMode) WidgetStore.isAppInstalled(modalW)
                else WidgetStore.isInstalled(modalW)
            }
        var modalBmp by remember(modalW.id) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(modalW.id) { modalBmp = WidgetStore.loadPreviewBitmap(modalW) }
        AlertDialog(
            onDismissRequest = { previewModalWidget = null },
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            title = {
                Text(
                    text = "┌─ ${modalW.name}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Cyan,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (modalBmp != null) {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.VoidBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth().height(190.dp),
                        ) {
                            Image(
                                bitmap = modalBmp!!,
                                contentDescription = modalW.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(6.dp),
                            )
                        }
                    }
                    Text(
                        text = modalW.description,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OmarchyTokens.TextSecondary,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (modalInstalled && isOwlMode) {
                        Button(
                            onClick = {
                                val f = WidgetStore.installedAppFileFor(modalW)
                                previewModalWidget = null
                                WorkspaceState.showX11Display = false
                                WorkspaceState.activeOwlAppFile = f
                                TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                            }
                        ) {
                            Text(stringResource(strings.store_run))
                        }
                    }
                    Button(
                        onClick = {
                            if (modalInstalled) {
                                if (isOwlMode) WidgetStore.removeApp(modalW) else WidgetStore.removeWidget(modalW)
                                widgetInstallNonce++
                                previewModalWidget = null
                            } else {
                                busyWidgetId = modalW.id
                                scope.launch {
                                    val res =
                                        if (isOwlMode) WidgetStore.installApp(modalW)
                                        else WidgetStore.installWidget(modalW)
                                    res.onSuccess {
                                        widgetInstallNonce++
                                        Toast.makeText(context, strings.store_installed_toast.getFilledString(modalW.name), Toast.LENGTH_SHORT).show()
                                    }
                                    busyWidgetId = null
                                    previewModalWidget = null
                                }
                            }
                        }
                    ) {
                        Text(if (modalInstalled) stringResource(strings.remove_btn) else stringResource(strings.install_btn))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { previewModalWidget = null }) { Text(stringResource(strings.close_btn)) }
            },
        )
    }

    val storeListState = rememberLazyListState()
    LaunchedEffect(storeSection) {
        storeListState.scrollToItem(0)
    }

    Column(
        modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // ── Cabeçalho fixo da Loja + Abas + Busca Unificada ─────────────────
        Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = OmarchyTokens.windowBorder(false),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val tabSpecs =
                            listOf(
                                0 to stringResource(strings.store_tab_apt),
                                2 to stringResource(strings.store_tab_widgets),
                                3 to stringResource(strings.store_tab_owl),
                                4 to (if (updatesList.isNotEmpty()) stringResource(strings.store_tab_updates_count, updatesList.size) else stringResource(strings.store_tab_updates)),
                            )
                        tabSpecs.forEach { (idx, label) ->
                            val sel = storeSection == idx
                            val accent =
                                when (idx) {
                                    0 -> OmarchyTokens.Mauve
                                    1 -> OmarchyTokens.Green
                                    2 -> OmarchyTokens.Blue
                                    3 -> OmarchyTokens.Cyan
                                    else -> OmarchyTokens.Yellow
                                }
                            Surface(
                                onClick = {
                                    storeSection = idx
                                    selectedWidgetCategory = "all"
                                },
                                shape = OmarchyTokens.TagShape,
                                color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                                border = OmarchyTokens.windowBorder(sel),
                            ) {
                                Text(
                                    text = label,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sel) accent else OmarchyTokens.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Surface(
                            onClick = {
                                WorkspaceState.activeOwlAppFile = null
                                val disp = WorkspaceState.openX11AppTab("Synaptic")
                                TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                                val cmd =
                                    "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; " +
                                        "export XDG_RUNTIME_DIR=/tmp/xdg LIBGL_ALWAYS_SOFTWARE=1 NO_AT_BRIDGE=1 GTK_A11Y=none; " +
                                        "if ! command -v synaptic >/dev/null 2>&1; then " +
                                        "  echo '=== Instalando Synaptic ==='; " +
                                        "  apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y synaptic; " +
                                        "fi; " +
                                        "i=0; while [ ! -S /tmp/.X11-unix/X$disp ] && [ \$i -lt 30 ]; do sleep 0.15; i=\$((i+1)); done; " +
                                        "DISPLAY=:$disp nohup synaptic >/tmp/x11-synaptic.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-$disp.pid\n"
                                onRunInTerminal(cmd)
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.55f)),
                        ) {
                            Text(
                                text = "Synaptic",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Green,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }

                        Surface(
                            onClick = { TilingManager.focusOrOpenSingle(WorkspaceMode.GUI) },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = stringResource(strings.store_shortcut, stringResource(strings.ws_apps)),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val hint =
                            when (storeSection) {
                                0 -> stringResource(strings.store_hint_apt)
                                1 -> stringResource(strings.store_hint_flatpak)
                                2 -> stringResource(strings.search_widgets_hint)
                                3 -> stringResource(strings.store_hint_owl)
                                else -> stringResource(strings.store_hint_updates)
                            }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )

                        when (storeSection) {
                            0 -> {
                                Surface(
                                    onClick = { loadAptPackages(searchQuery) },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Cyan),
                                ) {
                                    Text(
                                        text = if (isSearchingApt) "..." else stringResource(strings.omarchy_search_action),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Cyan,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    )
                                }
                                Surface(
                                    onClick = {
                                        val pkg = searchQuery.trim()
                                        if (pkg.isNotEmpty()) installAptPackage(pkg, pkg, pkg)
                                    },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Mauve),
                                ) {
                                    Text(
                                        text = if (installingAptPkg != null) "..." else stringResource(strings.omarchy_install_action),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Mauve,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    )
                                }
                                Surface(
                                    onClick = { loadAptPackages(searchQuery, forceUpdate = true) },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
                                ) {
                                    Text(
                                        text = "↻",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Blue,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                            }
                            1 -> {
                                Surface(
                                    onClick = { loadFlathubCatalog(searchQuery) },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Green),
                                ) {
                                    Text(
                                        text = if (isLoadingFlatpak) "..." else stringResource(strings.omarchy_search_action),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Green,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                    )
                                }
                                Surface(
                                    onClick = { loadFlathubCatalog(searchQuery) },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
                                ) {
                                    Text(
                                        text = "↻",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Blue,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                            }
                            4 -> {
                                Surface(
                                    onClick = { checkAllUpdates() },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.65f)),
                                ) {
                                    Text(
                                        text = if (isCheckingUpdates) "..." else "↻",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Yellow,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                            }
                            else -> {
                                Surface(
                                    onClick = {
                                        scope.launch {
                                            isLoadingWidgets = true
                                            widgetStoreError = null
                                            if (storeSection == 3) {
                                                WidgetStore.fetchAppsCatalog(forceRefresh = true).onSuccess { list ->
                                                    storeOwlApps.clear()
                                                    storeOwlApps.addAll(list)
                                                }.onFailure { err -> widgetStoreError = err.message ?: strings.omarchy_err_short.getString() }
                                            } else {
                                                WidgetStore.fetchCatalog(forceRefresh = true).onSuccess { list ->
                                                    storeWidgets.clear()
                                                    storeWidgets.addAll(list)
                                                }.onFailure { err -> widgetStoreError = err.message ?: strings.omarchy_err_short.getString() }
                                            }
                                            isLoadingWidgets = false
                                        }
                                    },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Blue.copy(alpha = 0.5f)),
                                ) {
                                    Text(
                                        text = "↻",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Blue,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Filtros dinâmicos por aba
                    when (storeSection) {
                        0 -> {
                            val installedAptCount = remember(aptPackages.size) { aptPackages.count { it.installed } }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(
                                    "all" to stringResource(strings.omarchy_all_filter),
                                    "installed" to stringResource(strings.store_installed_count, installedAptCount),
                                ).forEach { (k, lbl) ->
                                    val sel = aptFilter == k
                                    Surface(
                                        onClick = { aptFilter = k },
                                        shape = OmarchyTokens.TagShape,
                                        color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.VoidBg,
                                        border = BorderStroke(1.dp, if (sel) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle),
                                    ) {
                                        Text(
                                            text = lbl,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                        1 -> {
                            val fpCats =
                                remember(flathubApps.size) {
                                    listOf("all", "installed") +
                                        flathubApps.map { it.category }.filter { it.isNotBlank() && it != "all" && it != "installed" }.distinct().sorted()
                                }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                fpCats.forEach { cat ->
                                    val sel = flatpakFilter == cat
                                    val lbl =
                                        when (cat) {
                                            "all" -> stringResource(strings.omarchy_all_filter)
                                            "installed" -> stringResource(strings.store_installed_count, installedFlatpakItems.size)
                                            else -> cat
                                        }
                                    Surface(
                                        onClick = { flatpakFilter = cat },
                                        shape = OmarchyTokens.TagShape,
                                        color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.VoidBg,
                                        border = BorderStroke(1.dp, if (sel) OmarchyTokens.Green else OmarchyTokens.BorderSubtle),
                                    ) {
                                        Text(
                                            text = lbl,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sel) OmarchyTokens.Green else OmarchyTokens.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                        4 -> {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf(
                                    "all" to stringResource(strings.omarchy_all_filter),
                                    "apt" to stringResource(strings.store_tab_apt),
                                    "flatpak" to stringResource(strings.store_tab_flatpak),
                                    "widget" to stringResource(strings.store_tab_widgets),
                                    "owl" to stringResource(strings.store_tab_owl),
                                ).forEach { (k, lbl) ->
                                    val sel = updatesFilter == k
                                    Surface(
                                        onClick = { updatesFilter = k },
                                        shape = OmarchyTokens.TagShape,
                                        color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.VoidBg,
                                        border = BorderStroke(1.dp, if (sel) OmarchyTokens.Yellow else OmarchyTokens.BorderSubtle),
                                    ) {
                                        Text(
                                            text = lbl,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (sel) OmarchyTokens.Yellow else OmarchyTokens.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            val src = if (storeSection == 3) storeOwlApps else storeWidgets
                            val activeCategories =
                                remember(storeSection, storeOwlApps.size, storeWidgets.size) {
                                    listOf("all") + src.map { it.category.lowercase() }.filter { it.isNotBlank() }.distinct().sorted()
                                }
                            if (activeCategories.size > 1) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    activeCategories.forEach { cat ->
                                        val sel = selectedWidgetCategory == cat
                                        Surface(
                                            onClick = { selectedWidgetCategory = cat },
                                            shape = OmarchyTokens.TagShape,
                                            color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.VoidBg,
                                            border = BorderStroke(1.dp, if (sel) OmarchyTokens.Cyan else OmarchyTokens.BorderSubtle),
                                        ) {
                                            Text(
                                                text = if (cat == "all") stringResource(strings.omarchy_all_filter) else cat,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 9.5.sp,
                                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextMuted,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

        LazyColumn(
            state = storeListState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
        // ── Conteúdo da aba selecionada ──────────────────────────────────────
        when (storeSection) {
            0 -> {
                item {
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(strings.store_proot_boost_title),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                )
                                Text(
                                    text = stringResource(strings.store_proot_boost_desc),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    color = OmarchyTokens.TextSecondary,
                                )
                            }
                            Surface(
                                onClick = {
                                    val cmd =
                                        "mkdir -p /usr/share/man/man6 && touch /usr/share/man/man6/love-11.5.6.gz && " +
                                            "apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --ignore-missing " +
                                            "dbus-x11 xdg-utils shared-mime-info adwaita-icon-theme fonts-dejavu-core " +
                                            "libgl1-mesa-dri libglx-mesa0 libegl-mesa0 mesa-vulkan-drivers " +
                                            "libnspr4 libnss3 libgbm1 libgtk-3-0 libasound2t64 libxkbcommon0 libxkbcommon-x11-0 " +
                                            "libdrm2 libcups2 libxss1 libxtst6 libxcomposite1 libxdamage1 libxrandr2 libxcb-cursor0\n"
                                    onRunInTerminal(cmd)
                                    TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.ElevatedBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Cyan),
                            ) {
                                Text(
                                    text = stringResource(strings.store_proot_boost_btn),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
                item {
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.WindowBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Mauve.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "┌─ Lojas TUI · Ubuntu ARM64 (PRoot)",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Mauve,
                            )
                            val sbRoot = sandboxDir()
                            val homeRoot = sandboxHomeDir()
                            val tuiStores =
                                listOf(
                                    Triple(
                                        "APTUI",
                                        "Gerenciador APT TUI leve em Go",
                                        (File(sbRoot, "usr/bin/aptui").isFile || File(sbRoot, "usr/local/bin/aptui").isFile || File(homeRoot, "go/bin/aptui").isFile) to
                                            """
                                            if ! command -v aptui >/dev/null 2>&1; then
                                              echo "=== Instalando APTUI (Ubuntu ARM64) ==="
                                              apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq curl gnupg ca-certificates
                                              mkdir -p /usr/share/keyrings
                                              curl -fsSL https://mexirica.github.io/aptui/public-key.gpg | gpg --dearmor --yes -o /usr/share/keyrings/aptui-archive-keyring.gpg
                                              echo "deb [signed-by=/usr/share/keyrings/aptui-archive-keyring.gpg] https://mexirica.github.io/aptui/ stable main" > /etc/apt/sources.list.d/aptui.list
                                              apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y aptui || {
                                                echo "Repo APT sem build arm64 direto; compilando via Go..."
                                                DEBIAN_FRONTEND=noninteractive apt-get install -y -qq golang-go git
                                                go install github.com/mexirica/aptui@latest
                                                ln -sf "${'$'}HOME/go/bin/aptui" /usr/local/bin/aptui 2>/dev/null || true
                                              }
                                            fi
                                            exec aptui
                                            """.trimIndent(),
                                    ),
                                    Triple(
                                        "Plaza",
                                        "Loja TUI multi-fonte (APT + Flatpak)",
                                        (File(sbRoot, "usr/local/bin/plaza").isFile || File(sbRoot, "usr/bin/plaza").isFile || File(homeRoot, ".cargo/bin/plaza").isFile) to
                                            """
                                            if ! command -v plaza >/dev/null 2>&1; then
                                              echo "=== Instalando Plaza (Ubuntu ARM64) ==="
                                              apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq curl git ca-certificates
                                              if command -v cargo >/dev/null 2>&1 || DEBIAN_FRONTEND=noninteractive apt-get install -y -qq cargo rustc; then
                                                cargo install --git https://github.com/StaszeKrk/plaza.git || true
                                                ln -sf "${'$'}HOME/.cargo/bin/plaza" /usr/local/bin/plaza 2>/dev/null || true
                                              fi
                                            fi
                                            command -v plaza >/dev/null 2>&1 && exec plaza || echo "Falha ao instalar plaza automaticamente; veja https://github.com/StaszeKrk/plaza"
                                            """.trimIndent(),
                                    ),
                                    Triple(
                                        "Pacstall",
                                        "Catálogo estilo AUR para Ubuntu",
                                        (File(sbRoot, "usr/bin/pacstall").isFile || File(sbRoot, "usr/local/bin/pacstall").isFile) to
                                            """
                                            if ! command -v pacstall >/dev/null 2>&1; then
                                              echo "=== Instalando Pacstall (Ubuntu ARM64) ==="
                                              apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq curl git sudo ca-certificates
                                              PACSTALL_INTERACTIVE=0 bash -c "${'$'}(curl -fsSL https://pacstall.dev/q/install)"
                                            fi
                                            pacstall -V && echo "Use: pacstall -S <pacote> | pacstall -I <pacote>"
                                            """.trimIndent(),
                                    ),
                                )
                            tuiStores.forEach { (name, desc, stateAndScript) ->
                                val (installed, script) = stateAndScript
                                Surface(
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = OmarchyTokens.SubtleBorder,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = name,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (installed) OmarchyTokens.Green else OmarchyTokens.Cyan,
                                            )
                                            Text(
                                                text = desc,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 9.5.sp,
                                                color = OmarchyTokens.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Surface(
                                            onClick = {
                                                onRunInTerminal(script + "\n")
                                                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                            },
                                            shape = OmarchyTokens.TagShape,
                                            color = OmarchyTokens.ElevatedBg,
                                            border = BorderStroke(1.dp, if (installed) OmarchyTokens.Green else OmarchyTokens.Mauve),
                                        ) {
                                            Text(
                                                text = if (installed) "Abrir" else "Instalar",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (installed) OmarchyTokens.Green else OmarchyTokens.Mauve,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (isSearchingApt && aptPackages.isEmpty()) {
                    item {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                com.rk.theme.TuiProgressBar(widthChars = 12, color = OmarchyTokens.Cyan, showPercent = false, fontSize = 10.sp)
                                Text(
                                    text = stringResource(strings.store_apt_loading),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = OmarchyTokens.Cyan,
                                )
                            }
                        }
                    }
                } else {
                    val itemsToShow =
                        aptPackages.filter { item ->
                            (aptFilter == "all" || (aptFilter == "installed" && item.installed)) &&
                                (searchQuery.isBlank() ||
                                    item.name.contains(searchQuery, ignoreCase = true) ||
                                    item.desc.contains(searchQuery, ignoreCase = true))
                        }
                    if (itemsToShow.isEmpty()) {
                        item {
                            Surface(
                                shape = OmarchyTokens.WindowShape,
                                color = OmarchyTokens.WindowBg,
                                border = OmarchyTokens.SubtleBorder,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(strings.store_apt_empty),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = OmarchyTokens.TextSecondary,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    } else {
                        items(itemsToShow, key = { "apt_${it.pkg}" }) { item ->
                            val isInstalling = installingAptPkg == item.pkg
                            val aptAccent = if (item.installed) OmarchyTokens.Green else OmarchyTokens.Mauve
                            Surface(
                                shape = OmarchyTokens.WindowShape,
                                color = OmarchyTokens.WindowBg,
                                border = OmarchyTokens.SubtleBorder,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AptPackageIcon(pkg = item.pkg, desc = item.desc, installed = item.installed)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = item.name,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = OmarchyTokens.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (item.installed) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(strings.store_installed_badge),
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 9.5.sp,
                                                    color = OmarchyTokens.Green,
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.desc,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            color = OmarchyTokens.TextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (item.installed) {
                                        Surface(
                                            onClick = {
                                                scope.launch(Dispatchers.IO) {
                                                    val safePkg = item.pkg.replace(Regex("""[^a-zA-Z0-9._+-]"""), "")
                                                    val probe =
                                                        ShellUtils.runUbuntu(
                                                            "/bin/bash",
                                                            "-c",
                                                            "DESK=\$(dpkg -L $safePkg 2>/dev/null | grep -E '^/usr/share/applications/.*\\.desktop\$' | head -n 1); " +
                                                                "if [ -n \"\$DESK\" ] && ! grep -qi '^Terminal=true' \"\$DESK\"; then " +
                                                                "  echo 'GUI_X11'; " +
                                                                "  grep -m1 '^Exec=' \"\$DESK\" | sed -E 's/^Exec=//; s/ %[fFuUdDnNickvm]//g'; " +
                                                                "fi",
                                                            timeoutSeconds = 10,
                                                        )
                                                    val lines = probe.output.lines().map { it.trim() }.filter { it.isNotEmpty() }
                                                    val isGui = lines.firstOrNull() == "GUI_X11"
                                                    val execCmd = lines.getOrNull(1)?.takeIf { it.isNotBlank() } ?: item.launchCmd
                                                    withContext(Dispatchers.Main) {
                                                        if (isGui) {
                                                            WorkspaceState.activeOwlAppFile = null
                                                            val disp = WorkspaceState.openX11AppTab(item.name)
                                                            TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                                                            val env =
                                                                "mkdir -p /tmp/xdg; chmod 700 /tmp/xdg; export XDG_RUNTIME_DIR=/tmp/xdg SDL_AUDIODRIVER=dummy ALSOFT_DRIVERS=null SDL_VIDEODRIVER=x11 LIBGL_ALWAYS_SOFTWARE=1 MESA_GL_VERSION_OVERRIDE=3.3 MOZ_DISABLE_CONTENT_SANDBOX=1 MOZ_DISABLE_SOCKET_PROCESS_SANDBOX=1 MOZ_DISABLE_GMP_SANDBOX=1 MOZ_DISABLE_RDD_SANDBOX=1 MOZ_ENABLE_WAYLAND=0"
                                                            val waitSock = "i=0; while [ ! -S /tmp/.X11-unix/X$disp ] && [ \$i -lt 30 ]; do sleep 0.15; i=\$((i+1)); done"
                                                            onRunInTerminal("$env; $waitSock; DISPLAY=:$disp nohup $execCmd >/tmp/x11-${safePkg}.log 2>&1 </dev/null & echo \$! > /tmp/x11-app-$disp.pid\n")
                                                        } else {
                                                            TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                                            onRunInTerminal("$execCmd\n")
                                                        }
                                                    }
                                                }
                                            },
                                            shape = OmarchyTokens.TagShape,
                                            color = OmarchyTokens.PanelBg,
                                            border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.6f)),
                                        ) {
                                            Text(
                                                text = stringResource(strings.store_open),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = OmarchyTokens.Cyan,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    } else {
                                        Surface(
                                            onClick = { installAptPackage(item.pkg, item.name, item.launchCmd) },
                                            shape = OmarchyTokens.TagShape,
                                            color = OmarchyTokens.PanelBg,
                                            border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.6f)),
                                        ) {
                                            Text(
                                                text = if (isInstalling) stringResource(strings.store_installing) else stringResource(strings.store_install),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = OmarchyTokens.Green,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                item {
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(
                            1.dp,
                            if (flatpakReady) OmarchyTokens.Green.copy(alpha = 0.45f)
                            else OmarchyTokens.Yellow.copy(alpha = 0.5f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (flatpakReady) stringResource(strings.store_flatpak_ready) else stringResource(strings.store_flatpak_not_ready),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (flatpakReady) OmarchyTokens.Green else OmarchyTokens.Yellow,
                                )
                                Text(
                                    text = flatpakStatusMsg ?: stringResource(strings.store_flatpak_subtitle),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    color = OmarchyTokens.TextSecondary,
                                )
                            }
                            if (!flatpakReady) {
                                Surface(
                                    onClick = { setupFlatpakInTerminal() },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.ElevatedBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Yellow),
                                ) {
                                    Text(
                                        text = stringResource(strings.store_flatpak_setup),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Yellow,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                val flatpakListToShow =
                    if (flatpakFilter == "installed") {
                        installedFlatpakItems.filter {
                            searchQuery.isBlank() ||
                                it.name.contains(searchQuery, ignoreCase = true) ||
                                it.appId.contains(searchQuery, ignoreCase = true)
                        }
                    } else {
                        flathubApps.filter { item ->
                            (flatpakFilter == "all" || item.category == flatpakFilter) &&
                                (searchQuery.isBlank() ||
                                    item.name.contains(searchQuery, ignoreCase = true) ||
                                    item.appId.contains(searchQuery, ignoreCase = true) ||
                                    item.summary.contains(searchQuery, ignoreCase = true))
                        }
                    }

                if (isLoadingFlatpak && flatpakListToShow.isEmpty()) {
                    item {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(strings.loading_store),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.Cyan,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                } else if (flatpakListToShow.isEmpty()) {
                    item {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(strings.store_flatpak_empty),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.TextSecondary,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                } else {
                    items(flatpakListToShow, key = { "fp_${it.appId}" }) { item ->
                        val isInstalled = installedFlatpakIds.contains(item.appId)
                        val isBusy = busyFlatpakId == item.appId
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StoreRemoteIcon(
                                    url = item.iconUrl,
                                    fallbackGlyph = item.name.take(1).uppercase(),
                                    accent = if (isInstalled) OmarchyTokens.Green else OmarchyTokens.Cyan,
                                    sizeDp = 46,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = item.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isInstalled) stringResource(strings.store_installed_badge) else "[${item.category}]",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = if (isInstalled) OmarchyTokens.Green else OmarchyTokens.Cyan,
                                        )
                                    }
                                    Text(
                                        text = item.appId,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 9.sp,
                                        color = OmarchyTokens.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = item.summary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = OmarchyTokens.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isInstalled) {
                                    Surface(
                                        onClick = { runFlatpakApp(item.appId) },
                                        shape = OmarchyTokens.TagShape,
                                        color = OmarchyTokens.PanelBg,
                                        border = BorderStroke(1.dp, OmarchyTokens.Cyan),
                                    ) {
                                        Text(
                                            text = stringResource(strings.store_open),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.Cyan,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        )
                                    }
                                    Surface(
                                        onClick = { uninstallFlatpakApp(item.appId) },
                                        shape = OmarchyTokens.TagShape,
                                        color = OmarchyTokens.PanelBg,
                                        border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.6f)),
                                    ) {
                                        Text(
                                            text = if (isBusy) "..." else stringResource(strings.store_remove),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.Red,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        )
                                    }
                                } else {
                                    Surface(
                                        onClick = { installFlatpakApp(item) },
                                        shape = OmarchyTokens.TagShape,
                                        color = OmarchyTokens.PanelBg,
                                        border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.65f)),
                                    ) {
                                        Text(
                                            text = stringResource(strings.store_install),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.Green,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                item {
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text =
                                        if (isCheckingUpdates) stringResource(strings.store_updates_checking)
                                        else stringResource(strings.store_updates_center, updatesList.size),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Yellow,
                                )
                                Text(
                                    text = stringResource(strings.store_updates_subtitle),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.5.sp,
                                    color = OmarchyTokens.TextSecondary,
                                )
                            }
                            Surface(
                                onClick = {
                                    val cmd =
                                        "apt update && apt upgrade -y" +
                                            (if (flatpakReady) " && flatpak update -y --user" else "") +
                                            "\n"
                                    onRunInTerminal(cmd)
                                    TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.ElevatedBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Green),
                            ) {
                                Text(
                                    text = stringResource(strings.store_update_all),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Green,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                val filteredUpdates =
                    updatesList.filter { u ->
                        val fOk = updatesFilter == "all" || u.source == updatesFilter
                        val qOk =
                            searchQuery.isBlank() ||
                                u.name.contains(searchQuery, ignoreCase = true) ||
                                u.id.contains(searchQuery, ignoreCase = true)
                        fOk && qOk
                    }

                if (!isCheckingUpdates && filteredUpdates.isEmpty()) {
                    item {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(strings.store_updates_empty),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.Green,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                } else {
                    items(filteredUpdates, key = { "upd_${it.source}_${it.id}" }) { upd ->
                        val isBusy = busyUpdateId == "${upd.source}:${upd.id}"
                        val badgeColor =
                            when (upd.source) {
                                "apt" -> OmarchyTokens.Mauve
                                "flatpak" -> OmarchyTokens.Green
                                "widget" -> OmarchyTokens.Blue
                                else -> OmarchyTokens.Cyan
                            }
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = OmarchyTokens.TagShape,
                                    color = badgeColor.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
                                    modifier = Modifier.width(38.dp).height(38.dp),
                                ) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "↑",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeColor,
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = upd.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "[${upd.source}]",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = badgeColor,
                                        )
                                    }
                                    Text(
                                        text = "${upd.currentVer} → ${upd.newVer}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = OmarchyTokens.TextSecondary,
                                    )
                                }
                                Surface(
                                    onClick = {
                                        if (isBusy) return@Surface
                                        when (upd.source) {
                                            "apt" -> {
                                                val safeId = upd.id.replace(Regex("""[^a-zA-Z0-9._+-]"""), "")
                                                onRunInTerminal("apt install -y --only-upgrade $safeId\n")
                                                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                            }
                                            "flatpak" -> {
                                                val safeId = upd.id.replace(Regex("""[^a-zA-Z0-9._-]"""), "")
                                                onRunInTerminal("flatpak update -y --user $safeId\n")
                                                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
                                            }
                                            "widget", "owl" -> {
                                                busyUpdateId = "${upd.source}:${upd.id}"
                                                scope.launch {
                                                    val target =
                                                        if (upd.source == "owl") storeOwlApps.firstOrNull { it.id == upd.id }
                                                        else storeWidgets.firstOrNull { it.id == upd.id }
                                                    if (target != null) {
                                                        val res =
                                                            if (upd.source == "owl") WidgetStore.installApp(target)
                                                            else WidgetStore.installWidget(target)
                                                        res.onSuccess {
                                                            widgetInstallNonce++
                                                            Toast.makeText(context, strings.store_updated_toast.getFilledString(upd.name), Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                    busyUpdateId = null
                                                }
                                            }
                                        }
                                    },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Yellow.copy(alpha = 0.7f)),
                                ) {
                                    Text(
                                        text = if (isBusy) "..." else stringResource(strings.store_update_btn),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Yellow,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val isOwlMode = storeSection == 3
                if (isLoadingWidgets) {
                    item {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(strings.loading_store),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.Cyan,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                } else if (widgetStoreError != null) {
                    item {
                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "${strings.omarchy_err_short.getString()}: $widgetStoreError",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.Red,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                } else {
                    val activeList = if (isOwlMode) storeOwlApps else storeWidgets
                    val filteredStoreWidgets =
                        activeList.filter { w ->
                            val catOk = selectedWidgetCategory == "all" || w.category.equals(selectedWidgetCategory, ignoreCase = true)
                            val qOk =
                                searchQuery.isBlank() ||
                                    w.name.contains(searchQuery, ignoreCase = true) ||
                                    w.description.contains(searchQuery, ignoreCase = true) ||
                                    w.category.contains(searchQuery, ignoreCase = true)
                            catOk && qOk
                        }

                    items(filteredStoreWidgets, key = { "w_${isOwlMode}_${it.id}" }) { entry ->
                        val installed =
                            remember(entry.id, widgetInstallNonce, isOwlMode) {
                                if (isOwlMode) WidgetStore.isAppInstalled(entry)
                                else WidgetStore.isInstalled(entry)
                            }
                        val isBusy = busyWidgetId == entry.id
                        var previewBmp by remember(entry.id) { mutableStateOf<ImageBitmap?>(null) }
                        LaunchedEffect(entry.id) { previewBmp = WidgetStore.loadPreviewBitmap(entry) }

                        Surface(
                            shape = OmarchyTokens.WindowShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth().clickable { previewModalWidget = entry },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.VoidBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.35f)),
                                    modifier = Modifier.width(if (isOwlMode) 60.dp else 78.dp).height(if (isOwlMode) 82.dp else 64.dp),
                                ) {
                                    if (previewBmp != null) {
                                        Image(
                                            bitmap = previewBmp!!,
                                            contentDescription = entry.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = if (isOwlMode) "◈" else "⊞",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 18.sp,
                                                color = OmarchyTokens.TextMuted,
                                            )
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = entry.name,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = OmarchyTokens.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "[${entry.category}]",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.5.sp,
                                            color = OmarchyTokens.Cyan,
                                        )
                                    }
                                    Text(
                                        text = entry.description,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        color = OmarchyTokens.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (installed && isOwlMode) {
                                        Surface(
                                            onClick = {
                                                WorkspaceState.showX11Display = false
                                                WorkspaceState.activeOwlAppFile = WidgetStore.installedAppFileFor(entry)
                                                TilingManager.focusOrOpenSingle(WorkspaceMode.GUI)
                                            },
                                            shape = OmarchyTokens.TagShape,
                                            color = OmarchyTokens.PanelBg,
                                            border = BorderStroke(1.dp, OmarchyTokens.Cyan),
                                        ) {
                                            Text(
                                                text = stringResource(strings.store_run),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = OmarchyTokens.Cyan,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            if (isBusy) return@Surface
                                            if (installed) {
                                                if (isOwlMode) WidgetStore.removeApp(entry) else WidgetStore.removeWidget(entry)
                                                widgetInstallNonce++
                                            } else {
                                                busyWidgetId = entry.id
                                                scope.launch {
                                                    val res =
                                                        if (isOwlMode) WidgetStore.installApp(entry)
                                                        else WidgetStore.installWidget(entry)
                                                    res.onSuccess {
                                                        widgetInstallNonce++
                                                        Toast.makeText(context, strings.store_installed_toast.getFilledString(entry.name), Toast.LENGTH_SHORT).show()
                                                    }.onFailure { err ->
                                                        Toast.makeText(context, strings.store_error_toast.getFilledString(err.message ?: ""), Toast.LENGTH_LONG).show()
                                                    }
                                                    busyWidgetId = null
                                                }
                                            }
                                        },
                                        shape = OmarchyTokens.TagShape,
                                        color = OmarchyTokens.PanelBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (installed) OmarchyTokens.Red.copy(alpha = 0.6f)
                                            else OmarchyTokens.Green.copy(alpha = 0.65f),
                                        ),
                                    ) {
                                        Text(
                                            text =
                                                when {
                                                    isBusy -> "..."
                                                    installed -> stringResource(strings.store_remove)
                                                    else -> stringResource(strings.store_install)
                                                },
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (installed) OmarchyTokens.Red else OmarchyTokens.Green,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}
