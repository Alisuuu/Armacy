package com.rk.terminal

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.system.Os
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.rk.file.sandboxDir
import com.rk.theme.OmarchyTokens
import com.termux.x11.CmdEntryPoint
import com.termux.x11.LorieView
import com.termux.x11.MainActivity
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

object EmbeddedX11Server {
    @Volatile
    private var entryPoint: CmdEntryPoint? = null

    @Volatile
    private var started = false

    @Synchronized
    fun ensureStarted(context: Context): CmdEntryPoint? {
        if (started && entryPoint != null) return entryPoint
        return runCatching {
            val tmpDir = File(sandboxDir(), "tmp").apply { mkdirs() }
            Os.setenv("TMPDIR", tmpDir.absolutePath, true)
            val xkbDir = File(sandboxDir(), "usr/share/X11/xkb")
            if (xkbDir.isDirectory) {
                Os.setenv("XKB_CONFIG_ROOT", xkbDir.absolutePath, false)
            }
            CmdEntryPoint.ctx = context.applicationContext
            val ht = android.os.HandlerThread("XlorieServer").apply { start() }
            val latch = java.util.concurrent.CountDownLatch(1)
            var result: CmdEntryPoint? = null
            android.os.Handler(ht.looper).post {
                runCatching {
                    val ep = CmdEntryPoint()
                    if (ep.start(arrayOf(":1", "-ac", "-listen", "tcp"))) {
                        entryPoint = ep
                        MainActivity.activeEntryPoint = ep
                        started = true
                        result = ep
                    }
                }
                latch.countDown()
            }
            latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
            result
        }.getOrNull()
    }

    fun connectView(view: LorieView): Boolean {
        val ep = entryPoint ?: return false
        return runCatching {
            val pfd = ep.getXConnection() ?: return false
            view.connect(pfd.detachFd())
            true
        }.getOrDefault(false)
    }
}

/**
 * Display X11 nativo embutido no Armacy via libXlorie.so + LorieView (Termux:X11).
 * Fullscreen por padrão para máximo aproveitamento de tela.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun NativeDisplayView(
    displayNum: Int = 1,
    appTitle: String = "x11 :$displayNum",
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var statusMsg by remember(displayNum, appTitle) { mutableStateOf("$appTitle (:$displayNum)...") }
    var isConnected by remember(displayNum) { mutableStateOf(false) }
    var directTouch by remember { mutableStateOf(true) }
    var lorieRef by remember(displayNum) { mutableStateOf<LorieView?>(null) }
    val bridge = remember(displayNum) {
        MainActivity(context).apply {
            windowBridge =
                object : MainActivity.X11WindowBridge {
                    override fun windowChanged(surface: android.view.Surface?) {
                        X11ProcessPool.getProxy(displayNum)?.windowChanged(surface)
                    }

                    override fun cursorWindowChanged(surface: android.view.Surface?) {
                        X11ProcessPool.getProxy(displayNum)?.cursorWindowChanged(surface)
                    }
                }
        }
    }

    LaunchedEffect(displayNum) {
        val proxy = X11ProcessPool.ensureStarted(context, displayNum)
        var ok = false
        if (proxy != null) {
            for (attempt in 0 until 20) {
                val v = lorieRef
                val pfd = if (v != null) withContext(Dispatchers.IO) { proxy.getXConnection() } else null
                if (v != null && pfd != null) {
                    v.connect(pfd.detachFd())
                    v.sendSurface()
                    v.requestLayout()
                    ok = true
                    break
                }
                delay(150)
            }
        }
        isConnected = ok
        statusMsg = if (ok) "$appTitle (:$displayNum)" else "$appTitle (:$displayNum aguardando)"
    }

    DisposableEffect(directTouch, displayNum) {
        bridge.prefs.touchMode.put(if (directTouch) "2" else "1")
        lorieRef?.let { bridge.mInputHandler?.reloadPreferences(bridge.prefs) }
        onDispose {}
    }

    DisposableEffect(displayNum) {
        onDispose {
            X11ProcessPool.getProxy(displayNum)?.windowChanged(null)
        }
    }

    @Composable
    fun ControlPills() {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Surface(
                onClick = { directTouch = !directTouch },
                shape = OmarchyTokens.TagShape,
                color = if (!directTouch) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg.copy(alpha = 0.85f),
                border = OmarchyTokens.windowBorder(!directTouch),
            ) {
                Text(
                    text = if (directTouch) "touch" else "pad",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (directTouch) OmarchyTokens.Cyan else OmarchyTokens.Yellow,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Surface(
                onClick = {
                    lorieRef?.let { v ->
                        v.requestFocus()
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        imm?.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
                    }
                },
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.WindowBg.copy(alpha = 0.85f),
                border = OmarchyTokens.windowBorder(false),
            ) {
                Text(
                    text = "kbd",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    color = OmarchyTokens.TextSecondary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(Color.Transparent)) {
        Surface(
            color = OmarchyTokens.BarBg,
            border = OmarchyTokens.SubtleBorder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = statusMsg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isConnected) OmarchyTokens.Green else OmarchyTokens.Yellow,
                    modifier = Modifier.weight(1f),
                )
                ControlPills()
            }
        }

        // Superfície nativa LorieView ocupando 100% da área disponível
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Transparent),
        ) {
            androidx.compose.runtime.key(displayNum) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        LorieView(bridge, null).apply {
                            layoutParams =
                                ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                            bridge.attachLorieView(this)
                            setOnTouchListener { _, ev ->
                                requestFocus()
                                bridge.handleTouch(ev)
                            }
                            setOnKeyListener { _, _, ev ->
                                bridge.handleKey(ev)
                            }
                            lorieRef = this
                        }
                    },
                )
            }
        }
    }
}
