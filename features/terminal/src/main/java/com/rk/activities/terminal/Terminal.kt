package com.rk.activities.terminal

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.rk.UpdateManager
import com.rk.commands.ActionContext
import com.rk.commands.KeyCombination
import com.rk.commands.KeybindingsManager
import com.rk.exec.isTerminalInstalled
import com.rk.file.FilePermission
import com.rk.file.child
import com.rk.file.localBinDir
import com.rk.file.sandboxHomeDir
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.settings.Settings
import com.rk.theme.OmarchyTokens
import com.rk.theme.TuiProgressBar
import com.rk.terminal.NEXT_STAGE
import com.rk.terminal.ROOTFS_ARM
import com.rk.terminal.ROOTFS_ARM64
import com.rk.terminal.ROOTFS_ARM64_SHA256
import com.rk.terminal.ROOTFS_ARM_SHA256
import com.rk.terminal.ROOTFS_X64
import com.rk.terminal.ROOTFS_X64_SHA256
import com.rk.terminal.SessionService
import com.rk.terminal.TerminalBackEnd
import com.rk.terminal.TerminalScreen
import com.rk.terminal.WorkspaceMode
import com.rk.terminal.WorkspaceState
import com.rk.terminal.changeSession
import com.rk.terminal.getNextStage
import com.rk.theme.XedTheme
import com.rk.utils.AppDialogHost
import com.rk.utils.errorDialog
import com.rk.utils.getTempDir
import com.rk.utils.toast
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class Terminal : AppCompatActivity() {
    var sessionBinder by mutableStateOf<WeakReference<SessionService.SessionBinder>?>(null)
    var isBound = false

    // Estado do drawer (aba + pasta do explorador) guardado na Activity, não na
    // composição: o onStop() desencaixa o serviço e o setContent desmonta a árvore
    // Compose inteira (só compõe com sessionBinder != null). Um rememberSaveable
    // dentro do drawer perdia o valor e voltava pra /sdcard toda vez que o
    // usuário saía do app (Build, Settings, app externo) e voltava.
    var explorerTab by mutableIntStateOf(0)
    var explorerPath by mutableStateOf(if (File("/sdcard").exists()) "/sdcard" else sandboxHomeDir().absolutePath)

    val serviceConnection =
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val binder = service as SessionService.SessionBinder
                sessionBinder = WeakReference(binder)
                isBound = true
                // Restore saved sessions from previous runs before handling the
                // intent, so the screen picks the last active session instead of
                // a fresh "main". The shells themselves spawn off the main thread
                // (restoreSessions); Compose snapshot state (sessionList/
                // currentSession) is only mutated on the main thread.
                if (binder.getService().sessionList.isEmpty()) {
                    binder.restoreSessions(this@Terminal)
                }
                handleIntent(intent)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                isBound = false
                sessionBinder = null
            }
        }

    override fun onStart() {
        super.onStart()
        ContextCompat.startForegroundService(this, Intent(this, SessionService::class.java))

        Intent(this, SessionService::class.java).also { intent ->
            bindService(intent, serviceConnection, BIND_AUTO_CREATE)
        }

        // Auto-update check (throttled to once per day inside).
        UpdateManager.checkForUpdates(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        instance = this
        isForeground = true
        val targetLang = java.util.Locale.forLanguageTag(com.rk.settings.Settings.current_lang).language
        val currentLang = resources.configuration.locales[0].language
        if (targetLang.isNotBlank() && currentLang != targetLang) {
            recreate()
        }
    }

    fun handleIntent(intent: Intent) {
        this.intent = intent

        val binder = sessionBinder?.get() ?: return
        // Service still restoring saved sessions: defer deep-link / SEND / cwd
        // handling until restore lands, so a raced intent no longer creates a
        // duplicate fresh session (deep link) or writes into an empty session
        // map (SEND/cwd, silently dropped).
        if (binder.getService().restorePending) {
            binder.getService().onRestored { handleIntent(intent) }
            return
        }

        if (intent.getBooleanExtra("open_build", false)) {
            intent.removeExtra("open_build")
            com.rk.terminal.WorkspaceState.currentMode = com.rk.terminal.WorkspaceMode.BUILD
            if (
                com.rk.build.BuildRunner.status.value == com.rk.build.BuildRunner.Status.RUNNING ||
                    com.rk.build.BuildRunner.logger.lines.value.isNotEmpty() ||
                    com.rk.terminal.GradleMonitor.recentLogs.isNotEmpty()
            ) {
                com.rk.build.BuildActivity.start(
                    this,
                    com.rk.terminal.WorkspaceState.activeProjectDir,
                    openLogsOnly = true,
                )
            }
        }

        if (intent.data?.scheme == "xyzterm") {
            handleDeepLink(intent.data ?: return)
            return
        }

        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            lifecycleScope.launch(Dispatchers.Main) {
                val id = binder.getService().currentSession.value
                // A tela inicial pode estar na tela com o TerminalView fora da
                // composição — cria a sessão se ainda não existir em vez de
                // descartar o texto compartilhado.
                val session =
                    binder.getSession(id) ?: binder.createSession(id, TerminalBackEnd(), this@Terminal).session
                session.write(text)
                WorkspaceState.currentMode = WorkspaceMode.TERMINAL
            }
            return
        }

        val pwd = intent.getStringExtra("cwd") ?: return

        val sessionId = File(pwd).name

        lifecycleScope.launch(Dispatchers.Main) {
            val client = TerminalBackEnd()
            val info = binder.getSessionInfoByPwd(pwd) ?: binder.createSession(sessionId, client, this@Terminal)

            this@Terminal.changeSession(info.id)
            WorkspaceState.currentMode = WorkspaceMode.TERMINAL
            setIntent(intent)
        }
    }

    /**
     * Handles xyzterm:// URIs: xyzterm://run?cmd=<command> write command to the current session
     * xyzterm://session/<name>?cmd=<cmd> create or switch to session <name>, optionally run <cmd>
     */
    private fun handleDeepLink(uri: Uri) {
        val binder = sessionBinder?.get() ?: return
        when (uri.host) {
            "session" -> {
                val name = uri.lastPathSegment?.trim().orEmpty()
                // ponytail: deep-link session name is attacker-controlled; reject traversal
                // and special segments before they reach MkSession.childSafe / deleteRecursively.
                if (name.isEmpty() || name == "." || name == ".." || name.contains("/") || name.contains("\\")) {
                    return
                }
                lifecycleScope.launch(Dispatchers.Main) {
                    if (name !in binder.getService().sessionList) {
                        binder.createSession(name, TerminalBackEnd(), this@Terminal)
                    }
                    this@Terminal.changeSession(name)
                }
            }
        // "run" and "?cmd=" intentionally dropped: a BROWSABLE link writing commands
        // into a live session is unprompted command execution inside the sandbox.
        }
    }

    override fun onStop() {
        super.onStop()
        isForeground = false
        if (isBound) {
            unbindService(serviceConnection)
            isBound = false
            sessionBinder = null
        }
    }

    private fun needsNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private var activityRef = WeakReference<Terminal?>(null)
        var instance: Terminal?
            get() = activityRef.get()
            private set(value) {
                activityRef = WeakReference(value)
            }

        /** True while the terminal UI is visible; gates bell notifications. */
        var isForeground = false
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        } else {
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        }
                }
        }
        instance = this

        if (needsNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            XedTheme {
                AppDialogHost()

                Surface(modifier = Modifier.fillMaxSize(), color = com.rk.theme.OmarchyTokens.VoidBg) {
                    if (sessionBinder != null) {
                        LaunchedEffect(Unit) { FilePermission.verifyStoragePermission(this@Terminal) }
                        TerminalScreenHost(this)
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = com.rk.theme.OmarchyTokens.WindowShape,
                                color = com.rk.theme.OmarchyTokens.WindowBg,
                                border = com.rk.theme.OmarchyTokens.windowBorder(true),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = stringResource(strings.service_connection_error),
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        color = com.rk.theme.OmarchyTokens.TextPrimary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(onClick = { recreate() }) { Text(text = stringResource(strings.retry)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Runtime keybinding dispatch. Hooked at activity level: the native
        // TerminalView consumes hardware keys in its own dispatch path, so
        // Compose-level onPreviewKeyEvent would never see them. Only exact
        // matches fire, and auto-repeat is ignored.
        if (event != null && event.repeatCount == 0) {
            val command = KeybindingsManager.findCommandForKey(KeyCombination.fromEvent(event))
            if (command != null && command.isEnabled() && command.isSupported()) {
                command.performCommand(ActionContext(this))
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        if (!isFinishing) {
            super.onDestroy()
            return
        }

        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        FilePermission.onRequestPermissionsResult(requestCode, grantResults, lifecycleScope, this)
    }

    var progressText by mutableStateOf(strings.installing.getString())
    var installNextStage by mutableStateOf<NEXT_STAGE?>(null)

    @OptIn(DelicateCoroutinesApi::class)
    @Composable
    fun TerminalScreenHost(context: Context) {
        var currentFileName by remember { mutableStateOf("") }
        var downloadedBytes by remember { mutableLongStateOf(0L) }
        var totalBytes by remember { mutableLongStateOf(0L) }
        var unsupportedCpu by remember { mutableStateOf(false) }
        var downloadStarted by remember { mutableStateOf(false) }
        var ubuntuInstalled by remember { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(Unit) { ubuntuInstalled = withContext(Dispatchers.IO) { isTerminalInstalled() } }

        // Helper function to format bytes to MB string
        fun formatBytesToMB(bytes: Long): String {
            return "%.2f".format(bytes / (1024.0 * 1024.0))
        }

        fun startInstall() {
            progressText = strings.installing.getString()
            downloadStarted = true

            lifecycleScope.launch(Dispatchers.Main) {
                val abi = Build.SUPPORTED_ABIS

                val rootfs =
                    when {
                        abi.contains("x86_64") -> ROOTFS_X64 to ROOTFS_X64_SHA256
                        abi.contains("arm64-v8a") -> ROOTFS_ARM64 to ROOTFS_ARM64_SHA256
                        abi.contains("armeabi-v7a") -> ROOTFS_ARM to ROOTFS_ARM_SHA256
                        else -> {
                            unsupportedCpu = true
                            return@launch
                        }
                    }

                val filesToDownload =
                    mutableListOf(
                        DownloadFile(
                            url = rootfs.first,
                            outputFile = getTempDir().child("sandbox.tar.gz"),
                            sha256 = rootfs.second,
                        )
                    )

                try {
                    setupEnvironment(
                        context = context,
                        filesToDownload = filesToDownload,
                        onProgress = { fileName, downloaded, total ->
                            downloadedBytes = downloaded
                            totalBytes = total
                            currentFileName = fileName

                            if (total > 0) {
                                val downloadedMB = formatBytesToMB(downloaded)
                                val totalMB = formatBytesToMB(total)
                                progressText =
                                    "${strings.downloading.getString()} ${fileName.removeSuffix(".so").removePrefix("lib")} ($downloadedMB/$totalMB MB)"
                            }
                        },
                        onComplete = {
                            installNextStage = it
                            ubuntuInstalled = it != NEXT_STAGE.NONE || isTerminalInstalled()
                        },
                        onError = { error, file ->
                            when (error) {
                                is UnknownHostException -> {
                                    toast(strings.network_err.getString())
                                }

                                is SocketTimeoutException -> {
                                    errorDialog(strings.timeout)
                                }

                                else -> {
                                    error.printStackTrace()
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        if (file?.absolutePath?.contains(localBinDir().absolutePath) == true) {
                                            localBinDir().deleteRecursively()
                                        }

                                        if (file?.name == "sandbox.tar.gz") {
                                            // Drop only the bad tarball so the retry
                                            // starts clean. Never wipe sandboxDir()
                                            // here: it may hold a working rootfs
                                            // from an earlier successful install,
                                            // and a transient download failure must
                                            // not destroy it.
                                            File(getTempDir(), "sandbox.tar.gz").delete()
                                        }
                                    }
                                    errorDialog(msg = strings.setup_failed.getFilledString(error.message))
                                }
                            }
                            downloadStarted = false
                        },
                    )
                } catch (e: Exception) {
                    if (e is UnknownHostException) {
                        toast(strings.network_err.getString())
                    } else if (e is SocketTimeoutException) {
                        errorDialog(strings.timeout)
                    } else {
                        e.printStackTrace()
                        toast(strings.setup_failed.getFilledString(e.message))
                    }
                    downloadStarted = false
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val context = LocalContext.current
            val activity = context as? Activity

            DisposableEffect(Settings.fullscreen) {
                if (Settings.terminal_keep_screen_on) {
                    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }

                // Fullscreen mode: hide the status bar, swipe to reveal (toggle in
                // app settings). Re-applies when the toggle changes.
                val insetsController =
                    activity?.window?.let { window ->
                        WindowInsetsControllerCompat(window, window.decorView).also { controller ->
                            if (Settings.fullscreen) {
                                controller.hide(WindowInsetsCompat.Type.systemBars())
                                controller.systemBarsBehavior =
                                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            }
                        }
                    }

                onDispose {
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    insetsController?.show(WindowInsetsCompat.Type.systemBars())
                }
            }

            when {
                unsupportedCpu -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(strings.unsupported_cpu),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(strings.unsupported_cpu_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { finishAffinity() }) { Text(text = stringResource(strings.ok)) }
                    }
                }

                installNextStage != null && (installNextStage != NEXT_STAGE.NONE || ubuntuInstalled == true) -> {
                    TerminalScreen(terminalActivity = this@Terminal)
                }

                ubuntuInstalled == null && !downloadStarted -> {
                    // Checando sandbox em IO: mantém fundo escuro sem piscar tela de instalação
                    Box(modifier = Modifier.fillMaxSize())
                }

                downloadStarted -> {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(text = progressText, style = MaterialTheme.typography.bodyLarge)

                            Spacer(modifier = Modifier.height(16.dp))

                            TuiProgressBar(
                                progress = if (totalBytes > 0) downloadedBytes.toFloat() / totalBytes else null,
                                widthChars = 22,
                                color = OmarchyTokens.Cyan,
                                showPercent = totalBytes > 0,
                                fontSize = 12.sp,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }

                        Text(
                            text = stringResource(strings.warn_dont_leave_setup),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier =
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).safeDrawingPadding(),
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                ubuntuInstalled == true -> {
                    TerminalScreen(terminalActivity = this@Terminal)
                }

                else -> {
                    // Ubuntu not installed and no download in progress: TUI box
                    Box(
                        modifier = Modifier.fillMaxSize().padding(20.dp).semantics(mergeDescendants = true) {},
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = com.rk.theme.OmarchyTokens.WindowShape,
                            color = com.rk.theme.OmarchyTokens.WindowBg,
                            border = com.rk.theme.OmarchyTokens.windowBorder(true),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "┌─ ${stringResource(strings.install_ubuntu_optional)}",
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    color = com.rk.theme.OmarchyTokens.Blue,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.semantics { heading() },
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(strings.install_ubuntu_optional_desc),
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    color = com.rk.theme.OmarchyTokens.TextSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(onClick = { startInstall() }) { Text(text = stringResource(strings.install)) }
                                Spacer(modifier = Modifier.height(6.dp))
                                TextButton(onClick = { finishAffinity() }) { Text(text = stringResource(strings.not_now)) }
                            }
                        }
                    }
                }
            }
        }
    }

    data class DownloadFile(val url: String, val outputFile: File, val sha256: String? = null)

    @OptIn(DelicateCoroutinesApi::class)
    private suspend fun setupEnvironment(
        context: Context,
        filesToDownload: List<DownloadFile>,
        onProgress: (fileName: String, downloadedBytes: Long, totalBytes: Long) -> Unit,
        onComplete: (NEXT_STAGE) -> Unit,
        onError: (Exception, File?) -> Unit,
    ) {
        var currentFile: File? = null

        withContext(Dispatchers.IO) {
            try {
                var completedFiles = 0

                filesToDownload.forEach { file ->
                    val outputFile = file.outputFile
                    currentFile = outputFile

                    outputFile.parentFile?.mkdirs()

                    if (!outputFile.exists() || !isValidGzip(outputFile) || !sha256Matches(outputFile, file.sha256)) {
                        // Existing file is a leftover from a killed download, a
                        // pre-resume version, or a stale rootfs from an older app
                        // release (hash mismatch): discard it, the download writes
                        // a .part sibling and only renames it once verified.
                        outputFile.delete()
                        downloadFile(
                            url = file.url,
                            outputFile = outputFile,
                            onProgress = { downloaded, total -> onProgress(file.outputFile.name, downloaded, total) },
                        )
                    } else {
                        // Report existing file as already downloaded
                        onProgress(file.outputFile.name, outputFile.length(), outputFile.length())
                    }
                    completedFiles++

                    if (file.sha256 != null && !sha256Matches(outputFile, file.sha256)) {
                        outputFile.delete()
                        throw Exception("Rootfs checksum mismatch: ${outputFile.name}")
                    }

                    runCatching { outputFile.setExecutable(true) }.onFailure { it.printStackTrace() }
                }

                val stage = getNextStage(this@Terminal)
                onComplete(stage)
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) { onError(e, currentFile) }
                if (currentFile?.exists() == true) {
                    currentFile.delete()
                }
            }
        }
    }

    private suspend fun downloadFile(
        url: String,
        outputFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            val client =
                OkHttpClient.Builder()
                    .connectTimeout(1, TimeUnit.MINUTES)
                    .readTimeout(1, TimeUnit.MINUTES)
                    .writeTimeout(1, TimeUnit.MINUTES)
                    .callTimeout(10, TimeUnit.MINUTES)
                    .build()

            // Download to a .part sibling: a killed download leaves a resumable
            // partial, and a partial can never be mistaken for a complete rootfs.
            val partFile = File(outputFile.parentFile, outputFile.name + ".part")

            // Resume from where the previous attempt stopped; the server answers
            // 206 with the remainder, or 200 if it ignores the Range header.
            val rangeStart = if (partFile.exists()) partFile.length() else 0L
            val request =
                Request.Builder().url(url).apply { if (rangeStart > 0) header("Range", "bytes=$rangeStart-") }.build()

            var startedAt = 0L
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    206 -> startedAt = rangeStart
                    200 -> {
                        startedAt = 0
                        partFile.delete()
                    }
                    416 -> {
                        // Server reports nothing past what we already have: the
                        // partial is complete, integrity is verified below.
                    }
                    else -> {
                        // e.g. 404 after a re-release: the partial is stale, drop
                        // it so the next attempt starts clean.
                        partFile.delete()
                        throw Exception("Failed to download file: ${response.code}")
                    }
                }

                val body = response.body
                // contentLength is -1 when the server omits it: propagate -1 as
                // "unknown" (callers guard total > 0) instead of a bogus total
                // that would push progress past 100%.
                val contentLength = body.contentLength()
                val totalBytes = if (contentLength < 0) -1 else startedAt + contentLength

                var downloadedBytes = startedAt
                // Throttle progress: hopping to the main thread and recomposing the
                // progress UI on every 8 KiB block (tens of thousands of times for a
                // 200-400 MB rootfs) janks the setup screen. Emit at most every ~250ms
                // and always send the final 100% update.
                val THROTTLE_MS = 250L
                var lastEmit = 0L

                FileOutputStream(partFile, startedAt > 0).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8 * 1024)
                        var bytesRead: Int

                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            downloadedBytes += bytesRead
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastEmit >= THROTTLE_MS) {
                                lastEmit = now
                                withContext(Dispatchers.Main) { onProgress(downloadedBytes, totalBytes) }
                            }
                        }
                        withContext(Dispatchers.Main) { onProgress(downloadedBytes, totalBytes) }
                    }
                }
            }

            // Reading the file to EOF verifies the gzip CRC-32 trailer: a stream
            // cut short cannot pass, so the file is only promoted to the real name
            // once it is actually complete and uncorrupted.
            if (!isValidGzip(partFile)) {
                partFile.delete()
                throw Exception("Downloaded file failed integrity check: ${outputFile.name}")
            }
            if (!partFile.renameTo(outputFile)) {
                throw Exception("Failed to move downloaded file: ${outputFile.name}")
            }
        }
    }

    private fun isValidGzip(file: File): Boolean = runCatching {
        GZIPInputStream(file.inputStream()).use { input ->
            val buffer = ByteArray(8 * 1024)
            while (input.read(buffer) != -1) {
                // Drain to EOF: GZIPInputStream only verifies the trailer CRC
                // once the stream is fully consumed.
            }
        }
    }
        .isSuccess

    private fun sha256Matches(file: File, expectedSha256: String?): Boolean {
        if (expectedSha256.isNullOrEmpty()) return true
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8 * 1024)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }.equals(expectedSha256, ignoreCase = true)
        }
            .getOrElse {
                it.printStackTrace()
                false
            }
    }
}
