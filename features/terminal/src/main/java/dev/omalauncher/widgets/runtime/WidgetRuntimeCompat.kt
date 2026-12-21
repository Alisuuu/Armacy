package dev.omalauncher.widgets.runtime

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Picture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontFamily
import dev.omalauncher.theme.Palette
import dev.omalauncher.widgets.lang.Budget
import dev.omalauncher.widgets.lang.Env
import dev.omalauncher.widgets.lang.Ev
import dev.omalauncher.widgets.lang.Global
import dev.omalauncher.widgets.lang.Host
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Sprite
import dev.omalauncher.widgets.lang.TriggerKind
import dev.omalauncher.widgets.lang.Value
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.channels.Channel

data class PixelArt(val rows: List<String>) {
    val height: Int get() = rows.size
    val width: Int get() = rows.maxOfOrNull { it.length } ?: 1
}

sealed interface WidgetImage {
    data class Raster(val bitmap: ImageBitmap) : WidgetImage
    data class Vector(val picture: Picture) : WidgetImage
    data class Pixels(val art: PixelArt) : WidgetImage
    data class Animated(val drawable: Drawable) : WidgetImage {
        val width: Int get() = drawable.intrinsicWidth.coerceAtLeast(1)
        val height: Int get() = drawable.intrinsicHeight.coerceAtLeast(1)
        fun setPlaying(playing: Boolean) {}
    }
}

class PicturePainter(private val image: WidgetImage.Vector) : Painter() {
    override val intrinsicSize: Size
        get() = Size(image.picture.width.toFloat().coerceAtLeast(1f), image.picture.height.toFloat().coerceAtLeast(1f))

    override fun DrawScope.onDraw() {
        drawIntoCanvas { c ->
            drawPicture(c.nativeCanvas, image, 0f, 0f, size.width, size.height, null)
        }
    }
}

fun drawPicture(
    canvas: Canvas,
    image: WidgetImage.Vector,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    colorFilter: ColorFilter? = null,
) {
    val pic = image.picture
    canvas.save()
    canvas.translate(x, y)
    val sx = if (pic.width > 0) w / pic.width else 1f
    val sy = if (pic.height > 0) h / pic.height else 1f
    canvas.scale(sx, sy)
    canvas.drawPicture(pic)
    canvas.restore()
}

