package dev.omalauncher

import android.app.Application
import com.rk.file.sandboxHomeDir
import com.rk.resources.Res
import dev.omalauncher.widgets.render.ShaderGuard
import java.io.File

object App {
    val context: Application? get() = Res.application
    internal val shaderGuard: ShaderGuard by lazy {
        ShaderGuard(
            file = File(sandboxHomeDir(), ".cache/shader_guard.json"),
            system = "armacy",
            pid = android.os.Process.myPid(),
            crashedInNativeCode = { false },
        )
    }
}
