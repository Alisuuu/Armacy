package dev.omalauncher.widgets.render

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.rk.exec.ubuntuProcess
import dev.omalauncher.widgets.lang.Action
import dev.omalauncher.widgets.lang.Env
import dev.omalauncher.widgets.lang.SceneKernel
import dev.omalauncher.widgets.runtime.OwlBrowserState
import dev.omalauncher.widgets.runtime.OwlTerminalState
import dev.omalauncher.widgets.runtime.WidgetInstance
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun pullToRefresh(action: Action, env: Env, inst: WidgetInstance): Modifier =
    Modifier.pointerInput(action, env, inst) {
        var acc = 0f
        var triggered = false
        detectVerticalDragGestures(
            onDragStart = {
                acc = 0f
                triggered = false
            },
            onDragEnd = {
                acc = 0f
                triggered = false
            },
            onDragCancel = {
                acc = 0f
                triggered = false
            },
            onVerticalDrag = { _, dragAmount ->
                if (!triggered && dragAmount > 0f) {
                    acc += dragAmount
                    if (acc >= 96f) {
                        triggered = true
                        inst.guarded("onPull") {
                            inst.budget.run { action.run(env, emptyList()) }
                        }
                    }
                }
            },
        )
    }

object NativeKernel {
    private val loaded: Boolean =
        runCatching {
            System.loadLibrary("scene_kernel")
            true
        }.getOrDefault(false)

    @JvmStatic external fun nativeCreate(): Long
    @JvmStatic external fun nativeDestroy(ptr: Long)
    @JvmStatic external fun nativeReset(ptr: Long)
    @JvmStatic external fun nativeAdd(
        ptr: Long,
        v: FloatArray,
        color: Int,
        flags: Int,
        texIndex: Int,
        triangles: Int,
        points: FloatArray,
        tris: IntArray,
        faceNormals: FloatArray,
        cornerNormals: FloatArray?,
        uvs: FloatArray?,
        colorIndex: IntArray?,
        palette: IntArray?,
        planes: FloatArray?,
        nodes: IntArray?,
        ex: Float,
        ey: Float,
        ez: Float,
    ): Int

    @JvmStatic external fun nativeFinish(
        ptr: Long,
        verts: FloatArray,
        texs: FloatArray,
        colors: IntArray,
        batches: IntArray,
    ): Int

    fun create(): SceneKernel? {
        if (!loaded) return null
        val ptr = nativeCreate()
        if (ptr == 0L) return null
        return object : SceneKernel {
            override fun reset() = nativeReset(ptr)

            override fun add(
                v: FloatArray,
                color: Int,
                flags: Int,
                texIndex: Int,
                triangles: Int,
                points: FloatArray,
                tris: IntArray,
                faceNormals: FloatArray,
                cornerNormals: FloatArray?,
                uvs: FloatArray?,
                colorIndex: IntArray?,
                palette: IntArray?,
                planes: FloatArray?,
                nodes: IntArray?,
                ex: Float,
                ey: Float,
                ez: Float,
            ): Int =
                nativeAdd(
                    ptr, v, color, flags, texIndex, triangles, points, tris,
                    faceNormals, cornerNormals, uvs, colorIndex, palette, planes, nodes, ex, ey, ez,
                )

            override fun finish(
                verts: FloatArray,
                texs: FloatArray,
                colors: IntArray,
                batches: IntArray,
            ): Int = nativeFinish(ptr, verts, texs, colors, batches)

            protected fun finalize() {
                nativeDestroy(ptr)
            }
        }
    }
}

