package com.rk.terminal

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import com.rk.resources.getString
import com.rk.resources.strings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.rk.resources.drawables
import com.rk.theme.OmarchyTokens
import java.io.File

private enum class ViewportMode(val label: String) {
    FULL("Full"),
    MOBILE("390px"),
    TABLET("768px"),
}

private data class ConsoleLogEntry(
    val level: String,
    val message: String,
    val color: Color,
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlPreviewDialog(
    file: File,
    context: Context,
    onDismissRequest: () -> Unit,
    onOpenInEditor: ((File) -> Unit)? = null,
) {
    val fileUri = remember(file.absolutePath) { "file://${file.absolutePath}" }
    val clipboard = LocalClipboardManager.current

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf(file.name) }
    var viewport by remember { mutableStateOf(ViewportMode.FULL) }
    var showConsole by remember { mutableStateOf(false) }
    var showSource by remember { mutableStateOf(false) }
    var jsInput by remember { mutableStateOf("") }
    val consoleLogs = remember { mutableStateListOf<ConsoleLogEntry>() }

    val sourceText =
        remember(file.absolutePath, showSource) {
            if (showSource) runCatching { file.readText().take(80_000) }.getOrDefault(strings.omarchy_error_reading_file.getString())
            else ""
        }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(6.dp),
            shape = OmarchyTokens.WindowShape,
            color = OmarchyTokens.VoidBg,
            border = OmarchyTokens.windowBorder(true),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ── Top Bar Omarchy Web Studio ────────────────────────────────
                Surface(color = OmarchyTokens.BarBg, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pageTitle,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "html-studio · ${file.absolutePath}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = OmarchyTokens.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(strings.omarchy_back_btn),
                                    tint = OmarchyTokens.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.goForward() },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Avançar",
                                    tint = OmarchyTokens.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.reload() },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = stringResource(strings.omarchy_reload_btn),
                                    tint = OmarchyTokens.Blue,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(strings.omarchy_close),
                                    tint = OmarchyTokens.Red,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // ── Barra de Ferramentas (Viewport, Console, Código, Editar, Compartilhar, Externo) ──
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ViewportMode.entries.forEach { mode ->
                                val selected = !showSource && viewport == mode
                                StudioToolChip(
                                    label = mode.label,
                                    active = selected,
                                    accent = OmarchyTokens.Cyan,
                                ) {
                                    showSource = false
                                    viewport = mode
                                }
                            }

                            StudioToolChip(
                                label = "Console (${consoleLogs.size})",
                                active = showConsole,
                                accent = if (consoleLogs.any { it.level == "ERR" }) OmarchyTokens.Red else OmarchyTokens.Yellow,
                            ) {
                                showConsole = !showConsole
                            }

                            StudioToolChip(
                                label = if (showSource) "Preview" else "Código-Fonte",
                                active = showSource,
                                accent = OmarchyTokens.Mauve,
                            ) {
                                showSource = !showSource
                            }

                            if (onOpenInEditor != null) {
                                StudioToolChip(
                                    label = stringResource(strings.omarchy_edit_btn),
                                    active = false,
                                    accent = OmarchyTokens.Green,
                                ) {
                                    onDismissRequest()
                                    onOpenInEditor(file)
                                }
                            }

                            StudioToolChip(
                                label = stringResource(strings.share_action),
                                active = false,
                                accent = OmarchyTokens.Blue,
                            ) {
                                runCatching {
                                    val uri =
                                        FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file,
                                        )
                                    val share =
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/html"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                    context.startActivity(Intent.createChooser(share, strings.omarchy_share_html.getString()))
                                }
                            }

                            StudioToolChip(
                                label = stringResource(strings.omarchy_browser_btn),
                                active = false,
                                accent = OmarchyTokens.TextSecondary,
                            ) {
                                runCatching {
                                    val uri =
                                        FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file,
                                        )
                                    val intent =
                                        Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(uri, "text/html")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                    context.startActivity(Intent.createChooser(intent, strings.omarchy_open_with_browser.getString()))
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderInactive)
                    }
                }

                // ── Área Principal: WebView ou Código-Fonte ────────────────────
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().background(OmarchyTokens.VoidBg),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    if (showSource) {
                        Column(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                StudioToolChip(label = stringResource(strings.omarchy_copy_code), active = false, accent = OmarchyTokens.Blue) {
                                    clipboard.setText(AnnotatedString(sourceText))
                                    Toast.makeText(context, strings.omarchy_code_copied.getString(), Toast.LENGTH_SHORT).show()
                                }
                            }
                            Surface(
                                shape = OmarchyTokens.ModuleShape,
                                color = OmarchyTokens.WindowBg,
                                border = OmarchyTokens.windowBorder(false),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Text(
                                    text = sourceText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    color = OmarchyTokens.TextPrimary,
                                    modifier =
                                        Modifier.fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(10.dp),
                                )
                            }
                        }
                    } else {
                        val widthModifier =
                            when (viewport) {
                                ViewportMode.FULL -> Modifier.fillMaxSize()
                                ViewportMode.MOBILE -> Modifier.widthIn(max = 390.dp).fillMaxHeight()
                                ViewportMode.TABLET -> Modifier.widthIn(max = 768.dp).fillMaxHeight()
                            }
                        Surface(
                            modifier = widthModifier.padding(if (viewport == ViewportMode.FULL) 0.dp else 8.dp),
                            shape = if (viewport == ViewportMode.FULL) OmarchyTokens.TagShape else OmarchyTokens.WindowShape,
                            border = if (viewport == ViewportMode.FULL) null else OmarchyTokens.windowBorder(true),
                            color = Color.White,
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            allowFileAccess = true
                                            allowContentAccess = true
                                            builtInZoomControls = true
                                            displayZoomControls = false
                                            useWideViewPort = true
                                            loadWithOverviewMode = true
                                            cacheMode = WebSettings.LOAD_NO_CACHE
                                        }
                                        webViewClient =
                                            object : WebViewClient() {
                                                override fun onPageFinished(view: WebView?, url: String?) {
                                                    val t = view?.title?.takeIf { it.isNotBlank() }
                                                    if (t != null) pageTitle = t
                                                }

                                                override fun onReceivedError(
                                                    view: WebView?,
                                                    request: WebResourceRequest?,
                                                    error: WebResourceError?,
                                                ) {
                                                    consoleLogs +=
                                                        ConsoleLogEntry(
                                                            "ERR",
                                                            "${error?.description ?: strings.omarchy_network_error.getString()} (${request?.url})",
                                                            OmarchyTokens.Red,
                                                        )
                                                }
                                            }
                                        webChromeClient =
                                            object : WebChromeClient() {
                                                override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                                    if (cm != null) {
                                                        val (lvl, col) =
                                                            when (cm.messageLevel()) {
                                                                ConsoleMessage.MessageLevel.ERROR ->
                                                                    "ERR" to OmarchyTokens.Red
                                                                ConsoleMessage.MessageLevel.WARNING ->
                                                                    "WRN" to OmarchyTokens.Yellow
                                                                else -> "LOG" to OmarchyTokens.Cyan
                                                            }
                                                        consoleLogs +=
                                                            ConsoleLogEntry(
                                                                lvl,
                                                                "[L${cm.lineNumber()}] ${cm.message()}",
                                                                col,
                                                            )
                                                    }
                                                    return true
                                                }
                                            }
                                        webViewRef = this
                                        loadUrl(fileUri)
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                // ── Painel DevTools / Console JS ──────────────────────────────
                if (showConsole) {
                    HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderActive)
                    Surface(
                        color = OmarchyTokens.BarBg,
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "┌─ js-console",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Yellow,
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                StudioToolChip(label = stringResource(strings.omarchy_clear_title), active = false, accent = OmarchyTokens.TextSecondary) {
                                    consoleLogs.clear()
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(consoleLogs) { entry ->
                                    Text(
                                        text = "[${entry.level}] ${entry.message}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = entry.color,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedTextField(
                                    value = jsInput,
                                    onValueChange = { jsInput = it },
                                    placeholder = { Text("> eval JS (ex: document.title)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                StudioToolChip(label = "Run", active = true, accent = OmarchyTokens.Green) {
                                    val code = jsInput.trim()
                                    if (code.isNotEmpty()) {
                                        consoleLogs += ConsoleLogEntry("IN", "> $code", OmarchyTokens.TextPrimary)
                                        webViewRef?.evaluateJavascript(code) { res ->
                                            consoleLogs += ConsoleLogEntry("OUT", res ?: "undefined", OmarchyTokens.Green)
                                        }
                                        jsInput = ""
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioToolChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = OmarchyTokens.TagShape,
        color = if (active) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
        border = BorderStroke(1.dp, if (active) accent else OmarchyTokens.BorderInactive),
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) accent else OmarchyTokens.TextPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
