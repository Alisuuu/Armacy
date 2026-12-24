package com.rk.exec

import android.content.Context
import com.rk.feature.FeatureRegistry
import com.rk.file.localDir
import com.rk.file.localLibDir
import com.rk.file.sandboxHomeDir
import com.rk.settings.Settings
import com.rk.utils.application
import com.rk.utils.getSourceDirOfPackage
import com.rk.utils.getTempDir
import java.io.File
import java.util.TimeZone

/**
 * Single source of truth for the environment handed to proot sessions and one-shot sandbox commands. Previously
 * MkSession and ubuntuProcess each hand-rolled this map and drifted apart over time.
 */
object SandboxEnv {
    fun build(context: Context, prootTmpDir: String): MutableMap<String, String> {
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val env =
            mutableMapOf(
                "PROOT" to "$nativeLibDir/libproot.so",
                "PROOT_LOADER" to "$nativeLibDir/libloader.so",
                "NATIVE_LIB_DIR" to nativeLibDir,
                "LINKER" to
                    if (File("/system/bin/linker64").exists()) {
                        "/system/bin/linker64"
                    } else {
                        "/system/bin/linker"
                    },
                "COLORTERM" to "truecolor",
                "TERM" to "xterm-256color",
                "LANG" to "C.UTF-8",
                "DEBUG" to FeatureRegistry.isEnabled("debug_mode").toString(),
                "PUBLIC_HOME" to context.getExternalFilesDir(null)?.absolutePath.orEmpty(),
                "HOME" to
                    if (Settings.sandbox) {
                        "/home"
                    } else {
                        sandboxHomeDir(context).absolutePath
                    },
                "PROMPT_DIRTRIM" to "2",
                "SANDBOX" to Settings.sandbox.toString(),
                "LOCAL" to localDir(context).absolutePath,
                "PRIVATE_DIR" to context.filesDir.parentFile!!.absolutePath,
                "EXT_HOME" to sandboxHomeDir(context).absolutePath,
                "LD_LIBRARY_PATH" to localLibDir(context).absolutePath,
                "TMP_DIR" to getTempDir().absolutePath,
                "TMPDIR" to getTempDir().absolutePath,
                "TZ" to TimeZone.getDefault().id,
                "DOTNET_GCHeapHardLimit" to "1C0000000",
                "SOURCE_DIR" to context.applicationInfo.sourceDir,
                "TERMUX_X11_SOURCE_DIR" to getSourceDirOfPackage(application!!, "com.termux.x11").orEmpty(),
                "DISPLAY" to ":1",
                "XDG_RUNTIME_DIR" to "/tmp/xdg",
                "LIBGL_ALWAYS_SOFTWARE" to "1",
                "MESA_GL_VERSION_OVERRIDE" to "3.3",
                "SDL_AUDIODRIVER" to "dummy",
                "ALSOFT_DRIVERS" to "null",
                "SDL_VIDEODRIVER" to "x11",
                "MOZ_DISABLE_CONTENT_SANDBOX" to "1",
                "MOZ_DISABLE_SOCKET_PROCESS_SANDBOX" to "1",
                "MOZ_DISABLE_GMP_SANDBOX" to "1",
                "MOZ_DISABLE_RDD_SANDBOX" to "1",
                "MOZ_ENABLE_WAYLAND" to "0",
                "NO_AT_BRIDGE" to "1",
                "GTK_A11Y" to "none",
                "QV4_FORCE_INTERPRETER" to "1",
                "QTWEBENGINE_DISABLE_SANDBOX" to "1",
                "QT_QUICK_BACKEND" to "software",
                "QT_XCB_GL_INTEGRATION" to "none",
            )
        runCatching {
            File(localDir(context), "sandbox/tmp/xdg").apply {
                mkdirs()
                setReadable(true, true)
                setWritable(true, true)
                setExecutable(true, true)
            }
            val man6 = File(localDir(context), "sandbox/usr/share/man/man6")
            if (File(localDir(context), "sandbox/usr").isDirectory) {
                man6.mkdirs()
                File(man6, "love-11.5.6.gz").apply { if (!exists()) createNewFile() }
            }
            val aptConfDir = File(localDir(context), "sandbox/etc/apt/apt.conf.d")
            if (aptConfDir.isDirectory) {
                val conf = File(aptConfDir, "00-armacy-proot")
                if (!conf.exists()) {
                    conf.writeText("APT::Sandbox::User \"root\";\n")
                }
            }
        }

        listOf(
                "ANDROID_ART_ROOT",
                "ANDROID_DATA",
                "ANDROID_I18N_ROOT",
                "ANDROID_ROOT",
                "ANDROID_RUNTIME_ROOT",
                "ANDROID_TZDATA_ROOT",
                "BOOTCLASSPATH",
                "DEX2OATBOOTCLASSPATH",
                "EXTERNAL_STORAGE",
            )
            .forEach { env[it] = System.getenv(it).orEmpty() }

        when (Settings.seccomp_mode) {
            "yes" -> env["SECCOMP"] = "1"
            "no" -> env["PROOT_NO_SECCOMP"] = "1"
        }

        // sandbox.sh builds its own proot args and never runs getDefaultBindings(),
        // so hand it the user's custom binds here. Newline-separated entries of
        // "outside" or "outside:inside"; the script drops missing sources.
        env["CUSTOM_BINDS"] =
            UserBindings.decode(Settings.custom_bindings).joinToString("\n") { binding ->
                if (binding.inside.isNullOrBlank()) binding.outside else "${binding.outside}:${binding.inside}"
            }

        val loader32 = "$nativeLibDir/libloader32.so"
        if (File(loader32).exists()) {
            env["PROOT_LOADER_32"] = loader32
        }

        env["PROOT_TMP_DIR"] = prootTmpDir

        return env
    }
}