@Composable
fun TerminalView(state: Any?, modifier: Modifier = Modifier) {
    val termState = state as? OwlTerminalState
    val lines = remember(termState) { mutableStateListOf<String>() }
    val listState = rememberLazyListState()
    var inputCmd by remember(termState) { mutableStateOf("") }
    var activeProc by remember(termState) { mutableStateOf<Process?>(null) }
    var writer by remember(termState) { mutableStateOf<BufferedWriter?>(null) }

    LaunchedEffect(termState) {
        val cmd = termState?.command?.takeIf { it.isNotBlank() } ?: "/bin/bash"
        withContext(Dispatchers.IO) {
            try {
                val p = ubuntuProcess(command = listOf("/bin/bash", "-c", cmd))
                activeProc = p
                writer = BufferedWriter(OutputStreamWriter(p.outputStream))
                val outThread = Thread {
                    runCatching {
                        p.inputStream.bufferedReader().forEachLine { line ->
                            lines.add(line)
                            if (lines.size > 500) lines.removeAt(0)
                        }
                    }
                }
                val errThread = Thread {
                    runCatching {
                        p.errorStream.bufferedReader().forEachLine { line ->
                            lines.add(line)
                            if (lines.size > 500) lines.removeAt(0)
                        }
                    }
                }
                outThread.start()
                errThread.start()
                p.waitFor()
                outThread.join(1000)
                errThread.join(1000)
            } catch (t: Throwable) {
                lines.add("error: ${t.message}")
            }
        }
    }

    DisposableEffect(termState) {
        onDispose {
            runCatching { writer?.close() }
            runCatching { activeProc?.destroyForcibly() }
        }
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            runCatching { listState.scrollToItem(lines.lastIndex) }
        }
    }

    val fs = (termState?.fontSize?.toFloat() ?: 11f).coerceIn(8f, 22f).sp
    Column(
        modifier = modifier.background(Color(0xFF0D0F14)).padding(6.dp),
    ) {
        SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(lines) { line ->
                    Text(
                        text = line,
                        color = Color(0xFFC0CAF5),
                        fontFamily = FontFamily.Monospace,
                        fontSize = fs,
                    )
                }
            }
        }
        if (writer != null) {
            BasicTextField(
                value = inputCmd,
                onValueChange = { inputCmd = it },
                singleLine = true,
                textStyle = TextStyle(color = Color(0xFF7DCFFF), fontFamily = FontFamily.Monospace, fontSize = fs),
                cursorBrush = SolidColor(Color(0xFF7AA2F7)),
                modifier = Modifier.fillMaxWidth().background(Color(0xFF161822)).padding(horizontal = 6.dp, vertical = 4.dp),
                keyboardActions =
                    androidx.compose.foundation.text.KeyboardActions(
                        onDone = {
                            val txt = inputCmd
                            inputCmd = ""
                            lines.add("$ $txt")
                            Thread {
                                runCatching {
                                    writer?.write(txt + "\n")
                                    writer?.flush()
                                }
                            }.start()
                        },
                    ),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserView(
    state: Any?,
    modifier: Modifier = Modifier,
    onTitle: ((String) -> Unit)? = null,
    onNavigate: ((String) -> Unit)? = null,
    onProgress: ((Double) -> Unit)? = null,
) {
    val browserState = state as? OwlBrowserState
    if (browserState == null) {
        Box(modifier = modifier)
        return
    }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = browserState.js
                settings.domStorageEnabled = browserState.js
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.textZoom = (browserState.zoom * 100.0).toInt().coerceIn(50, 250)
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                webViewClient =
                    object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            url?.let { onNavigate?.invoke(it) }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            url?.let { onNavigate?.invoke(it) }
                            view?.title?.let { onTitle?.invoke(it) }
                        }
                    }
                webChromeClient =
                    object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            title?.let { onTitle?.invoke(it) }
                        }

                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            onProgress?.invoke(newProgress / 100.0)
                        }
                    }
                browserState.webView = this
                loadUrl(browserState.url)
            }
        },
        update = { wv ->
            browserState.webView = wv
            wv.settings.javaScriptEnabled = browserState.js
            wv.settings.textZoom = (browserState.zoom * 100.0).toInt().coerceIn(50, 250)
            if (wv.url != browserState.url && browserState.url.isNotBlank()) {
                wv.loadUrl(browserState.url)
            }
        },
    )
}
