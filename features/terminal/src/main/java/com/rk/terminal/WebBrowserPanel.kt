package com.rk.terminal

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens

private enum class BrowserDeviceMode(val label: String, val maxWidthDp: Int?, val desktopUa: Boolean) {
    FULL("full", null, false),
    MOBILE("cel", 390, false),
    TABLET("tab", 768, false),
    PC("pc", 1280, true),
}

private enum class BrowserDevTab(val label: String) {
    ELEMENTS("elements"),
    CONSOLE("console"),
    NETWORK("network"),
    STORAGE("storage"),
    DOM("perf/bugs"),
}

private data class BrowserLogItem(
    val tag: String,
    val text: String,
    val color: Color,
)

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

/**
 * Aba Web unificada (HTML local + navegador completo) em TUI leve:
 * - Barra de endereço compacta, modos de responsividade (full, cel, tab, pc)
 * - Código-fonte, editar arquivo local, compartilhar e DevTools (Console + Eval, Network, DOM/Bugs).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var urlInput by remember { mutableStateOf(WorkspaceState.currentWebUrl ?: "http://localhost:3000") }
    var currentUrl by remember { mutableStateOf(WorkspaceState.currentWebUrl ?: "") }
    var pageTitle by remember { mutableStateOf("web") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var deviceMode by remember { mutableStateOf(BrowserDeviceMode.FULL) }
    var showDevTools by remember { mutableStateOf(false) }
    var erudaEnabled by remember { mutableStateOf(true) }
    var showSource by remember { mutableStateOf(false) }
    var sourceCodeText by remember { mutableStateOf("") }
    var activeDevTab by remember { mutableStateOf(BrowserDevTab.CONSOLE) }
    var jsEvalInput by remember { mutableStateOf("") }
    var cssSelectorInput by remember { mutableStateOf("body > *") }
    var devToolsExpanded by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val consoleLogs = remember { mutableStateListOf<BrowserLogItem>() }
    val networkLogs = remember { mutableStateListOf<BrowserLogItem>() }
    val elementLogs = remember { mutableStateListOf<BrowserLogItem>() }
    val storageLogs = remember { mutableStateListOf<BrowserLogItem>() }
    val domAuditLogs = remember { mutableStateListOf<BrowserLogItem>() }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "about:blank"
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("file://") -> trimmed
            trimmed.startsWith("/") -> "file://$trimmed"
            trimmed.startsWith("localhost") || trimmed.startsWith("127.0.0.1") -> "http://$trimmed"
            else -> "https://$trimmed"
        }
    }

    fun navigate(target: String) {
        val url = normalizeUrl(target)
        showSource = false
        urlInput = url
        currentUrl = url
        WorkspaceState.currentWebUrl = url
        if (!url.startsWith("file://")) WorkspaceState.currentWebFile = null
        webViewRef?.loadUrl(url)
    }

    LaunchedEffect(WorkspaceState.currentWebUrl, webViewRef) {
        val target = WorkspaceState.currentWebUrl
        if (!target.isNullOrBlank() && target != currentUrl && webViewRef != null) {
            navigate(target)
        }
    }

    fun applyDeviceSettings(wv: WebView, mode: BrowserDeviceMode) {
        wv.settings.apply {
            userAgentString = if (mode.desktopUa) DESKTOP_USER_AGENT else null
            useWideViewPort = true
            loadWithOverviewMode = mode.desktopUa
        }
    }

    fun loadSourceView() {
        val localFile = WorkspaceState.currentWebFile
        if (localFile != null && localFile.isFile) {
            sourceCodeText = runCatching { localFile.readText().take(80_000) }.getOrDefault("Erro ao ler arquivo.")
            showSource = true
        } else {
            webViewRef?.evaluateJavascript("document.documentElement.outerHTML") { html ->
                sourceCodeText =
                    html?.removeSurrounding("\"")
                        ?.replace("\\n", "\n")
                        ?.replace("\\\"", "\"")
                        ?.take(80_000) ?: ""
                showSource = true
            }
        }
    }

    fun inspectElements(selector: String, highlight: Boolean = false) {
        val wv = webViewRef ?: return
        elementLogs.clear()
        val safeSel = selector.ifBlank { "body > *" }.replace("'", "\\'")
        val js =
            """
            (function() {
                try {
                    document.querySelectorAll('[data-armacy-hl]').forEach(function(e){
                        e.style.outline = e.getAttribute('data-armacy-hl') || '';
                        e.removeAttribute('data-armacy-hl');
                    });
                    var els = Array.from(document.querySelectorAll('$safeSel'));
                    var out = [];
                    els.slice(0, 40).forEach(function(el, i) {
                        if (${if (highlight) "true" else "false"}) {
                            el.setAttribute('data-armacy-hl', el.style.outline || '');
                            el.style.outline = '2px solid #FF2743';
                        }
                        var r = el.getBoundingClientRect();
                        var id = el.id ? '#' + el.id : '';
                        var cls = (el.className && typeof el.className === 'string') ? '.' + el.className.trim().split(/\s+/).slice(0, 2).join('.') : '';
                        var txt = (el.innerText || '').trim().replace(/\s+/g, ' ').slice(0, 40);
                        out.push('<' + el.tagName.toLowerCase() + id + cls + '> ' + Math.round(r.width) + 'x' + Math.round(r.height) + (txt ? ' "' + txt + '"' : ''));
                    });
                    return JSON.stringify({total: els.length, items: out});
                } catch(err) { return JSON.stringify({error: String(err)}); }
            })();
            """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            runCatching {
                val clean = raw?.removeSurrounding("\"")?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "{}"
                val obj = org.json.JSONObject(clean)
                if (obj.has("error")) {
                    elementLogs += BrowserLogItem("ERR", obj.optString("error"), OmarchyTokens.Red)
                } else {
                    elementLogs += BrowserLogItem("DOM", "${obj.optInt("total")} elementos para '$selector'", OmarchyTokens.Cyan)
                    val arr = obj.optJSONArray("items")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            elementLogs += BrowserLogItem("EL", arr.optString(i), OmarchyTokens.TextPrimary)
                        }
                    }
                }
            }.onFailure {
                elementLogs += BrowserLogItem("EL", raw ?: "sem resposta", OmarchyTokens.TextSecondary)
            }
        }
    }

    fun inspectStorage() {
        val wv = webViewRef ?: return
        storageLogs.clear()
        val js =
            """
            (function() {
                var ls = {}, ss = {};
                try { for (var i=0;i<localStorage.length;i++){ var k=localStorage.key(i); ls[k]=String(localStorage.getItem(k)).slice(0,120); } } catch(e){}
                try { for (var j=0;j<sessionStorage.length;j++){ var k2=sessionStorage.key(j); ss[k2]=String(sessionStorage.getItem(k2)).slice(0,120); } } catch(e){}
                return JSON.stringify({localStorage: ls, sessionStorage: ss, cookies: document.cookie || ''});
            })();
            """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            runCatching {
                val clean = raw?.removeSurrounding("\"")?.replace("\\\"", "\"")?.replace("\\\\", "\\") ?: "{}"
                val obj = org.json.JSONObject(clean)
                val ls = obj.optJSONObject("localStorage")
                val ss = obj.optJSONObject("sessionStorage")
                val ck = obj.optString("cookies")
                storageLogs += BrowserLogItem("CK", if (ck.isBlank()) "(sem cookies)" else ck, OmarchyTokens.Yellow)
                ls?.keys()?.forEach { k -> storageLogs += BrowserLogItem("LS", "$k = ${ls.optString(k)}", OmarchyTokens.Green) }
                ss?.keys()?.forEach { k -> storageLogs += BrowserLogItem("SS", "$k = ${ss.optString(k)}", OmarchyTokens.Cyan) }
                if ((ls?.length() ?: 0) == 0 && (ss?.length() ?: 0) == 0) {
                    storageLogs += BrowserLogItem("INFO", "localStorage/sessionStorage vazios", OmarchyTokens.TextMuted)
                }
            }
        }
    }

    fun injectEruda(wv: WebView?, autoShow: Boolean = false) {
        val target = wv ?: return
        val js =
            """
            (function(){
                if (window.eruda) { ${if (autoShow) "window.eruda.show();" else ""} return 'ready'; }
                var s = document.createElement('script');
                s.src = 'https://cdn.jsdelivr.net/npm/eruda';
                s.onload = function(){ eruda.init(); ${if (autoShow) "eruda.show();" else ""} };
                (document.body || document.head || document.documentElement).appendChild(s);
                return 'loading';
            })();
            """.trimIndent()
        target.evaluateJavascript(js, null)
    }

    fun toggleErudaOverlay() {
        erudaEnabled = true
        injectEruda(webViewRef, autoShow = true)
        consoleLogs += BrowserLogItem("DEV", "Eruda DevTools overlay ativado na página", OmarchyTokens.Mauve)
    }

    fun runDomAudit() {
        val wv = webViewRef ?: return
        domAuditLogs.clear()
        val auditJs =
            """
            (function() {
                var imgs = document.querySelectorAll('img');
                var noAlt = 0, brokenImgs = 0;
                imgs.forEach(function(i){ if(!i.alt) noAlt++; if(!i.complete || i.naturalWidth === 0) brokenImgs++; });
                var vp = document.querySelector('meta[name="viewport"]');
                return JSON.stringify({
                    title: document.title,
                    viewportW: window.innerWidth,
                    scrollW: document.documentElement.scrollWidth,
                    overflowX: document.documentElement.scrollWidth > window.innerWidth,
                    scripts: document.scripts.length,
                    links: document.links.length,
                    imgs: imgs.length,
                    noAlt: noAlt,
                    brokenImgs: brokenImgs,
                    viewport: vp ? vp.content : 'AUSENTE'
                });
            })();
            """.trimIndent()
        wv.evaluateJavascript(auditJs) { jsonStr ->
            domAuditLogs += BrowserLogItem("DOM", jsonStr ?: "sem resposta", OmarchyTokens.Cyan)
        }
    }

    Column(modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg)) {
        // ── Barra TUI compacta ───────────────────────────────────────────────
        Surface(color = OmarchyTokens.BarBg, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WebBtn("←") { webViewRef?.goBack() }
                    WebBtn("→") { webViewRef?.goForward() }
                    WebBtn("↻") { webViewRef?.reload() }

                    // Input TUI compacto de URL/caminho
                    Surface(
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(false),
                        modifier = Modifier.weight(1f).height(26.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                singleLine = true,
                                textStyle =
                                    TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = OmarchyTokens.TextPrimary,
                                    ),
                                cursorBrush = SolidColor(OmarchyTokens.Blue),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    WebBtn(stringResource(strings.go_btn), OmarchyTokens.Green) { navigate(urlInput) }
                }

                // ── Barra de Responsividade + Ferramentas ────────────────────
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BrowserDeviceMode.entries.forEach { mode ->
                        val active = !showSource && deviceMode == mode
                        Surface(
                            onClick = {
                                showSource = false
                                deviceMode = mode
                                webViewRef?.let {
                                    applyDeviceSettings(it, mode)
                                    if (currentUrl.isNotEmpty()) it.reload()
                                }
                            },
                            shape = OmarchyTokens.TagShape,
                            color = if (active) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                            border = OmarchyTokens.windowBorder(active),
                        ) {
                            Text(
                                text = mode.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    val errCount = consoleLogs.count { it.tag == "ERR" }
                    Surface(
                        onClick = { showDevTools = !showDevTools },
                        shape = OmarchyTokens.TagShape,
                        color = if (showDevTools) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                        border =
                            BorderStroke(
                                1.dp,
                                when {
                                    errCount > 0 -> OmarchyTokens.Red
                                    showDevTools -> OmarchyTokens.Yellow
                                    else -> OmarchyTokens.BorderInactive
                                },
                            ),
                    ) {
                        Text(
                            text = if (errCount > 0) "dev:$errCount!" else "dev:${consoleLogs.size}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (errCount > 0) OmarchyTokens.Red else OmarchyTokens.Yellow,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    Surface(
                        onClick = {
                            if (erudaEnabled) {
                                erudaEnabled = false
                                webViewRef?.evaluateJavascript("window.eruda && eruda.destroy();", null)
                            } else {
                                toggleErudaOverlay()
                            }
                        },
                        shape = OmarchyTokens.TagShape,
                        color = if (erudaEnabled) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                        border = BorderStroke(1.dp, if (erudaEnabled) OmarchyTokens.Mauve else OmarchyTokens.BorderInactive),
                    ) {
                        Text(
                            text = "eruda",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (erudaEnabled) OmarchyTokens.Mauve else OmarchyTokens.TextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }

                    WebBtn(
                        label =
                            if (showSource) stringResource(strings.preview_btn)
                            else stringResource(strings.source_btn),
                        color = if (showSource) OmarchyTokens.Mauve else OmarchyTokens.TextSecondary,
                    ) {
                        if (showSource) showSource = false else loadSourceView()
                    }

                    val localFile = WorkspaceState.currentWebFile
                    if (localFile != null && localFile.isFile) {
                        WebBtn(stringResource(strings.edit_btn), OmarchyTokens.Green) {
                            WorkspaceState.currentEditorFile = localFile
                            TilingManager.focusOrOpenSingle(WorkspaceMode.EDITOR)
                        }
                        WebBtn(stringResource(strings.send_btn), OmarchyTokens.Blue) {
                            runCatching {
                                val uri =
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        localFile,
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
                    }

                    listOf("localhost:3000", "localhost:8080").forEach { preset ->
                        WebBtn(preset, OmarchyTokens.TextMuted) { navigate(preset) }
                    }
                }

                if (pageProgress in 1..99) {
                    Box(
                        modifier =
                            Modifier.fillMaxWidth(pageProgress / 100f)
                                .height(2.dp)
                                .background(OmarchyTokens.Blue)
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderInactive)
            }
        }

        // ── Área Principal: WebView ou Código-Fonte ──────────────────────────
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().background(OmarchyTokens.VoidBg),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (showSource) {
                Column(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "┌─ fonte ($pageTitle)",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            color = OmarchyTokens.Mauve,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        WebBtn(stringResource(strings.omarchy_copy_lower), OmarchyTokens.Blue) {
                            clipboard.setText(AnnotatedString(sourceCodeText))
                            Toast.makeText(context, strings.omarchy_code_copied.getString(), Toast.LENGTH_SHORT).show()
                        }
                    }
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.windowBorder(false),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text(
                            text = sourceCodeText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = OmarchyTokens.TextPrimary,
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp),
                        )
                    }
                }
            } else {
                val applyViewportMeta: (WebView?, Int?) -> Unit = { wv, targetPx ->
                    if (wv != null && targetPx != null) {
                        val js =
                            "(function(){var m=document.querySelector('meta[name=\"viewport\"]');" +
                                "if(!m){m=document.createElement('meta');m.name='viewport';document.head&&document.head.appendChild(m);}" +
                                "if(m)m.setAttribute('content','width=$targetPx, initial-scale=1.0');})();"
                        wv.evaluateJavascript(js, null)
                    }
                }
                LaunchedEffect(deviceMode) {
                    applyViewportMeta(webViewRef, deviceMode.maxWidthDp)
                }
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    val targetW = deviceMode.maxWidthDp?.toFloat()
                    val availW = (maxWidth.value - 8f).coerceAtLeast(120f)
                    val availH = (maxHeight.value - if (targetW != null) 28f else 0f).coerceAtLeast(160f)
                    val fitScale =
                        if (targetW != null) (availW / targetW).coerceIn(0.15f, 1f)
                        else 1f
                    val frameW = if (targetW != null) (targetW * fitScale).dp else maxWidth
                    val frameH = availH.dp

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (targetW != null) {
                            Text(
                                text = "◈ ${deviceMode.label} · ${targetW.toInt()}px · ${(fitScale * 100).toInt()}%",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                                modifier = Modifier.padding(bottom = 3.dp),
                            )
                        }
                        Surface(
                            modifier =
                                if (targetW == null) Modifier.fillMaxSize()
                                else Modifier.width(frameW).height(frameH),
                            shape = OmarchyTokens.WindowShape,
                            border = if (deviceMode == BrowserDeviceMode.FULL) null else OmarchyTokens.windowBorder(true),
                            color = Color.White,
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize().clipToBounds(),
                                contentAlignment = Alignment.Center,
                            ) {
                                val webViewMod =
                                    if (targetW != null) {
                                        Modifier
                                            .requiredSize(targetW.dp, (availH / fitScale).dp)
                                            .graphicsLayer(scaleX = fitScale, scaleY = fitScale)
                                    } else {
                                        Modifier.fillMaxSize()
                                    }
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            WebView.setWebContentsDebuggingEnabled(true)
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
                                                        pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: (url ?: "web")
                                                        if (url != null) urlInput = url
                                                        applyViewportMeta(view, deviceMode.maxWidthDp)
                                                        if (erudaEnabled) injectEruda(view, autoShow = false)
                                                    }

                                                    override fun onReceivedError(
                                                        view: WebView?,
                                                        request: WebResourceRequest?,
                                                        error: WebResourceError?,
                                                    ) {
                                                        consoleLogs +=
                                                            BrowserLogItem(
                                                                "ERR",
                                                                "${error?.description ?: "Erro"} @ ${request?.url}",
                                                                OmarchyTokens.Red,
                                                            )
                                                    }

                                                    override fun onReceivedHttpError(
                                                        view: WebView?,
                                                        request: WebResourceRequest?,
                                                        errorResponse: WebResourceResponse?,
                                                    ) {
                                                        consoleLogs +=
                                                            BrowserLogItem(
                                                                "HTTP",
                                                                "${errorResponse?.statusCode} ${request?.url}",
                                                                OmarchyTokens.Yellow,
                                                            )
                                                    }

                                                    override fun shouldInterceptRequest(
                                                        view: WebView?,
                                                        request: WebResourceRequest?,
                                                    ): WebResourceResponse? {
                                                        if (request != null) {
                                                            val u = request.url.toString()
                                                            if (!u.startsWith("data:")) {
                                                                networkLogs += BrowserLogItem(request.method, u, OmarchyTokens.Cyan)
                                                                if (networkLogs.size > 150) networkLogs.removeAt(0)
                                                            }
                                                        }
                                                        return super.shouldInterceptRequest(view, request)
                                                    }
                                                }
                                            webChromeClient =
                                                object : WebChromeClient() {
                                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                        pageProgress = newProgress
                                                    }

                                                    override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                                        if (cm != null) {
                                                            val (tag, col) =
                                                                when (cm.messageLevel()) {
                                                                    ConsoleMessage.MessageLevel.ERROR -> "ERR" to OmarchyTokens.Red
                                                                    ConsoleMessage.MessageLevel.WARNING ->
                                                                        "WRN" to OmarchyTokens.Yellow
                                                                    else -> "LOG" to OmarchyTokens.Green
                                                                }
                                                            consoleLogs +=
                                                                BrowserLogItem(tag, "[L${cm.lineNumber()}] ${cm.message()}", col)
                                                            if (consoleLogs.size > 200) consoleLogs.removeAt(0)
                                                        }
                                                        return true
                                                    }
                                                }
                                            webViewRef = this
                                            val initial = WorkspaceState.currentWebUrl
                                            if (!initial.isNullOrBlank()) loadUrl(initial)
                                        }
                                    },
                                    modifier = webViewMod,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Painel DevTools Real (Elements / Console / Network / Storage / Perf) ─
        if (showDevTools) {
            HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderActive)
            Surface(
                color = OmarchyTokens.BarBg,
                modifier = Modifier.fillMaxWidth().height(if (devToolsExpanded) 340.dp else 220.dp),
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BrowserDevTab.entries.forEach { tab ->
                            val sel = activeDevTab == tab
                            Surface(
                                onClick = {
                                    activeDevTab = tab
                                    when (tab) {
                                        BrowserDevTab.ELEMENTS -> inspectElements(cssSelectorInput)
                                        BrowserDevTab.STORAGE -> inspectStorage()
                                        BrowserDevTab.DOM -> runDomAudit()
                                        else -> {}
                                    }
                                },
                                shape = OmarchyTokens.TagShape,
                                color = if (sel) OmarchyTokens.ElevatedBg else OmarchyTokens.WindowBg,
                                border = OmarchyTokens.windowBorder(sel),
                            ) {
                                Text(
                                    text = tab.label,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (sel) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }

                        WebBtn("eruda", OmarchyTokens.Mauve) { toggleErudaOverlay() }
                        WebBtn(if (devToolsExpanded) "[-]" else "[+]", OmarchyTokens.Blue) {
                            devToolsExpanded = !devToolsExpanded
                        }
                        if (activeDevTab == BrowserDevTab.DOM) {
                            WebBtn(stringResource(strings.omarchy_audit_lower), OmarchyTokens.Blue) { runDomAudit() }
                        } else if (activeDevTab == BrowserDevTab.STORAGE) {
                            WebBtn(stringResource(strings.omarchy_clear_ls_lower), OmarchyTokens.Red) {
                                webViewRef?.evaluateJavascript("localStorage.clear();sessionStorage.clear();") { inspectStorage() }
                            }
                        }
                        WebBtn(stringResource(strings.omarchy_clear_lower), OmarchyTokens.TextSecondary) {
                            when (activeDevTab) {
                                BrowserDevTab.ELEMENTS -> elementLogs.clear()
                                BrowserDevTab.CONSOLE -> consoleLogs.clear()
                                BrowserDevTab.NETWORK -> networkLogs.clear()
                                BrowserDevTab.STORAGE -> storageLogs.clear()
                                BrowserDevTab.DOM -> domAuditLogs.clear()
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val itemsToShow =
                        when (activeDevTab) {
                            BrowserDevTab.ELEMENTS -> elementLogs
                            BrowserDevTab.CONSOLE -> consoleLogs
                            BrowserDevTab.NETWORK -> networkLogs
                            BrowserDevTab.STORAGE -> storageLogs
                            BrowserDevTab.DOM -> domAuditLogs
                        }

                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(itemsToShow) { item ->
                            Text(
                                text = "[${item.tag}] ${item.text}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = item.color,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (activeDevTab == BrowserDevTab.ELEMENTS) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Surface(
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.WindowBg,
                                border = OmarchyTokens.windowBorder(false),
                                modifier = Modifier.weight(1f).height(26.dp),
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = cssSelectorInput,
                                        onValueChange = { cssSelectorInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = OmarchyTokens.TextPrimary),
                                        cursorBrush = SolidColor(OmarchyTokens.Cyan),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            WebBtn("query", OmarchyTokens.Cyan) { inspectElements(cssSelectorInput, highlight = false) }
                            WebBtn("highlight", OmarchyTokens.Red) { inspectElements(cssSelectorInput, highlight = true) }
                        }
                    } else if (activeDevTab == BrowserDevTab.CONSOLE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Surface(
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.WindowBg,
                                border = OmarchyTokens.windowBorder(false),
                                modifier = Modifier.weight(1f).height(26.dp),
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = jsEvalInput,
                                        onValueChange = { jsEvalInput = it },
                                        singleLine = true,
                                        textStyle =
                                            TextStyle(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.5.sp,
                                                color = OmarchyTokens.TextPrimary,
                                            ),
                                        cursorBrush = SolidColor(OmarchyTokens.Green),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            WebBtn("run", OmarchyTokens.Green) {
                                val code = jsEvalInput.trim()
                                if (code.isNotEmpty()) {
                                    consoleLogs += BrowserLogItem("IN", "> $code", OmarchyTokens.TextPrimary)
                                    webViewRef?.evaluateJavascript(code) { res ->
                                        consoleLogs += BrowserLogItem("OUT", res ?: "undefined", OmarchyTokens.Green)
                                    }
                                    jsEvalInput = ""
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
private fun WebBtn(label: String, color: Color = OmarchyTokens.TextPrimary, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = OmarchyTokens.TagShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.windowBorder(false),
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}