fun drawAnimated(
    canvas: Canvas,
    image: WidgetImage.Animated,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    colorFilter: ColorFilter? = null,
) {
    canvas.save()
    canvas.translate(x, y)
    image.drawable.colorFilter = colorFilter
    image.drawable.setBounds(0, 0, w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    image.drawable.draw(canvas)
    canvas.restore()
}

class WidgetInstance(
    val program: Program,
    private val onActCallback: (String, List<Value>) -> Unit = { _, _ -> },
    private val onRunIntoCallback: (String, Int) -> Unit = { _, _ -> },
    private val onPostCallback: (String, Value, Map<String, String>, Int?, String, String?) -> Unit = { _, _, _, _, _, _ -> },
    private val onPasteIntoCallback: (Int) -> Unit = {},
    private val onShortcutsIntoCallback: (String, Int) -> Unit = { _, _ -> },
    private val onPickImagesIntoCallback: (Int, Boolean) -> Unit = { _, _ -> },
    private val onSendCallback: (Int, Value) -> Unit = { _, _ -> },
    private val onReportError: (String) -> Unit = {},
) : Host {
    private val startMs = System.currentTimeMillis()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val slotCapacity = (program.globals.size + 16).coerceAtLeast(32)
    private val cells: Array<MutableState<Value>> = Array(slotCapacity) { mutableStateOf(Null) }
    val slots = ArrayList<Value>(slotCapacity).apply { repeat(slotCapacity) { add(Null) } }
    override val budget: Budget = Budget()
    val root: Env = Env.root(this)
    val updates = mutableIntStateOf(0)

    init {
        program.globals.forEachIndexed { idx, g ->
            when (g) {
                is Global.State -> {
                    val v = runCatching { budget.eval(g.init, root) }.getOrDefault(Null)
                    slots[idx] = v
                    cells[idx].value = v
                }
                is Global.Asset -> {
                    slots[idx] = g.value
                    cells[idx].value = g.value
                }
                else -> {}
            }
        }
    }

    private val _screenRadiusDp = mutableDoubleStateOf(0.0)
    var screenRadiusDp: Double
        get() = _screenRadiusDp.doubleValue
        private set(value) { _screenRadiusDp.doubleValue = value }
    private val _tileCols = mutableDoubleStateOf(3.0)
    var tileCols: Double
        get() = _tileCols.doubleValue
        private set(value) { _tileCols.doubleValue = value }
    private val _tileRows = mutableDoubleStateOf(2.0)
    var tileRows: Double
        get() = _tileRows.doubleValue
        private set(value) { _tileRows.doubleValue = value }
    private val _tileWidthDp = mutableDoubleStateOf(320.0)
    var tileWidthDp: Double
        get() = _tileWidthDp.doubleValue
        private set(value) { _tileWidthDp.doubleValue = value }
    private val _tileHeightDp = mutableDoubleStateOf(140.0)
    var tileHeightDp: Double
        get() = _tileHeightDp.doubleValue
        private set(value) { _tileHeightDp.doubleValue = value }
    private val _screenWidthDp = mutableDoubleStateOf(360.0)
    var screenWidthDp: Double
        get() = _screenWidthDp.doubleValue
        private set(value) { _screenWidthDp.doubleValue = value }
    private val _screenHeightDp = mutableDoubleStateOf(640.0)
    var screenHeightDp: Double
        get() = _screenHeightDp.doubleValue
        private set(value) { _screenHeightDp.doubleValue = value }
    private val _screenInsetDp = mutableDoubleStateOf(0.0)
    private val _screenTopDp = mutableDoubleStateOf(0.0)
    private val _screenLeftDp = mutableDoubleStateOf(0.0)
    private val _screenRightDp = mutableDoubleStateOf(0.0)

    var timeRead: Boolean = false
    var timeReads: Int = 0
    @Volatile private var parked: Boolean = false
    private val timeWake = Channel<Unit>(Channel.CONFLATED)
    val runsEachFrame: Boolean get() = program.triggers.any { it.kind == TriggerKind.FRAME }
    val standsStill: Boolean get() = !program.animated && !runsEachFrame
    private val _timeState = mutableDoubleStateOf(0.0)
    var time: Double
        get() = _timeState.doubleValue
        set(value) {
            _timeState.doubleValue = value
        }

    private val imageCache = ConcurrentHashMap<String, WidgetImage>()
    private val pendingImageFetches = ConcurrentHashMap.newKeySet<String>()
    var activeBrowser: OwlBrowserState? = null

    private val letStates: Array<androidx.compose.runtime.State<Value>?> =
        Array(program.globals.size) { idx ->
            val g = program.globals[idx]
            if (g is dev.omalauncher.widgets.lang.Global.Let) {
                androidx.compose.runtime.derivedStateOf {
                    runCatching { budget.eval(g.value, root) }.getOrDefault(Null)
                }
            } else {
                null
            }
        }

    override fun read(slot: Int): Value {
        if (slot in letStates.indices) {
            letStates[slot]?.let { return it.value }
        }
        return if (slot in cells.indices) cells[slot].value else Null
    }

    @Volatile var globalsInitialized = false
    @Volatile private var inFrame = false

    override fun write(slot: Int, value: Value) {
        if (slot !in cells.indices) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            slots[slot] = value
            cells[slot].value = value
        } else {
            mainHandler.post {
                slots[slot] = value
                cells[slot].value = value
            }
        }
    }

    override fun theme(name: String): Int? = Palette.byName(name)

    override fun time(): Double {
        timeReads++
        timeRead = true
        if (parked) {
            parked = false
            timeWake.trySend(Unit)
        }
        return _timeState.doubleValue
    }

    override fun tile(name: String): Value =
        when (name.trim().lowercase()) {
            "unit" -> Num((tileWidthDp / (tileCols.coerceAtLeast(1.0) * 100.0)).coerceIn(0.85, 1.4))
            "width", "w", "tilewidth" -> Num(tileWidthDp)
            "height", "h", "tileheight" -> Num(tileHeightDp)
            "cols" -> Num(tileCols)
            "rows" -> Num(tileRows)
            "screenwidth" -> Num(screenWidthDp)
            "screenheight" -> Num(screenHeightDp)
            "screeninset" -> Num(_screenInsetDp.doubleValue)
            "screentop" -> Num(_screenTopDp.doubleValue)
            "screenleft" -> Num(_screenLeftDp.doubleValue)
            "screenright" -> Num(_screenRightDp.doubleValue)
            "screenradius", "corners" -> Num(screenRadiusDp)
            "gapsin", "gapsout" -> Num(8.0)
            "borderwidth" -> Num(1.0)
            "tileopacity" -> Num(1.0)
            "tilefrost" -> dev.omalauncher.widgets.lang.Bool(false)
            "pixelicons" -> dev.omalauncher.widgets.lang.Bool(false)
            else -> Null
        }

    override fun act(name: String, args: List<Value>) = onActCallback(name, args)

    override fun runInto(command: String, slot: Int) = onRunIntoCallback(command, slot)

    override fun post(
        url: String,
        body: Value,
        headers: Map<String, String>,
        slot: Int?,
        method: String,
        pin: String?,
    ) = onPostCallback(url, body, headers, slot, method, pin)

    override fun pasteInto(slot: Int) = onPasteIntoCallback(slot)

    override fun shortcutsInto(key: String, slot: Int) = onShortcutsIntoCallback(key, slot)

    override fun pickImagesInto(slot: Int, many: Boolean) = onPickImagesIntoCallback(slot, many)

    override fun send(slot: Int, message: Value) = onSendCallback(slot, message)

    override fun report(message: String) = onReportError(message)

    fun eval(ev: Ev, env: Env, where: String = ""): Value =
        runCatching { budget.eval(ev, env) }.getOrElse { err ->
            onReportError("$where: ${err.message}")
            Null
        }

    fun setScreenInset(dp: Double) {
        _screenInsetDp.doubleValue = dp
    }

    fun setScreenTop(dp: Double) {
        _screenTopDp.doubleValue = dp
    }

    fun setScreenSides(left: Double, right: Double) {
        _screenLeftDp.doubleValue = left
        _screenRightDp.doubleValue = right
    }

    fun setScreenRadius(dp: Double) {
        screenRadiusDp = dp
    }

    fun setTile(cols: Int?, rows: Int?, widthDp: Double?, heightDp: Double?) {
        if (cols != null) tileCols = cols.toDouble()
        if (rows != null) tileRows = rows.toDouble()
        if (widthDp != null) tileWidthDp = widthDp
        if (heightDp != null) tileHeightDp = heightDp
    }

    fun setScreen(widthDp: Double, heightDp: Double) {
        screenWidthDp = widthDp
        screenHeightDp = heightDp
    }

    inline fun drawing(block: () -> Unit) = block()

    inline fun guarded(name: String, block: () -> Unit) {
        runCatching { block() }.onFailure { report("$name: ${it.message}") }
    }

    val runtime: Any? = null
    var slow: Boolean = false
    private var avgDrawNs: Long = 0L
    private var maxDrawNs: Long = 0L
    private var lastFrameNs: Long = 0L
    private var lastPerfLogMs: Long = 0L

    fun frameRate(): Double {
        val custom = program.fps?.let { (eval(it, root, "fps") as? Num)?.v }
        return if (custom != null && custom > 0.0) custom.coerceIn(1.0, 120.0)
        else 60.0
    }

    fun frame(dt: Double = 0.0) {
        val fStart = System.nanoTime()
        if (runsEachFrame) {
            inFrame = true
            try {
                guarded("every frame") {
                    budget.run {
                        val args = listOf(Num(dt))
                        for (tr in program.triggers) {
                            if (tr.kind == TriggerKind.FRAME) {
                                tr.action.run(root, args)
                            }
                        }
                    }
                }
            } finally {
                inFrame = false
            }
        }
        lastFrameNs = System.nanoTime() - fStart
    }

    fun startClock(rate: Long = 30L) {}

    fun holdClock() {}

    suspend fun awaitTimeRead() {
        while (timeWake.tryReceive().isSuccess) Unit
        if (timeRead) return
        parked = true
        try {
            timeWake.receive()
        } catch (e: kotlinx.coroutines.CancellationException) {
            parked = false
            throw e
        }
    }

    fun recordDraw(ns: Long) {
        avgDrawNs = if (avgDrawNs == 0L) ns else (avgDrawNs * 7L + ns) / 8L
        if (ns > maxDrawNs) maxDrawNs = ns
        val keepFull = runsEachFrame || program.animated
        if (!keepFull && avgDrawNs > 45_000_000L) slow = true
        else if (keepFull || avgDrawNs < 20_000_000L) slow = false
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastPerfLogMs >= 2000L) {
            lastPerfLogMs = nowMs
            val peakMs = maxDrawNs / 1_000_000
            maxDrawNs = 0L
            android.util.Log.d(
                "ArmacyPerf",
                "widget=${program.name} drawMs=${ns / 1_000_000} peakMs=$peakMs avgDrawMs=${avgDrawNs / 1_000_000} frameMs=${lastFrameNs / 1_000_000} slow=$slow",
            )
        }
    }

    fun font(name: String?, weight: Int = 400): FontFamily =
        when (name?.trim()?.lowercase()) {
            "sans" -> FontFamily.SansSerif
            "serif" -> FontFamily.Serif
            else -> FontFamily.Monospace
        }

    private fun decodeBytesToWidgetImage(bytes: ByteArray): WidgetImage? {
        if (bytes.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= 28) {
            runCatching {
                val src = ImageDecoder.createSource(bytes)
                val drawable = ImageDecoder.decodeDrawable(src)
                if (drawable is AnimatedImageDrawable) {
                    drawable.start()
                    return WidgetImage.Animated(drawable)
                }
            }
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.let { WidgetImage.Raster(it) }
    }

    fun image(key: Any?): WidgetImage? {
        val k = key?.toString()?.takeIf { it.isNotBlank() } ?: return null
        imageCache[k]?.let { return it }
        val loaded: WidgetImage? =
            when {
                k.startsWith("media:") -> {
                    com.rk.terminal.OwlMediaListener.mediaArtCache[k]?.let { WidgetImage.Raster(it) }
                }
                k.startsWith("asset:") -> {
                    program.asset(k.removePrefix("asset:"))?.let { decodeBytesToWidgetImage(it) }
                }
                k.startsWith("~/") -> {
                    val f = File(com.rk.file.sandboxHomeDir(), k.removePrefix("~/"))
                    if (f.isFile) runCatching { decodeBytesToWidgetImage(f.readBytes()) }.getOrNull() else null
                }
                k.startsWith("file://") -> {
                    val f = File(Uri.parse(k).path ?: k.removePrefix("file://"))
                    if (f.isFile) runCatching { decodeBytesToWidgetImage(f.readBytes()) }.getOrNull() else null
                }
                k.startsWith("content://") -> {
                    runCatching {
                        dev.omalauncher.App.context?.contentResolver?.openInputStream(Uri.parse(k))?.use {
                            decodeBytesToWidgetImage(it.readBytes())
                        }
                    }.getOrNull()
                }
                k.startsWith("http://") || k.startsWith("https://") -> {
                    if (pendingImageFetches.add(k)) {
                        Thread {
                            try {
                                val conn = (java.net.URL(k).openConnection() as java.net.HttpURLConnection).apply {
                                    connectTimeout = 8_000
                                    readTimeout = 10_000
                                    setRequestProperty("User-Agent", "Armacy-OWL/1.0")
                                }
                                val bytes = try {
                                    if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
                                } finally {
                                    conn.disconnect()
                                }
                                if (bytes != null) {
                                    decodeBytesToWidgetImage(bytes)?.let { img ->
                                        imageCache[k] = img
                                        mainHandler.post { updates.intValue++ }
                                    }
                                }
                            } catch (_: Throwable) {
                            } finally {
                                pendingImageFetches.remove(k)
                            }
                        }.start()
                    }
                    null
                }
                File(k).isFile -> {
                    runCatching { decodeBytesToWidgetImage(File(k).readBytes()) }.getOrNull()
                }
                else -> null
            }
        if (loaded != null) imageCache[k] = loaded
        return loaded
    }

    fun imageShown(key: Any?, shown: Boolean = true) {}

    fun sprite(first: Value): Sprite = Sprite.parse(first)

    fun browser(el: Any?, url: String?, js: Boolean, zoom: Double): OwlBrowserState {
        val state = OwlBrowserState(url = url.orEmpty(), js = js, zoom = zoom)
        activeBrowser = state
        return state
    }

    fun terminal(el: Any?, command: String?, fontSize: Double?): OwlTerminalState =
        OwlTerminalState(command = command, fontSize = fontSize)
}

class OwlBrowserState(
    val url: String,
    val js: Boolean,
    val zoom: Double,
) {
    @Volatile var webView: WebView? = null
}

class OwlTerminalState(
    val command: String?,
    val fontSize: Double?,
)
