package com.rk.terminal

import android.graphics.Bitmap
import android.net.LocalSocket
import android.net.LocalSocketAddress
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.file.sandboxDir
import com.rk.theme.OmarchyTokens
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Cliente RFB (VNC Raw) 100% nativo em Kotlin/Compose para exibir apps gráficos Linux
 * (`Xvnc :1` em `127.0.0.1:5901`) dentro do próprio Armacy, sem nenhum app externo.
 */
@Composable
fun NativeDisplayView(
    host: String = "127.0.0.1",
    port: Int = 5901,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var frameTick by remember { mutableIntStateOf(0) }
    var bitmapState by remember { mutableStateOf<Bitmap?>(null) }
    var statusMsg by remember { mutableStateOf("Conectando ao display :1...") }
    var keyText by remember { mutableStateOf("") }
    var rightClickMode by remember { mutableStateOf(false) }
    var outStream by remember { mutableStateOf<DataOutputStream?>(null) }
    val writeLock = remember { Any() }

    fun sendPointer(mask: Int, x: Int, y: Int) {
        val out = outStream ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                synchronized(writeLock) {
                    out.writeByte(5)
                    out.writeByte(mask)
                    out.writeShort(x)
                    out.writeShort(y)
                    out.flush()
                }
            }
        }
    }

    fun sendKey(keysym: Int) {
        val out = outStream ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                synchronized(writeLock) {
                    out.writeByte(4)
                    out.writeByte(1)
                    out.writeShort(0)
                    out.writeInt(keysym)
                    out.writeByte(4)
                    out.writeByte(0)
                    out.writeShort(0)
                    out.writeInt(keysym)
                    out.flush()
                }
            }
        }
    }

    DisposableEffect(host, port) {
        var activeConn: Closeable? = null
        var triedAutoStart = false
        val job =
            scope.launch(Dispatchers.IO) {
                while (isActive) {
                    try {
                        val unixFile = File(sandboxDir(), "tmp/.X11-unix/vnc1")
                        val rawIn: InputStream
                        val rawOut: OutputStream
                        if (unixFile.exists()) {
                            val ls = LocalSocket()
                            ls.connect(LocalSocketAddress(unixFile.absolutePath, LocalSocketAddress.Namespace.FILESYSTEM))
                            activeConn = ls
                            rawIn = ls.inputStream
                            rawOut = ls.outputStream
                        } else {
                            val sock =
                                try {
                                    Socket(host, port).apply { tcpNoDelay = true }
                                } catch (_: Exception) {
                                    Socket("::1", port).apply { tcpNoDelay = true }
                                }
                            activeConn = sock
                            rawIn = sock.getInputStream()
                            rawOut = sock.getOutputStream()
                        }
                        val input = DataInputStream(BufferedInputStream(rawIn, 65536))
                        val output = DataOutputStream(rawOut)
                        withContext(Dispatchers.Main) {
                            outStream = output
                            statusMsg = "Conectado"
                        }

                        // 1. Handshake RFB 3.3
                        val ver = ByteArray(12)
                        input.readFully(ver)
                        output.write("RFB 003.003\n".toByteArray(Charsets.US_ASCII))
                        output.flush()

                        val secType = input.readInt()
                        if (secType == 0) {
                            val reasonLen = input.readInt()
                            val reason = ByteArray(reasonLen.coerceIn(0, 1024))
                            input.readFully(reason)
                            throw IllegalStateException(String(reason))
                        }
                        if (secType == 2) {
                            throw IllegalStateException("Xvnc pediu senha (use -SecurityTypes None)")
                        }

                        // 2. ClientInit (shared = 1)
                        output.writeByte(1)
                        output.flush()

                        // 3. ServerInit
                        val fbW = input.readUnsignedShort()
                        val fbH = input.readUnsignedShort()
                        input.skipBytes(16) // PixelFormat
                        val nameLen = input.readInt()
                        if (nameLen > 0) input.skipBytes(nameLen)

                        // 4. SetPixelFormat: 32bpp ARGB8888 little-endian
                        synchronized(writeLock) {
                            output.writeByte(0)
                            output.writeBytes("\u0000\u0000\u0000")
                            output.writeByte(32) // bpp
                            output.writeByte(24) // depth
                            output.writeByte(0) // big-endian = 0
                            output.writeByte(1) // true-color = 1
                            output.writeShort(255)
                            output.writeShort(255)
                            output.writeShort(255)
                            output.writeByte(16) // red shift
                            output.writeByte(8) // green shift
                            output.writeByte(0) // blue shift
                            output.writeBytes("\u0000\u0000\u0000")
                            // SetEncodings: Raw (0)
                            output.writeByte(2)
                            output.writeByte(0)
                            output.writeShort(1)
                            output.writeInt(0)
                            output.flush()
                        }

                        val pixels = IntArray(fbW * fbH)
                        val bmp = Bitmap.createBitmap(fbW, fbH, Bitmap.Config.ARGB_8888)
                        var incremental = 0

                        while (isActive) {
                            synchronized(writeLock) {
                                output.writeByte(3) // FramebufferUpdateRequest
                                output.writeByte(incremental)
                                output.writeShort(0)
                                output.writeShort(0)
                                output.writeShort(fbW)
                                output.writeShort(fbH)
                                output.flush()
                            }
                            incremental = 1

                            val msgType = input.readUnsignedByte()
                            when (msgType) {
                                0 -> {
                                    input.readUnsignedByte() // padding
                                    val numRects = input.readUnsignedShort()
                                    for (r in 0 until numRects) {
                                        val rx = input.readUnsignedShort()
                                        val ry = input.readUnsignedShort()
                                        val rw = input.readUnsignedShort()
                                        val rh = input.readUnsignedShort()
                                        val enc = input.readInt()
                                        if (enc == 0) {
                                            val raw = ByteArray(rw * rh * 4)
                                            input.readFully(raw)
                                            var pIdx = 0
                                            for (row in 0 until rh) {
                                                val dstRow = (ry + row) * fbW + rx
                                                for (col in 0 until rw) {
                                                    val b = raw[pIdx].toInt() and 0xFF
                                                    val g = raw[pIdx + 1].toInt() and 0xFF
                                                    val rd = raw[pIdx + 2].toInt() and 0xFF
                                                    pixels[dstRow + col] = (0xFF shl 24) or (rd shl 16) or (g shl 8) or b
                                                    pIdx += 4
                                                }
                                            }
                                        }
                                    }
                                    bmp.setPixels(pixels, 0, fbW, 0, 0, fbW, fbH)
                                    withContext(Dispatchers.Main) {
                                        bitmapState = bmp
                                        frameTick++
                                    }
                                }
                                1 -> {
                                    input.skipBytes(1)
                                    input.readUnsignedShort()
                                    val n = input.readUnsignedShort()
                                    input.skipBytes(n * 6)
                                }
                                2 -> Unit
                                3 -> {
                                    input.skipBytes(3)
                                    val len = input.readInt()
                                    if (len > 0) input.skipBytes(len)
                                }
                            }
                            delay(33)
                        }
                    } catch (e: Exception) {
                        if (!triedAutoStart) {
                            triedAutoStart = true
                            withContext(Dispatchers.Main) {
                                outStream = null
                                statusMsg = "Iniciando Xvnc :1..."
                            }
                            runCatching {
                                com.rk.exec.ShellUtils.runUbuntu(
                                    "/bin/bash",
                                    "-c",
                                    "command -v Xvnc >/dev/null 2>&1 && (pgrep -f 'Xvnc :1' >/dev/null || nohup Xvnc :1 -geometry 960x720 -depth 24 -SecurityTypes None >/tmp/xvnc.log 2>&1 </dev/null &)",
                                    timeoutSeconds = 8,
                                )
                            }
                            delay(1000)
                        } else {
                            val logTail =
                                runCatching {
                                    val f =
                                        File(sandboxDir(), "tmp/xvnc.log").takeIf { it.isFile }
                                            ?: File(sandboxDir(), "tmp/x11vnc.log").takeIf { it.isFile }
                                            ?: File(sandboxDir(), "tmp/xvfb.log")
                                    if (f.isFile) f.readLines().takeLast(2).joinToString(" | ") else ""
                                }.getOrDefault("")
                            withContext(Dispatchers.Main) {
                                outStream = null
                                statusMsg =
                                    if (logTail.isNotBlank()) "$logTail"
                                    else "Aguardando Xvnc :1 (porta $port)..."
                            }
                            delay(1500)
                        }
                    } finally {
                        runCatching { activeConn?.close() }
                    }
                }
            }

        onDispose {
            job.cancel()
            runCatching { activeConn?.close() }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg)) {
        // Barra superior nativa do display
        Surface(
            color = OmarchyTokens.BarBg,
            border = OmarchyTokens.SubtleBorder,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "x11 :1 · $statusMsg",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = if (bitmapState != null) OmarchyTokens.Green else OmarchyTokens.Yellow,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = { rightClickMode = !rightClickMode },
                    shape = OmarchyTokens.TagShape,
                    color = if (rightClickMode) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(rightClickMode),
                ) {
                    Text(
                        text = if (rightClickMode) "dir" else "esq",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (rightClickMode) OmarchyTokens.Yellow else OmarchyTokens.Cyan,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Surface(
                    onClick = { sendKey(0xFF0D) }, // Enter
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                ) {
                    Text(
                        text = "Enter",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = OmarchyTokens.Cyan,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Surface(
                    onClick = { sendKey(0xFF1B) }, // Esc
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.WindowBg,
                    border = OmarchyTokens.windowBorder(false),
                ) {
                    Text(
                        text = "Esc",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = OmarchyTokens.TextSecondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Surface(
                    onClick = onClose,
                    shape = OmarchyTokens.TagShape,
                    color = OmarchyTokens.WindowBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, OmarchyTokens.Red.copy(alpha = 0.5f)),
                ) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.rk.resources.strings.omarchy_close_screen),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Red,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
        }

        // Canvas de renderização nativa do Framebuffer
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmapState
            if (bmp != null) {
                val img = remember(bmp, frameTick) { bmp.asImageBitmap() }
                Canvas(
                    modifier =
                        Modifier.fillMaxSize()
                            .pointerInput(bmp.width, bmp.height, rightClickMode) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val mask = if (rightClickMode) 4 else 1
                                    var lastX =
                                        ((down.position.x / size.width) * bmp.width)
                                            .toInt()
                                            .coerceIn(0, bmp.width - 1)
                                    var lastY =
                                        ((down.position.y / size.height) * bmp.height)
                                            .toInt()
                                            .coerceIn(0, bmp.height - 1)
                                    sendPointer(mask, lastX, lastY)
                                    down.consume()

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull() ?: break
                                        lastX =
                                            ((change.position.x / size.width) * bmp.width)
                                                .toInt()
                                                .coerceIn(0, bmp.width - 1)
                                        lastY =
                                            ((change.position.y / size.height) * bmp.height)
                                                .toInt()
                                                .coerceIn(0, bmp.height - 1)
                                        if (change.pressed) {
                                            sendPointer(mask, lastX, lastY)
                                            change.consume()
                                        } else {
                                            sendPointer(0, lastX, lastY)
                                            change.consume()
                                            break
                                        }
                                    }
                                }
                            }
                ) {
                    drawImage(
                        image = img,
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                        filterQuality = FilterQuality.Low,
                    )
                }
            } else {
                Text(
                    text = statusMsg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = OmarchyTokens.TextSecondary,
                )
            }
        }

        // Entrada de texto para o app X11
        Row(
            modifier = Modifier.fillMaxWidth().background(OmarchyTokens.BarBg).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = keyText,
                onValueChange = { keyText = it },
                placeholder = { Text("Enviar texto para janela X11...") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = {
                    val txt = keyText
                    keyText = ""
                    txt.forEach { ch -> sendKey(ch.code) }
                    sendKey(0xFF0D)
                },
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.WindowBg,
                border = androidx.compose.foundation.BorderStroke(1.dp, OmarchyTokens.Blue),
            ) {
                Text(
                    text = "Enviar",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }
    }
}
