package com.rk.terminal

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.BatteryManager
import android.os.Bundle
import android.os.FileObserver
import android.os.StatFs
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import com.rk.exec.ubuntuProcess
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.exec.ShellUtils
import com.rk.file.sandboxHomeDir
import com.rk.theme.OmarchyTokens
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Budget
import dev.omalauncher.widgets.lang.Col
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.Env
import dev.omalauncher.widgets.lang.Global
import dev.omalauncher.widgets.lang.Host
import dev.omalauncher.widgets.lang.Json
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.PersistedValues
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.TriggerKind
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.render.WidgetContent
import dev.omalauncher.widgets.render.WidgetScreen
import dev.omalauncher.widgets.runtime.WidgetInstance
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CertificatePinner
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

data class OwlWidget(
    val file: File,
    val name: String,
    val sizeSpec: String = "3x1",
    val program: Program? = null,
    val parseError: String? = null,
)

object OwlWidgetEngine {
    fun widgetDirs(): List<File> =
        listOf(
            File(sandboxHomeDir(), ".config/omarchy-widgets"),
            File(sandboxHomeDir(), ".config/omalauncher/widgets"),
            File(sandboxHomeDir(), ".config/omarchy/widgets"),
            File(sandboxHomeDir(), ".config/armacy/widgets"),
        )

    fun loadWidgets(): List<OwlWidget> {
        val result = mutableListOf<OwlWidget>()
        val seenNames = mutableSetOf<String>()

        widgetDirs()
            .filter { it.isDirectory }
            .flatMap { dir ->
                val direct =
                    dir.listFiles { f -> f.isFile && f.extension.equals("owl", ignoreCase = true) }?.toList()
                        ?: emptyList()
                val nested =
                    dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.flatMap { sub ->
                        val preferred = sub.resolve("widget.owl").takeIf { it.isFile }
                        if (preferred != null) listOf(preferred)
                        else sub.listFiles { f -> f.isFile && f.extension.equals("owl", ignoreCase = true) }?.toList()
                            ?: emptyList()
                    } ?: emptyList()
                direct + nested
            }
            .sortedBy { it.nameWithoutExtension.lowercase(Locale.ROOT) }
            .forEach { file ->
                val parsed = compileOwlFile(file)
                if (seenNames.add(parsed.name.lowercase(Locale.ROOT))) {
                    result.add(parsed)
                }
            }

        val jsonDirs =
            listOf(
                File(sandboxHomeDir(), ".config/armacy/widgets"),
                File(sandboxHomeDir(), ".config/armacy/apps"),
            )
        jsonDirs
            .filter { it.isDirectory }
            .flatMap { dir ->
                dir.listFiles { f -> f.isFile && f.extension.equals("json", ignoreCase = true) }?.toList()
                    ?: emptyList()
            }
            .forEach { file ->
                runCatching {
                    val obj = JSONObject(file.readText())
                    val name = obj.optString("name").trim()
                    val exec = obj.optString("exec").trim()
                    val type = obj.optString("type", "tui").trim().lowercase(Locale.ROOT)
                    val intervalSec = obj.optLong("interval", 15L).coerceAtLeast(2L)
                    val isWidgetDir = file.parentFile?.name == "widgets"
                    if (name.isNotEmpty() && exec.isNotEmpty() && (type == "widget" || isWidgetDir)) {
                        if (seenNames.add(name.lowercase(Locale.ROOT))) {
                            val escaped = exec.replace("\\", "\\\\").replace("\"", "\\\"")
                            val syntheticOwl =
                                """
                                widget "$name" {
                                  size: 3x1
                                  source out = cmd("$escaped") every ${intervalSec}s
                                  Column {
                                    Text { text: out ?? "..." }
                                  }
                                }
                                """.trimIndent()
                            val prog = Compiler.compile(syntheticOwl)
                            result.add(OwlWidget(file = file, name = name, sizeSpec = "3x1", program = prog))
                        }
                    }
                }
            }

        return result.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun compileOwlFile(file: File): OwlWidget {
        val raw = runCatching { file.readText() }.getOrElse { err ->
            return OwlWidget(file = file, name = file.nameWithoutExtension, parseError = err.message ?: "Read error")
        }
        return runCatching {
            val prog = Compiler.compile(raw)
            val sizeSpec = prog.size?.let { "${it.first}x${it.second}" } ?: "3x1"
            OwlWidget(file = file, name = prog.name.ifBlank { file.nameWithoutExtension }, sizeSpec = sizeSpec, program = prog)
        }.getOrElse { err ->
            val msg = err.message ?: "OWL compile error"
            logWidgetError(file.nameWithoutExtension, msg)
            OwlWidget(file = file, name = file.nameWithoutExtension, parseError = msg)
        }
    }

    fun logWidgetError(widgetName: String, errorText: String) {
        runCatching {
            val errDir = File(sandboxHomeDir(), ".config/omarchy-widgets/.errors")
            errDir.mkdirs()
            val slug = widgetName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]"), "-")
            File(errDir, "$slug.txt").writeText(errorText)
        }
    }
}

private class ArmacyOwlHost(
    private val slotList: MutableList<Value>,
    private val onCommandAction: (String, List<Value>) -> Unit,
) : Host {
    private val startMs = System.currentTimeMillis()
    override val budget: Budget = Budget()
    @Volatile var tileWidthDp: Double = 320.0
    @Volatile var tileHeightDp: Double = 120.0
    @Volatile var tileCols: Double = 3.0
    @Volatile var tileRows: Double = 2.0

    override fun tile(name: String): Value =
        when (name.trim().lowercase(Locale.ROOT)) {
            "unit" -> Num((tileWidthDp / (tileCols.coerceAtLeast(1.0) * 100.0)).coerceIn(0.85, 1.4))
            "width", "w", "screenwidth" -> Num(tileWidthDp)
            "height", "h", "screenheight" -> Num(tileHeightDp)
            "cols" -> Num(tileCols)
            "rows" -> Num(tileRows)
            else -> Null
        }

    override fun read(slot: Int): Value = slotList.getOrElse(slot) { Null }

    override fun write(slot: Int, value: Value) {
        while (slotList.size <= slot) slotList.add(Null)
        slotList[slot] = value
    }

    override fun theme(name: String): Int? {
        val c =
            when (name.trim().lowercase(Locale.ROOT)) {
                "accent", "blue" -> OmarchyTokens.Blue
                "green", "ok", "success" -> OmarchyTokens.Green
                "cyan" -> OmarchyTokens.Cyan
                "mauve", "purple" -> OmarchyTokens.Mauve
                "yellow", "amber", "warn", "warning" -> OmarchyTokens.Yellow
                "red", "error", "danger" -> OmarchyTokens.Red
                "muted", "dim" -> OmarchyTokens.TextMuted
                "secondary", "sublight" -> OmarchyTokens.TextSecondary
                "foreground", "primary", "light" -> OmarchyTokens.TextPrimary
                "background", "surface" -> OmarchyTokens.WindowBg
                "border" -> OmarchyTokens.BorderSubtle
                else -> null
            }
        return c?.toArgb()
    }

    override fun time(): Double = (System.currentTimeMillis() - startMs) / 1000.0

    override fun act(name: String, args: List<Value>) {
        onCommandAction(name, args)
    }

    override fun runInto(command: String, slot: Int) {
        onCommandAction("__run_into__", listOf(Str(command), Num(slot.toDouble())))
    }
}

private val owlHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
}

private fun buildPinnedClient(url: String, pin: String?): OkHttpClient {
    if (pin.isNullOrBlank()) return owlHttpClient
    val host = runCatching { URL(url).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: return owlHttpClient
    val formattedPin = if (pin.startsWith("sha256/")) pin else "sha256/$pin"
    return owlHttpClient.newBuilder()
        .certificatePinner(CertificatePinner.Builder().add(host, formattedPin).build())
        .build()
}

@Composable
private fun rememberOwlInstance(
    key: String,
    name: String,
    prog: Program,
    runtimeErrors: MutableMap<String, String>,
    onRefreshRequest: () -> Unit,
    onOpenScreen: (() -> Unit)? = null,
    onDismissRunner: (() -> Unit)? = null,
    wsSockets: MutableMap<Int, WebSocket> = remember(key) { ConcurrentHashMap() },
): WidgetInstance {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var instRef: WidgetInstance? = null
    var pendingPickSlot by remember(key) { mutableIntStateOf(-1) }

    val singleImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val slot = pendingPickSlot
            pendingPickSlot = -1
            if (slot >= 0 && uri != null) {
                scope.launch(Dispatchers.IO) {
                    val savedPath =
                        runCatching {
                            val dir = File(sandboxHomeDir(), ".cache/owl-picked").apply { mkdirs() }
                            val mime = context.contentResolver.getType(uri).orEmpty()
                            val ext = when {
                                mime.contains("gif") -> "gif"
                                mime.contains("webp") -> "webp"
                                mime.contains("png") -> "png"
                                else -> "jpg"
                            }
                            val dst = File(dir, "pick_${System.currentTimeMillis()}.$ext")
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                dst.outputStream().use { out -> input.copyTo(out) }
                            }
                            if (dst.isFile && dst.length() > 0L) dst.absolutePath else uri.toString()
                        }.getOrDefault(uri.toString())
                    withContext(Dispatchers.Main) {
                        instRef?.write(slot, Str(savedPath))
                    }
                }
            }
        }
    val multiImagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            val slot = pendingPickSlot
            pendingPickSlot = -1
            if (slot >= 0 && uris.isNotEmpty()) {
                scope.launch(Dispatchers.IO) {
                    val dir = File(sandboxHomeDir(), ".cache/owl-picked").apply { mkdirs() }
                    val paths =
                        uris.mapIndexed { i, uri ->
                            runCatching {
                                val mime = context.contentResolver.getType(uri).orEmpty()
                                val ext = when {
                                    mime.contains("gif") -> "gif"
                                    mime.contains("webp") -> "webp"
                                    mime.contains("png") -> "png"
                                    else -> "jpg"
                                }
                                val dst = File(dir, "pick_${System.currentTimeMillis()}_$i.$ext")
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    dst.outputStream().use { out -> input.copyTo(out) }
                                }
                                if (dst.isFile && dst.length() > 0L) dst.absolutePath else uri.toString()
                            }.getOrDefault(uri.toString())
                        }
                    withContext(Dispatchers.Main) {
                        instRef?.write(slot, Lst(paths.map { Str(it) }))
                    }
                }
            }
        }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            onRefreshRequest()
        }

    var pendingBridgeDeferred by remember(key) { mutableStateOf<kotlinx.coroutines.CompletableDeferred<List<android.net.Uri>>?>(null) }
    val bridgeFilePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            pendingBridgeDeferred?.complete(uris)
            pendingBridgeDeferred = null
        }

    DisposableEffect(context) {
        OwlPhoneBridge.ensureStarted(context)
        val pickerHandler: (kotlinx.coroutines.CompletableDeferred<List<android.net.Uri>>) -> Unit = { def ->
            pendingBridgeDeferred?.cancel()
            pendingBridgeDeferred = def
            bridgeFilePicker.launch("*/*")
        }
        OwlPhoneBridge.activePicker = pickerHandler
        onDispose {
            if (OwlPhoneBridge.activePicker === pickerHandler) {
                OwlPhoneBridge.activePicker = null
            }
            pendingBridgeDeferred?.cancel()
            pendingBridgeDeferred = null
        }
    }

    val speechSlots = remember(prog) {
        prog.globals.mapIndexedNotNull { idx, g ->
            if (g is Global.Source && g.kind.equals("android.speech", ignoreCase = true)) idx else null
        }
    }
    var speechRecognizer by remember(key) { mutableStateOf<SpeechRecognizer?>(null) }
    var speechListening by remember(key) { mutableStateOf(false) }

    fun writeSpeechState(listening: Boolean, text: String, partial: String = "", finalText: String = "", error: String = "") {
        speechListening = listening
        val v = Obj(
            mapOf(
                "listening" to Bool(listening),
                "text" to Str(text),
                "partial" to Str(partial),
                "final" to Str(finalText),
                "error" to Str(error),
            ),
        )
        speechSlots.forEach { slot -> instRef?.write(slot, v) }
    }

    fun handleSpeechCommand(cmd: String) {
        when (cmd) {
            "stop" -> {
                speechRecognizer?.stopListening()
                writeSpeechState(listening = false, text = "")
            }
            "cancel" -> {
                speechRecognizer?.cancel()
                writeSpeechState(listening = false, text = "")
            }
            "toggle" -> {
                if (speechListening) handleSpeechCommand("stop") else handleSpeechCommand("start")
            }
            "start" -> {
                val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (!hasAudio) {
                    permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    return
                }
                if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                    writeSpeechState(listening = false, text = "", error = "speech unavailable")
                    return
                }
                val sr = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { speechRecognizer = it }
                sr.setRecognitionListener(
                    object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            writeSpeechState(listening = true, text = "")
                        }

                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            speechListening = false
                        }

                        override fun onError(error: Int) {
                            writeSpeechState(listening = false, text = "", error = "speech error $error")
                        }

                        override fun onResults(results: Bundle?) {
                            val txt = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            writeSpeechState(listening = false, text = txt, finalText = txt)
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val txt = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                            writeSpeechState(listening = true, text = txt, partial = txt)
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    },
                )
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                }
                sr.startListening(intent)
            }
        }
    }

    DisposableEffect(key) {
        onDispose {
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
    }

    val inst =
        remember(key, prog) {
            WidgetInstance(
                program = prog,
                onActCallback = { actionName, args ->
                    executeOwlAction(
                        context = context,
                        scope = scope,
                        instProvider = { instRef },
                        prog = prog,
                        actionName = actionName,
                        args = args,
                        onRefreshRequest = onRefreshRequest,
                        onOpenScreen = onOpenScreen,
                        onDismissRunner = onDismissRunner,
                        onRequestPermissions = { perms -> permissionLauncher.launch(perms) },
                        onSpeechAction = { cmd -> scope.launch(Dispatchers.Main) { handleSpeechCommand(cmd) } },
                    )
                },
                onRunIntoCallback = { command, slot ->
                    if (command.isNotBlank()) {
                        scope.launch(Dispatchers.IO) {
                            val res = ShellUtils.runUbuntu("/bin/bash", "-c", command, timeoutSeconds = 60)
                            withContext(Dispatchers.Main) {
                                if (res.exitCode != 0 && res.error.isNotBlank()) {
                                    runtimeErrors["run"] = res.error.take(160)
                                }
                                instRef?.write(slot, Str(res.output))
                                onRefreshRequest()
                            }
                        }
                    }
                },
                onPostCallback = { url, body, headers, slot, method, pin ->
                    scope.launch(Dispatchers.IO) {
                        var code = -1
                        var ok = false
                        var outTxt = ""
                        var errTxt = ""
                        runCatching {
                            val client = buildPinnedClient(url, pin)
                            val json = if (body is Obj || body is Lst) Json.write(body) else null
                            val bytes = (json ?: if (body == Null) "" else body.toString()).toByteArray()
                            val contentType =
                                headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
                                    ?: if (json != null) "application/json; charset=utf-8" else "text/plain; charset=utf-8"
                            val reqBody =
                                if (method.equals("GET", true) || method.equals("HEAD", true)) null
                                else bytes.toRequestBody(contentType.toMediaType())
                            val reqBuilder = Request.Builder().url(url).method(method.uppercase(Locale.ROOT), reqBody)
                            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
                            client.newCall(reqBuilder.build()).execute().use { resp ->
                                code = resp.code
                                ok = resp.isSuccessful
                                outTxt = resp.body.string()
                                if (!ok) errTxt = resp.message.ifBlank { "HTTP $code" }
                            }
                        }.onFailure { t ->
                            errTxt = t.message ?: "network error"
                        }
                        withContext(Dispatchers.Main) {
                            if (!ok && slot == null && errTxt.isNotBlank()) {
                                runtimeErrors["post"] = errTxt
                            }
                            if (slot != null) {
                                val outVal = if (outTxt.isEmpty()) Null else Json.parseOrText(outTxt)
                                instRef?.write(
                                    slot,
                                    Obj(
                                        mapOf(
                                            "code" to Num(code.toDouble()),
                                            "ok" to Bool(ok),
                                            "out" to outVal,
                                            "err" to Str(errTxt),
                                        ),
                                    ),
                                )
                            }
                            if (ok) onRefreshRequest()
                        }
                    }
                },
                onPasteIntoCallback = { slot ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    val txt = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    instRef?.write(slot, Str(txt))
                },
                onShortcutsIntoCallback = { keyArg, slot ->
                    val apps = readInstalledAppsValue(context) as? Lst
                    val filtered =
                        if (keyArg.isBlank() || apps == null) apps ?: Lst(emptyList())
                        else Lst(apps.items.filter { it.toString().contains(keyArg, ignoreCase = true) })
                    instRef?.write(slot, filtered)
                },
                onPickImagesIntoCallback = { slot, many ->
                    pendingPickSlot = slot
                    if (many) multiImagePicker.launch("image/*") else singleImagePicker.launch("image/*")
                },
                onSendCallback = { slot, message ->
                    val ws = wsSockets[slot]
                    val payload = Json.write(message) ?: message.toString()
                    if (ws != null) {
                        ws.send(payload)
                    } else {
                        instRef?.write(slot, message)
                    }
                },
                onReportError = { msg ->
                    runtimeErrors["runtime"] = msg
                    OwlWidgetEngine.logWidgetError(name, msg)
                },
            )
        }
    instRef = inst
    return inst
}

@Composable
private fun BindOwlSources(
    key: String,
    name: String,
    prog: Program,
    inst: WidgetInstance,
    refreshNonce: Int,
    runtimeErrors: MutableMap<String, String>,
    wsSockets: MutableMap<Int, WebSocket> = remember(key) { ConcurrentHashMap() },
) {
    val context = LocalContext.current
    val sampledBuffers = remember(key) { mutableMapOf<Int, MutableList<Value>>() }
    val rootEnv = inst.root

    val persistFile = remember(key) {
        File(sandboxHomeDir(), ".cache/owl-state/${key.hashCode().toUInt().toString(16)}.json")
    }
    val persistedSlots = remember(prog) { PersistedValues.slots(prog) }

    LaunchedEffect(key, prog) {
        inst.globalsInitialized = false
        while (inst.slots.size < prog.globals.size + 8) inst.slots.add(Null)
        val restored =
            withContext(Dispatchers.IO) {
                if (persistedSlots.isNotEmpty() && persistFile.isFile) {
                    runCatching {
                        PersistedValues.decode(prog, persistFile.readText(), System.currentTimeMillis() / 1000.0)
                    }.getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
            }
        withContext(Dispatchers.Default) {
            prog.globals.forEachIndexed { idx, g ->
                when (g) {
                    is Global.State -> {
                        val v = restored[idx] ?: runCatching { inst.budget.eval(g.init, rootEnv) }.getOrDefault(Null)
                        withContext(Dispatchers.Main) { inst.write(idx, v) }
                    }
                    is Global.Sampled -> {
                        restored[idx]?.let { v ->
                            withContext(Dispatchers.Main) { inst.write(idx, v) }
                        }
                    }
                    is Global.Asset -> withContext(Dispatchers.Main) { inst.write(idx, g.value) }
                    else -> {}
                }
            }
            prog.globals.forEachIndexed { idx, g ->
                if (g is Global.Let) {
                    val v = runCatching { inst.budget.eval(g.value, rootEnv) }.getOrDefault(Null)
                    withContext(Dispatchers.Main) { inst.write(idx, v) }
                }
            }
        }
        inst.globalsInitialized = true
    }

    if (persistedSlots.isNotEmpty()) {
        LaunchedEffect(key, prog) {
            snapshotFlow {
                if (!inst.globalsInitialized) null
                else persistedSlots.map { slot -> inst.read(slot) }
            }.collect { values ->
                if (values != null) {
                    val encoded = PersistedValues.encode(prog, values, System.currentTimeMillis() / 1000L)
                    withContext(Dispatchers.IO) {
                        runCatching {
                            persistFile.parentFile?.mkdirs()
                            persistFile.writeText(encoded)
                        }
                    }
                }
            }
        }
    }

    prog.triggers.forEachIndexed { tidx, tr ->
        when (tr.kind) {
            TriggerKind.EVERY -> {
                LaunchedEffect(key, tidx, refreshNonce) {
                    val sec = (runCatching { inst.budget.eval(tr.expr, rootEnv) as? Num }.getOrNull()?.v ?: 5.0).coerceAtLeast(0.016)
                    val intervalMs = (sec * 1000.0).toLong().coerceAtLeast(16L)
                    while (isActive) {
                        delay(intervalMs)
                        inst.guarded("every") {
                            inst.budget.run { tr.action.run(rootEnv, emptyList()) }
                        }
                    }
                }
            }
            TriggerKind.WHEN -> {
                LaunchedEffect(key, tidx, refreshNonce) {
                    var wasTrue = false
                    snapshotFlow {
                        runCatching { (inst.budget.eval(tr.expr, rootEnv) as? Bool)?.v == true }.getOrDefault(false)
                    }.collect { nowTrue ->
                        if (nowTrue && !wasTrue) {
                            inst.guarded("when") {
                                inst.budget.run { tr.action.run(rootEnv, emptyList()) }
                            }
                        }
                        wasTrue = nowTrue
                    }
                }
            }
            TriggerKind.ON -> {
                LaunchedEffect(key, tidx, refreshNonce) {
                    var initialized = false
                    var lastVal: Value = Null
                    snapshotFlow {
                        runCatching { inst.budget.eval(tr.expr, rootEnv) }.getOrDefault(Null)
                    }.collect { cur ->
                        if (!initialized) {
                            initialized = true
                            lastVal = cur
                            if (tr.first && cur != Null) {
                                inst.guarded("on") {
                                    inst.budget.run { tr.action.run(rootEnv, listOf(cur)) }
                                }
                            }
                        } else if (cur != lastVal) {
                            lastVal = cur
                            inst.guarded("on") {
                                inst.budget.run { tr.action.run(rootEnv, listOf(cur)) }
                            }
                        }
                    }
                }
            }
            TriggerKind.AT -> {
                LaunchedEffect(key, tidx, refreshNonce) {
                    var lastMinute = ""
                    while (isActive) {
                        val target = (runCatching { inst.budget.eval(tr.expr, rootEnv) as? Str }.getOrNull()?.v).orEmpty().trim()
                        val nowHm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                        if (target.isNotEmpty() && nowHm == target && lastMinute != nowHm) {
                            lastMinute = nowHm
                            inst.guarded("at") {
                                inst.budget.run { tr.action.run(rootEnv, emptyList()) }
                            }
                        }
                        delay(15_000L)
                    }
                }
            }
            TriggerKind.FRAME -> Unit
        }
    }

    prog.globals.forEachIndexed { idx, g ->
        if (g is Global.Source) {
            val kindLower = g.kind.lowercase(Locale.ROOT)
            if (kindLower == "android.motion") {
                DisposableEffect(key, idx, g.name) {
                    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
                    val display =
                        (context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager)
                            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                    val sensor =
                        sm?.let { m ->
                            listOf(
                                android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR,
                                android.hardware.Sensor.TYPE_GRAVITY,
                                android.hardware.Sensor.TYPE_ACCELEROMETER,
                            ).firstNotNullOfOrNull { m.getDefaultSensor(it) }
                        }
                    fun motionObj(available: Boolean, x: Double, y: Double, z: Double, spin: Double): Value {
                        val cx = x.coerceIn(-1.0, 1.0)
                        val cy = y.coerceIn(-1.0, 1.0)
                        val cz = z.coerceIn(-1.0, 1.0)
                        fun r(v: Double, s: Double) = kotlin.math.round(v * s) / s + 0.0
                        return Obj(
                            mapOf(
                                "available" to Bool(available),
                                "x" to Num(r(cx, 1000.0)),
                                "y" to Num(r(cy, 1000.0)),
                                "z" to Num(r(cz, 1000.0)),
                                "roll" to Num(r(Math.toDegrees(kotlin.math.asin(cx)), 10.0)),
                                "pitch" to Num(r(Math.toDegrees(kotlin.math.asin(cy)), 10.0)),
                                "spin" to Num(r(spin, 1.0)),
                            ),
                        )
                    }
                    if (sm == null || sensor == null) {
                        inst.write(idx, motionObj(false, 0.0, 0.0, 0.0, 0.0))
                        onDispose {}
                    } else {
                        inst.write(idx, motionObj(true, 0.0, 0.0, 1.0, 0.0))
                        val matrix = FloatArray(9)
                        var lastQ: DoubleArray? = null
                        var lastNs = 0L
                        var spinRate = 0.0
                        val listener =
                            object : android.hardware.SensorEventListener {
                                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                                    val v = event.values
                                    val rotation = display?.rotation ?: android.view.Surface.ROTATION_0
                                    val (upX, upY, upZ, spin) =
                                        if (event.sensor.type == android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR) {
                                            android.hardware.SensorManager.getRotationMatrixFromVector(matrix, v)
                                            val x = v[0].toDouble()
                                            val y = v[1].toDouble()
                                            val z = v[2].toDouble()
                                            val w = if (v.size > 3) v[3].toDouble() else kotlin.math.sqrt((1.0 - x * x - y * y - z * z).coerceAtLeast(0.0))
                                            val q = doubleArrayOf(x, y, z, w)
                                            val before = lastQ
                                            val dt = (event.timestamp - lastNs) / 1e9
                                            lastQ = q
                                            lastNs = event.timestamp
                                            if (before == null || dt <= 0.0 || dt > 0.5) {
                                                spinRate = 0.0
                                            } else {
                                                val dot = kotlin.math.abs(q[0] * before[0] + q[1] * before[1] + q[2] * before[2] + q[3] * before[3]).coerceAtMost(1.0)
                                                val now = Math.toDegrees(2.0 * kotlin.math.acos(dot)) / dt
                                                spinRate += (now - spinRate) * 0.3
                                            }
                                            listOf(matrix[6].toDouble(), matrix[7].toDouble(), matrix[8].toDouble(), spinRate)
                                        } else {
                                            listOf(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), 0.0)
                                        }
                                    val len = kotlin.math.sqrt(upX * upX + upY * upY + upZ * upZ)
                                    if (len < 1e-6) {
                                        inst.write(idx, motionObj(true, 0.0, 0.0, 0.0, spin))
                                    } else {
                                        val ux = upX / len
                                        val uy = upY / len
                                        val (sx, sy) =
                                            when (rotation) {
                                                android.view.Surface.ROTATION_90 -> -uy to ux
                                                android.view.Surface.ROTATION_180 -> -ux to -uy
                                                android.view.Surface.ROTATION_270 -> uy to -ux
                                                else -> ux to uy
                                            }
                                        inst.write(idx, motionObj(true, -sx, sy, upZ / len, spin))
                                    }
                                }

                                override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
                            }
                        sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME)
                        onDispose { sm.unregisterListener(listener) }
                    }
                }
            }
            if (kindLower == "android.acceleration") {
                DisposableEffect(key, idx, g.name) {
                    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
                    val display =
                        (context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager)
                            ?.getDisplay(android.view.Display.DEFAULT_DISPLAY)
                    val sensor =
                        sm?.let { m ->
                            listOf(
                                android.hardware.Sensor.TYPE_LINEAR_ACCELERATION,
                                android.hardware.Sensor.TYPE_ACCELEROMETER,
                            ).firstNotNullOfOrNull { m.getDefaultSensor(it) }
                        }
                    fun accelObj(available: Boolean, x: Double, y: Double, z: Double, shakes: Int): Value {
                        fun r(v: Double) = kotlin.math.round(v * 100.0) / 100.0 + 0.0
                        val force = kotlin.math.sqrt(x * x + y * y + z * z)
                        return Obj(
                            mapOf(
                                "available" to Bool(available),
                                "x" to Num(r(x)),
                                "y" to Num(r(y)),
                                "z" to Num(r(z)),
                                "force" to Num(r(force)),
                                "shakes" to Num(shakes.toDouble()),
                            ),
                        )
                    }
                    if (sm == null || sensor == null) {
                        inst.write(idx, accelObj(false, 0.0, 0.0, 0.0, 0))
                        onDispose {}
                    } else {
                        inst.write(idx, accelObj(true, 0.0, 0.0, 0.0, 0))
                        var gVec: DoubleArray? = null
                        var lastNs = 0L
                        var shakeCount = 0
                        val jolts = ArrayDeque<Long>()
                        var above = false
                        var quietUntil = 0L
                        val listener =
                            object : android.hardware.SensorEventListener {
                                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                                    var x = event.values[0].toDouble()
                                    var y = event.values[1].toDouble()
                                    var z = event.values[2].toDouble()
                                    if (sensor.type == android.hardware.Sensor.TYPE_ACCELEROMETER) {
                                        val dt = (event.timestamp - lastNs) / 1e9
                                        lastNs = event.timestamp
                                        val before = gVec
                                        if (before == null || dt <= 0.0 || dt > 0.5) {
                                            gVec = doubleArrayOf(x, y, z)
                                        } else {
                                            val keep = 0.18 / (0.18 + dt)
                                            before[0] = keep * before[0] + (1.0 - keep) * x
                                            before[1] = keep * before[1] + (1.0 - keep) * y
                                            before[2] = keep * before[2] + (1.0 - keep) * z
                                        }
                                        gVec?.let { gv ->
                                            x -= gv[0]
                                            y -= gv[1]
                                            z -= gv[2]
                                        }
                                    }
                                    val force = kotlin.math.sqrt(x * x + y * y + z * z)
                                    val ms = event.timestamp / 1_000_000L
                                    val jolt = force > 12.0 && !above
                                    above = force > 12.0
                                    if (jolt && ms >= quietUntil) {
                                        jolts.addLast(ms)
                                        while (jolts.isNotEmpty() && jolts.first() < ms - 1000L) jolts.removeFirst()
                                        if (jolts.size >= 3) {
                                            shakeCount++
                                            jolts.clear()
                                            quietUntil = ms + 1000L
                                        }
                                    }
                                    val rotation = display?.rotation ?: android.view.Surface.ROTATION_0
                                    val (sx, sy) =
                                        when (rotation) {
                                            android.view.Surface.ROTATION_90 -> -y to -x
                                            android.view.Surface.ROTATION_180 -> -x to y
                                            android.view.Surface.ROTATION_270 -> y to x
                                            else -> x to -y
                                        }
                                    inst.write(idx, accelObj(true, sx, sy, z, shakeCount))
                                }

                                override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
                            }
                        sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME)
                        onDispose { sm.unregisterListener(listener) }
                    }
                }
            }
            if (kindLower == "ws") {
                DisposableEffect(key, idx, g.name, refreshNonce) {
                    val argVal = runCatching { g.arg?.let { inst.budget.eval(it, rootEnv) } }.getOrNull()
                    val urlStr = (argVal as? Str)?.v.orEmpty()
                    var ws: WebSocket? = null
                    if (urlStr.startsWith("ws://") || urlStr.startsWith("wss://")) {
                        val headers =
                            runCatching {
                                g.headers?.let { (inst.budget.eval(it, rootEnv) as? Obj)?.fields?.mapValues { (_, v) -> v.toString() } }
                            }.getOrNull().orEmpty()
                        val pinStr = runCatching { g.pin?.let { (inst.budget.eval(it, rootEnv) as? Str)?.v } }.getOrNull()
                        val client = buildPinnedClient(urlStr, pinStr)
                        val reqBuilder = Request.Builder().url(urlStr)
                        headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
                        ws =
                            client.newWebSocket(
                                reqBuilder.build(),
                                object : WebSocketListener() {
                                    override fun onOpen(webSocket: WebSocket, response: Response) {
                                        if (g.status) {
                                            inst.write(idx, Obj(mapOf("connected" to Bool(true), "status" to Num(101.0), "body" to Null)))
                                        }
                                    }

                                    override fun onMessage(webSocket: WebSocket, text: String) {
                                        val parsed = if (g.json) Json.parseOrText(text) else Str(text)
                                        val v = if (g.status) Obj(mapOf("connected" to Bool(true), "status" to Num(200.0), "body" to parsed)) else parsed
                                        inst.write(idx, v)
                                    }

                                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                                        runtimeErrors[g.name] = t.message ?: "ws error"
                                        if (g.status) {
                                            inst.write(idx, Obj(mapOf("connected" to Bool(false), "error" to Str(t.message.orEmpty()))))
                                        }
                                    }
                                },
                            )
                        wsSockets[idx] = ws
                    }
                    onDispose {
                        wsSockets.remove(idx)
                        runCatching { ws?.close(1000, "disposed") }
                    }
                }
            }
            if (kindLower == "android.compass") {
                DisposableEffect(key, idx, g.name) {
                    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
                    val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR)
                    val magSensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_MAGNETIC_FIELD)
                    if (sm == null || sensor == null) {
                        inst.write(idx, Obj(mapOf("available" to Bool(false), "heading" to Null, "accuracy" to Str("unreliable"), "field" to Null, "deg" to Num(0.0), "azimuth" to Num(0.0), "dir" to Str("N"))))
                        onDispose {}
                    } else {
                        val rot = FloatArray(9)
                        val ori = FloatArray(3)
                        var lastField: Double? = null
                        var lastAcc = android.hardware.SensorManager.SENSOR_STATUS_UNRELIABLE
                        val listener =
                            object : android.hardware.SensorEventListener {
                                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                                    if (event.sensor.type == android.hardware.Sensor.TYPE_MAGNETIC_FIELD) {
                                        val v = event.values
                                        lastField = kotlin.math.sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
                                        return
                                    }
                                    android.hardware.SensorManager.getRotationMatrixFromVector(rot, event.values)
                                    android.hardware.SensorManager.getOrientation(rot, ori)
                                    val deg = ((Math.toDegrees(ori[0].toDouble()) + 360.0) % 360.0)
                                    val roundedDeg = kotlin.math.round(deg * 10.0) / 10.0 % 360.0
                                    val accStr =
                                        when (lastAcc) {
                                            android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "high"
                                            android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "medium"
                                            android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "low"
                                            else -> "unreliable"
                                        }
                                    val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
                                    val dir = dirs[((roundedDeg + 22.5) / 45.0).toInt() % 8]
                                    inst.write(
                                        idx,
                                        Obj(
                                            mapOf(
                                                "available" to Bool(true),
                                                "heading" to Num(roundedDeg),
                                                "accuracy" to Str(accStr),
                                                "field" to (lastField?.let { Num(kotlin.math.round(it * 10.0) / 10.0) } ?: Null),
                                                "deg" to Num(roundedDeg),
                                                "azimuth" to Num(roundedDeg),
                                                "dir" to Str(dir),
                                            ),
                                        ),
                                    )
                                }

                                override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {
                                    lastAcc = accuracy
                                }
                            }
                        sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
                        magSensor?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
                        onDispose { sm.unregisterListener(listener) }
                    }
                }
            }
            if (kindLower == "android.environment") {
                DisposableEffect(key, idx, g.name) {
                    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
                    val light = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT)
                    val pressure = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_PRESSURE)
                    val temp = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_AMBIENT_TEMPERATURE)
                    val hum = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_RELATIVE_HUMIDITY)
                    val readings = mutableMapOf<String, Double>()
                    fun envObj(): Value {
                        val p = readings["pressure"]
                        val alt = p?.let { 44330.0 * (1.0 - Math.pow(it / 1013.25, 1.0 / 5.255)) }
                        fun n(v: Double?, s: Double): Value = if (v == null || v.isNaN()) Null else Num(kotlin.math.round(v * s) / s + 0.0)
                        return Obj(
                            mapOf(
                                "pressure" to n(p, 10.0),
                                "altitude" to n(alt, 1.0),
                                "light" to n(readings["light"], 1.0),
                                "temp" to n(readings["temp"], 10.0),
                                "humidity" to n(readings["humidity"], 1.0),
                            ),
                        )
                    }
                    inst.write(idx, envObj())
                    val listener =
                        object : android.hardware.SensorEventListener {
                            override fun onSensorChanged(event: android.hardware.SensorEvent) {
                                when (event.sensor.type) {
                                    android.hardware.Sensor.TYPE_LIGHT -> readings["light"] = event.values[0].toDouble()
                                    android.hardware.Sensor.TYPE_PRESSURE -> readings["pressure"] = event.values[0].toDouble()
                                    android.hardware.Sensor.TYPE_AMBIENT_TEMPERATURE -> readings["temp"] = event.values[0].toDouble()
                                    android.hardware.Sensor.TYPE_RELATIVE_HUMIDITY -> readings["humidity"] = event.values[0].toDouble()
                                }
                                inst.write(idx, envObj())
                            }

                            override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
                        }
                    light?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
                    pressure?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
                    temp?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
                    hum?.let { sm.registerListener(listener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
                    onDispose { sm?.unregisterListener(listener) }
                }
            }
            if (kindLower == "android.steps") {
                DisposableEffect(key, idx, g.name) {
                    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? android.hardware.SensorManager
                    val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_STEP_COUNTER)
                    val granted =
                        android.os.Build.VERSION.SDK_INT < 29 ||
                            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACTIVITY_RECOGNITION) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!granted || sm == null || sensor == null) {
                        inst.write(idx, Obj(mapOf("granted" to Bool(granted), "available" to Bool(sensor != null), "count" to Num(0.0), "steps" to Num(0.0))))
                        onDispose {}
                    } else {
                        inst.write(idx, Obj(mapOf("granted" to Bool(true), "available" to Bool(true), "count" to Num(0.0), "steps" to Num(0.0))))
                        val listener =
                            object : android.hardware.SensorEventListener {
                                override fun onSensorChanged(event: android.hardware.SensorEvent) {
                                    val c = event.values[0].toDouble()
                                    inst.write(idx, Obj(mapOf("granted" to Bool(true), "available" to Bool(true), "count" to Num(c), "steps" to Num(c))))
                                }

                                override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) {}
                            }
                        sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
                        onDispose { sm.unregisterListener(listener) }
                    }
                }
            }
            if (kindLower == "stream") {
                LaunchedEffect(key, idx, g.name, refreshNonce) {
                    val argVal = runCatching { g.arg?.let { inst.budget.eval(it, rootEnv) } }.getOrNull()
                    val argStr = (argVal as? Str)?.v.orEmpty()
                    if (argStr.isNotBlank()) {
                        var proc: Process? = null
                        try {
                            withContext(Dispatchers.IO) {
                                val p = ubuntuProcess(command = listOf("/bin/bash", "-c", argStr))
                                proc = p
                                p.inputStream.bufferedReader().forEachLine { line ->
                                    val v = if (g.json) Json.parseOrText(line) else Str(line)
                                    inst.write(idx, v)
                                }
                                p.waitFor()
                            }
                        } finally {
                            runCatching { proc?.destroyForcibly() }
                        }
                    }
                }
            }
            if (kindLower == "file") {
                DisposableEffect(key, idx, g.name, refreshNonce) {
                    val argVal = runCatching { g.arg?.let { inst.budget.eval(it, rootEnv) } }.getOrNull()
                    val argStr = (argVal as? Str)?.v.orEmpty()
                    val resolved =
                        if (argStr.startsWith("~/")) File(sandboxHomeDir(), argStr.removePrefix("~/"))
                        else File(argStr)
                    fun reloadFile() {
                        val v =
                            if (resolved.isFile) {
                                val txt = runCatching { resolved.readText() }.getOrDefault("")
                                if (g.json) Json.parseOrText(txt) else Str(txt)
                            } else {
                                Null
                            }
                        inst.write(idx, v)
                    }
                    reloadFile()
                    val parent = resolved.parentFile
                    val observer =
                        if (parent != null && parent.isDirectory) {
                            @Suppress("DEPRECATION")
                            object : FileObserver(parent.absolutePath, CLOSE_WRITE or MODIFY or CREATE or DELETE) {
                                override fun onEvent(event: Int, path: String?) {
                                    if (path == null || path == resolved.name) {
                                        reloadFile()
                                    }
                                }
                            }.also { it.startWatching() }
                        } else {
                            null
                        }
                    onDispose {
                        runCatching { observer?.stopWatching() }
                    }
                }
            }
            LaunchedEffect(key, idx, g.name, refreshNonce) {
                if (kindLower in setOf("android.motion", "android.acceleration", "android.compass", "android.environment", "android.steps", "android.speech", "ws", "stream", "file")) return@LaunchedEffect
                val minMs = if (kindLower == "clock" || kindLower == "time" || kindLower == "date") 16L else 50L
                val intervalMs = (g.every * 1000.0).toLong().let { if (it <= 0L) 15_000L else it.coerceAtLeast(minMs) }
                while (isActive) {
                    val argVal = runCatching { g.arg?.let { inst.budget.eval(it, rootEnv) } }.getOrNull()
                    val argStr = (argVal as? Str)?.v.orEmpty()
                    var newVal: Value? = null
                    var errStr: String? = null

                    when (g.kind.lowercase(Locale.ROOT)) {
                        "cmd", "linux", "stream" -> {
                            val timeoutSec = if (g.timeout > 0) g.timeout.coerceIn(2, 300).toLong() else 30L
                            val res = withContext(Dispatchers.IO) { ShellUtils.runUbuntu("/bin/bash", "-c", argStr, timeoutSeconds = timeoutSec) }
                            if (res.exitCode == 0) {
                                val txt = res.output.trim()
                                newVal = if (g.json) runCatching { Json.parse(txt) }.getOrDefault(Str(txt)) else Str(txt)
                            } else {
                                errStr = res.error.trim().ifEmpty { "exit ${res.exitCode}" }
                                if (res.output.isNotBlank()) newVal = Str(res.output.trim())
                            }
                        }
                        "file" -> {
                            val resolved =
                                if (argStr.startsWith("~/")) File(sandboxHomeDir(), argStr.removePrefix("~/"))
                                else File(argStr)
                            newVal =
                                if (resolved.isFile) {
                                    val txt = withContext(Dispatchers.IO) { resolved.readText() }
                                    if (g.json) runCatching { Json.parse(txt) }.getOrDefault(Str(txt)) else Str(txt)
                                } else Null
                        }
                        "http" -> {
                            if (argStr.isBlank()) {
                                newVal = Null
                            } else {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        val headers =
                                            runCatching {
                                                g.headers?.let { (inst.budget.eval(it, rootEnv) as? Obj)?.fields?.mapValues { (_, v) -> v.toString() } }
                                            }.getOrNull().orEmpty()
                                        val pinStr = runCatching { g.pin?.let { (inst.budget.eval(it, rootEnv) as? Str)?.v } }.getOrNull()
                                        val client = buildPinnedClient(argStr, pinStr)
                                        val reqBuilder = Request.Builder().url(argStr).header("User-Agent", "Armacy-OWL/1.0")
                                        headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
                                        client.newCall(reqBuilder.build()).execute().use { resp ->
                                            val code = resp.code
                                            val txt = resp.body?.string().orEmpty()
                                            val bodyVal = if (g.json) Json.parseOrText(txt) else Str(txt)
                                            newVal =
                                                if (g.status) Obj(mapOf("status" to Num(code.toDouble()), "ok" to Bool(resp.isSuccessful), "body" to bodyVal))
                                                else bodyVal
                                        }
                                    }.onFailure { err -> errStr = err.message ?: "http error" }
                                }
                            }
                        }
                        "clock" -> {
                            newVal = Num(System.currentTimeMillis() / 1000.0)
                        }
                        "time", "date" -> {
                            val fmt = argStr.ifBlank { "HH:mm:ss" }
                            newVal = Str(runCatching { SimpleDateFormat(fmt, Locale.getDefault()).format(Date()) }.getOrDefault(Date().toString()))
                        }
                        "battery", "android.battery" -> newVal = readBatteryValue(context)
                        "storage", "android.storage" -> newVal = readStorageValue()
                        "android.device" -> newVal = readDeviceValue()
                        "android.system" -> newVal = readSystemValue(context)
                        "android.power" -> newVal = readPowerValue(context)
                        "android.alarm" -> newVal = readAlarmValue(context)
                        "android.modes" -> newVal = readModesValue(context)
                        "android.network", "android.wifi" -> newVal = readNetworkValue(context)
                        "android.volume" -> newVal = readVolumeValue(context)
                        "android.brightness" -> {
                            val b = runCatching { android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255.0 }.getOrDefault(0.7)
                            newVal = Obj(mapOf("level" to Num(b), "pct" to Num(b * 100.0)))
                        }
                        "android.apps", "android.drawer" -> newVal = readInstalledAppsValue(context)
                        "android.sim" -> newVal = readSimValue(context)
                        "android.media" -> newVal = readMediaValue(context)
                        "android.location" -> newVal = readLocationValue(context)
                        "android.calendar" -> newVal = readCalendarValue(context)
                        "android.calls" -> newVal = readCallsValue(context)
                        "android.sms" -> newVal = readSmsValue(context)
                        "android.notifications" -> newVal = readNotificationsValue(context)
                        "android.recent" -> newVal = readRecentAppsValue(context)
                        "android.strip", "android.agents" -> {
                            newVal = Lst(emptyList())
                        }
                        "android.modifiers" -> {
                            newVal = readModifiersValue()
                        }
                        "android.airpods" -> {
                            newVal = Obj(mapOf("connected" to Bool(false), "granted" to Bool(false)))
                        }
                        "android.speech" -> {
                            newVal = Obj(mapOf("listening" to Bool(false), "text" to Str(""), "final" to Str("")))
                        }
                        else -> {
                            if (argStr.isNotBlank()) newVal = Str(argStr)
                        }
                    }

                    if (newVal != null) inst.write(idx, newVal!!)
                    if (errStr != null) {
                        runtimeErrors[g.name] = errStr!!
                        OwlWidgetEngine.logWidgetError(name, "${g.name}: $errStr")
                    } else {
                        runtimeErrors.remove(g.name)
                    }

                    val derivedUpdates =
                        withContext(Dispatchers.Default) {
                            buildList {
                                prog.globals.forEachIndexed { j, dg ->
                                    if (dg is Global.Sampled) {
                                        val v = runCatching { inst.budget.eval(dg.of, rootEnv) }.getOrDefault(Null)
                                        if (v != Null) {
                                            val buf = sampledBuffers.getOrPut(j) { mutableListOf() }
                                            buf.add(v)
                                            while (buf.size > dg.keep.coerceAtLeast(1)) buf.removeAt(0)
                                            add(j to Lst(buf.toList()))
                                        }
                                    }
                                }
                            }
                        }
                    derivedUpdates.forEach { (j, v) -> inst.write(j, v) }

                    delay(intervalMs)
                }
            }
        }
    }
}

@Composable
fun OwlWidgetTile(
    widget: OwlWidget,
    onEditSource: (File) -> Unit,
    onDeleted: () -> Unit,
) {
    val prog = widget.program
    val runtimeErrors = remember(widget.file.absolutePath) { mutableStateMapOf<String, String>() }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var showWidgetScreen by remember { mutableStateOf(false) }

    if (showWidgetScreen && prog?.screen != null) {
        OwlAppRunnerModal(
            owlFile = widget.file,
            onDismiss = { showWidgetScreen = false },
        )
    }

    if (prog == null || widget.parseError != null) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            shape = OmarchyTokens.WindowShape,
            color = OmarchyTokens.WindowBg,
            border = OmarchyTokens.windowBorder(false),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = "◈ ${widget.name}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = OmarchyTokens.Cyan)
                Text(text = widget.parseError ?: "Erro ao compilar widget OWL", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = OmarchyTokens.Red)
            }
        }
        return
    }

    val wsSockets = remember(widget.file.absolutePath) { ConcurrentHashMap<Int, WebSocket>() }
    val inst =
        rememberOwlInstance(
            key = widget.file.absolutePath,
            name = widget.name,
            prog = prog,
            runtimeErrors = runtimeErrors,
            onRefreshRequest = { refreshNonce++ },
            onOpenScreen = { if (prog.screen != null) showWidgetScreen = true },
            wsSockets = wsSockets,
        )
    BindOwlSources(
        key = widget.file.absolutePath,
        name = widget.name,
        prog = prog,
        inst = inst,
        refreshNonce = refreshNonce,
        runtimeErrors = runtimeErrors,
        wsSockets = wsSockets,
    )

    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(false),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "◈ ${widget.name}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Cyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "[${widget.sizeSpec}]",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = OmarchyTokens.TextMuted,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "↻",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = OmarchyTokens.Blue,
                    modifier = Modifier.clickable { refreshNonce++ }.padding(horizontal = 4.dp),
                )
                Text(
                    text = "✎",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = OmarchyTokens.TextSecondary,
                    modifier = Modifier.clickable { onEditSource(widget.file) }.padding(horizontal = 4.dp),
                )
                Text(
                    text = "✕",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = OmarchyTokens.Red,
                    modifier =
                        Modifier.clickable {
                            widget.file.delete()
                            onDeleted()
                        }.padding(horizontal = 4.dp),
                )
            }

            if (widget.parseError != null || prog == null) {
                Text(
                    text = widget.parseError ?: "Erro ao compilar widget OWL",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = OmarchyTokens.Red,
                )
            } else {
                val cols = (prog.size?.first ?: 3).coerceIn(1, 8)
                val rows = (prog.size?.second ?: 2).coerceIn(1, 6)
                val cfg = androidx.compose.ui.platform.LocalConfiguration.current
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val unitH = (maxWidth.value / cols.toFloat()) * 0.85f
                    val targetH = maxOf(unitH * rows, rows * 68f).coerceIn(72f, 440f)
                    inst.setTile(cols, rows, maxWidth.value.toDouble(), targetH.toDouble())
                    inst.setScreen(cfg.screenWidthDp.toDouble(), cfg.screenHeightDp.toDouble())
                    val tapMod =
                        if (prog.onTap != null) {
                            Modifier.clickable {
                                prog.onTap?.let { act ->
                                    inst.guarded("onTap") {
                                        inst.budget.run { act.run(inst.root, emptyList()) }
                                    }
                                }
                            }
                        } else {
                            Modifier
                        }
                    WidgetContent(
                        inst = inst,
                        modifier = Modifier.fillMaxWidth().height(targetH.dp).then(tapMod),
                        cells = cols to rows,
                    )
                }
            }

            if (runtimeErrors.isNotEmpty()) {
                Text(
                    text = runtimeErrors.entries.joinToString("\n") { "${it.key}: ${it.value}" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = OmarchyTokens.Yellow,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun OwlAppRunnerModal(
    owlFile: File,
    onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        OwlAppInlineContent(owlFile = owlFile, onDismiss = onDismiss)
    }
}

@Composable
fun OwlAppInlineContent(
    owlFile: File,
    onDismiss: () -> Unit,
) {
    var compiled by remember(owlFile.absolutePath) { mutableStateOf<OwlWidget?>(null) }
    LaunchedEffect(owlFile.absolutePath) {
        compiled = withContext(Dispatchers.Default) { OwlWidgetEngine.compileOwlFile(owlFile) }
    }
    val prog = compiled?.program
    val runtimeErrors = remember(owlFile.absolutePath) { mutableStateMapOf<String, String>() }
    var refreshNonce by remember { mutableIntStateOf(0) }
    Surface(
        modifier = Modifier.fillMaxSize().background(OmarchyTokens.VoidBg),
        color = OmarchyTokens.VoidBg,
    ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val loaded = compiled
                if (loaded == null) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .background(OmarchyTokens.BarBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "◈ ${owlFile.nameWithoutExtension}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "✕",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            color = OmarchyTokens.Red,
                            modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 6.dp),
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "◈ Compilando ${owlFile.nameWithoutExtension}...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.Cyan,
                        )
                    }
                } else if (prog == null || loaded.parseError != null) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .background(OmarchyTokens.BarBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "◈ ${loaded.name}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Cyan,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "✕",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            color = OmarchyTokens.Red,
                            modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 6.dp),
                        )
                    }
                    Text(
                        text = loaded.parseError ?: "Erro ao carregar app OWL",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = OmarchyTokens.Red,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    val wsSockets = remember(owlFile.absolutePath) { ConcurrentHashMap<Int, WebSocket>() }
                    val inst =
                        rememberOwlInstance(
                            key = owlFile.absolutePath,
                            name = loaded.name,
                            prog = prog,
                            runtimeErrors = runtimeErrors,
                            onRefreshRequest = { refreshNonce++ },
                            onDismissRunner = onDismiss,
                            wsSockets = wsSockets,
                        )
                    BindOwlSources(
                        key = owlFile.absolutePath,
                        name = loaded.name,
                        prog = prog,
                        inst = inst,
                        refreshNonce = refreshNonce,
                        runtimeErrors = runtimeErrors,
                        wsSockets = wsSockets,
                    )
                    val backActive =
                        prog.onBack != null &&
                            (prog.back == null || (inst.eval(prog.back!!, inst.root, "back") as? Bool)?.v == true)
                    val titleText =
                        prog.screenTitle?.let { inst.eval(it, inst.root, "title")?.toString() } ?: loaded.name
                    if (titleText.isNotEmpty()) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .background(OmarchyTokens.BarBg)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (backActive) {
                                Text(
                                    text = "‹",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Cyan,
                                    modifier =
                                        Modifier.clickable {
                                            prog.onBack?.let { act ->
                                                inst.guarded("onBack") { inst.budget.run { act.run(inst.root, emptyList()) } }
                                            }
                                        }.padding(end = 8.dp),
                                )
                            }
                            Text(
                                text = "◈ $titleText",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "↻",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = OmarchyTokens.Blue,
                                modifier = Modifier.clickable { refreshNonce++ }.padding(horizontal = 8.dp),
                            )
                            Text(
                                text = "✕",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = OmarchyTokens.Red,
                                modifier = Modifier.clickable(onClick = onDismiss).padding(horizontal = 6.dp),
                            )
                        }
                    }
                    androidx.activity.compose.BackHandler(enabled = backActive) {
                        prog.onBack?.let { act ->
                            inst.guarded("onBack") {
                                inst.budget.run { act.run(inst.root, emptyList()) }
                            }
                        }
                    }
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val bottomNavDp = with(density) {
                        WindowInsets.navigationBars.getBottom(density).toDp().value.toDouble()
                    }
                    val topCutoutDp = with(density) {
                        WindowInsets.displayCutout.getTop(density).toDp().value.toDouble()
                    }
                    androidx.compose.runtime.SideEffect {
                        inst.setScreenInset(if (prog.edge) bottomNavDp else 0.0)
                        inst.setScreenTop(topCutoutDp)
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        dev.omalauncher.widgets.render.LocalInputFocus provides true,
                    ) {
                        if (prog.screen != null) {
                            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
                            inst.setScreen(cfg.screenWidthDp.toDouble(), cfg.screenHeightDp.toDouble())
                            inst.setTile(1, 1, cfg.screenWidthDp.toDouble(), cfg.screenHeightDp.toDouble())
                            WidgetScreen(inst = inst, modifier = Modifier.weight(1f).fillMaxWidth())
                        } else {
                            WidgetContent(inst = inst, modifier = Modifier.weight(1f).fillMaxWidth())
                        }
                    }
                    if (runtimeErrors.isNotEmpty()) {
                        Text(
                            text = runtimeErrors.entries.joinToString(" | ") { "${it.key}: ${it.value}" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            color = OmarchyTokens.Yellow,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .background(OmarchyTokens.BarBg)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
}


