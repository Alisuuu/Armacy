package com.rk.terminal

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.session.MediaSessionManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.rk.exec.ShellUtils
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Program
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.runtime.WidgetInstance
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Volatile
internal var owlTorchEnabled: Boolean = false

internal val owlLatchedModifiers = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
internal val owlRecentPackages = java.util.Collections.synchronizedList(mutableListOf<String>())

private fun recordRecentPackage(pkg: String) {
    if (pkg.isBlank()) return
    synchronized(owlRecentPackages) {
        owlRecentPackages.remove(pkg)
        owlRecentPackages.add(0, pkg)
        while (owlRecentPackages.size > 20) owlRecentPackages.removeAt(owlRecentPackages.lastIndex)
    }
}

internal fun executeOwlAction(
    context: Context,
    scope: CoroutineScope,
    instProvider: () -> WidgetInstance?,
    prog: Program,
    actionName: String,
    args: List<Value>,
    onRefreshRequest: () -> Unit,
    onOpenScreen: (() -> Unit)?,
    onDismissRunner: (() -> Unit)?,
    onRequestPermissions: (Array<String>) -> Unit,
    onSpeechAction: (String) -> Unit,
) {
    val cmdArg = args.firstOrNull()?.takeIf { it != dev.omalauncher.widgets.lang.Null }?.toString().orEmpty()
    when (actionName.lowercase(Locale.ROOT)) {
        "terminal" -> {
            val existingTerm = TilingManager.windows.firstOrNull { it.mode == WorkspaceMode.TERMINAL }
            if (existingTerm != null && TilingManager.windows.size > 1) {
                TilingManager.focusedId = existingTerm.id
                WorkspaceState.currentMode = WorkspaceMode.TERMINAL
            } else {
                onDismissRunner?.invoke()
                TilingManager.focusOrOpenSingle(WorkspaceMode.TERMINAL)
            }
            if (cmdArg.isNotBlank()) {
                val fullCmd = "$cmdArg\n"
                val sess = terminalView.get()?.mTermSession
                if (sess != null) {
                    sess.write(fullCmd)
                } else {
                    WorkspaceState.pendingTerminalCommand = fullCmd
                }
            }
        }
        "copy" -> {
            if (cmdArg.isNotBlank()) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("owl", cmdArg))
            }
        }
        "toast", "notify" -> {
            val msg =
                if (args.size >= 2) "${args[0]}: ${args[1]}"
                else cmdArg
            if (msg.isNotBlank()) {
                scope.launch(Dispatchers.Main) {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
        "launch", "app", "androidapp", "launcher" -> {
            if (cmdArg.isNotBlank()) {
                runCatching {
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(cmdArg)
                        ?: findLaunchIntentByLabel(context, cmdArg)
                    launchIntent?.let {
                        it.component?.packageName?.let(::recordRecentPackage)
                        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(it)
                    }
                }
            }
        }
        "screen" -> onOpenScreen?.invoke()
        "close", "back" -> onDismissRunner?.invoke()
        "refresh" -> onRefreshRequest()
        "sound" -> {
            if (cmdArg.isNotBlank()) {
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        val bytes =
                            if (cmdArg.startsWith("asset:")) prog.asset(cmdArg.removePrefix("asset:"))
                            else File(cmdArg).takeIf { it.isFile }?.readBytes()
                        if (bytes != null) {
                            val tmp = File(context.cacheDir, "owl_sfx_${cmdArg.hashCode()}.wav")
                            tmp.writeBytes(bytes)
                            val mp = MediaPlayer()
                            mp.setDataSource(tmp.absolutePath)
                            mp.setOnCompletionListener { it.release() }
                            mp.prepare()
                            mp.start()
                        }
                    }
                }
            }
        }
        "volume" -> handleVolumeAction(context, args, cmdArg)
        "torch" -> handleTorchAction(context, args, cmdArg)
        "dnd" -> handleDndAction(context, args, cmdArg)
        "share" -> {
            if (cmdArg.isNotBlank()) {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, cmdArg)
                }
                val chooser = Intent.createChooser(sendIntent, "Compartilhar").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(chooser) }
            }
        }
        "haptic", "vibrate" -> {
            val ms =
                when (cmdArg.lowercase(Locale.ROOT)) {
                    "light" -> 18L
                    "strong" -> 65L
                    else -> 35L
                }
            val amp =
                when (cmdArg.lowercase(Locale.ROOT)) {
                    "light" -> 80
                    "strong" -> 255
                    else -> VibrationEffect.DEFAULT_AMPLITUDE
                }
            runCatching {
                val vib =
                    if (Build.VERSION.SDK_INT >= 31) {
                        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                    } else {
                        @Suppress("DEPRECATION")
                        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    }
                vib?.vibrate(VibrationEffect.createOneShot(ms, amp))
            }
        }
        "settings" -> handleSettingsAction(context, cmdArg)
        "media" -> handleMediaAction(context, args, cmdArg)
        "notification" -> handleNotificationAction(context, args)
        "workapps" -> handleWorkAppsAction(context, cmdArg)
        "latch" -> handleLatchAction(cmdArg, args.getOrNull(1)?.toString())
        "web" -> {
            val wv = instProvider()?.activeBrowser?.webView
            if (wv != null) {
                scope.launch(Dispatchers.Main) {
                    when (cmdArg.lowercase(Locale.ROOT)) {
                        "back" -> if (wv.canGoBack()) wv.goBack()
                        "forward" -> if (wv.canGoForward()) wv.goForward()
                        "reload" -> wv.reload()
                        "stop" -> wv.stopLoading()
                    }
                }
            }
        }
        "ask" -> {
            if (cmdArg.isNotBlank()) {
                WorkspaceState.currentMode = WorkspaceMode.TERMINAL
                onDismissRunner?.invoke()
                val esc = cmdArg.replace("'", "'\"'\"'")
                terminalView.get()?.mTermSession?.write("opencode --prompt '$esc'\n")
            }
        }
        "run", "cmd", "exec" -> {
            if (cmdArg.isNotBlank()) {
                scope.launch(Dispatchers.IO) {
                    ShellUtils.runUbuntu("/bin/bash", "-c", cmdArg, timeoutSeconds = 60)
                    withContext(Dispatchers.Main) { onRefreshRequest() }
                }
            }
        }
        "open", "url", "browse" -> {
            if (cmdArg.isNotBlank()) {
                if (cmdArg.startsWith("http://") || cmdArg.startsWith("https://")) {
                    WorkspaceState.currentWebUrl = cmdArg
                    WorkspaceState.currentMode = WorkspaceMode.WEB
                    onDismissRunner?.invoke()
                } else {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(cmdArg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                }
            }
        }
        "typetext" -> {
            if (cmdArg.isNotEmpty()) {
                terminalView.get()?.mTermSession?.write(cmdArg)
            }
        }
        "presskey" -> {
            val seq = mapOwlKeyToTerminalSeq(cmdArg)
            if (seq != null) {
                terminalView.get()?.mTermSession?.write(seq)
            }
        }
        "appaction" -> {
            val sub = cmdArg.lowercase(Locale.ROOT)
            val pkg = args.getOrNull(1)?.toString().orEmpty()
            if (pkg.isNotBlank()) {
                when (sub) {
                    "info" -> {
                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(i) }
                    }
                    "uninstall", "remove" -> {
                        val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(i) }
                    }
                    "share" -> {
                        val i = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "https://play.google.com/store/apps/details?id=$pkg")
                        }
                        runCatching { context.startActivity(Intent.createChooser(i, "Compartilhar app").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
            }
        }
        "speech" -> onSpeechAction(cmdArg.lowercase(Locale.ROOT))
        "location" -> {
            if (cmdArg.equals("request", ignoreCase = true)) {
                onRequestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
        }
        "steps" -> {
            if (cmdArg.equals("request", ignoreCase = true) && Build.VERSION.SDK_INT >= 29) {
                onRequestPermissions(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION))
            }
        }
        "calendar" -> {
            if (cmdArg.equals("request", ignoreCase = true)) {
                onRequestPermissions(arrayOf(Manifest.permission.READ_CALENDAR))
            } else if (cmdArg.equals("open", ignoreCase = true)) {
                val i = Intent(Intent.ACTION_VIEW).setData(CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(i) }
            }
        }
        "calls" -> {
            when (cmdArg.lowercase(Locale.ROOT)) {
                "request" -> onRequestPermissions(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS))
                "call" -> {
                    val raw = extractNumberFromArg(args.getOrNull(1))
                    if (raw.isNotBlank()) {
                        val hasCall = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                        val action = if (hasCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
                        runCatching {
                            context.startActivity(Intent(action, Uri.parse("tel:$raw")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
                "contact" -> {
                    val raw = extractNumberFromArg(args.getOrNull(1))
                    if (raw.isNotBlank()) {
                        val i = Intent(Intent.ACTION_VIEW, Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(raw)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(i) }
                    }
                }
            }
        }
        "sms" -> {
            when (cmdArg.lowercase(Locale.ROOT)) {
                "request" -> onRequestPermissions(arrayOf(Manifest.permission.READ_SMS))
                "open", "send" -> {
                    val number = extractNumberFromArg(args.getOrNull(1))
                    val body = args.getOrNull(2)?.toString().orEmpty()
                    val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
                        if (body.isNotBlank()) putExtra("sms_body", body)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(i) }
                }
            }
        }
    }
}

private fun extractNumberFromArg(v: Value?): String =
    when (v) {
        is Obj -> (v.fields["number"] ?: v.fields["address"] ?: v.fields["phone"] ?: v.fields["name"])?.toString().orEmpty()
        else -> v?.toString().orEmpty()
    }

private fun findLaunchIntentByLabel(context: Context, label: String): Intent? {
    val pm = context.packageManager
    val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val match = pm.queryIntentActivities(main, 0).firstOrNull {
        it.loadLabel(pm).toString().equals(label, ignoreCase = true)
    } ?: return null
    return pm.getLaunchIntentForPackage(match.activityInfo.packageName)
}

private fun handleVolumeAction(context: Context, args: List<Value>, cmdArg: String) {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val streamName = (args.getOrNull(1) as? Str)?.v?.lowercase(Locale.ROOT)
    val stream =
        when (streamName) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "notification" -> AudioManager.STREAM_NOTIFICATION
            "call" -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.STREAM_MUSIC
        }
    val cur = am.getStreamVolume(stream)
    val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
    when (cmdArg.lowercase(Locale.ROOT)) {
        "up" -> am.setStreamVolume(stream, (cur + 1).coerceAtMost(max), 0)
        "down" -> am.setStreamVolume(stream, (cur - 1).coerceAtLeast(0), 0)
        "mute" -> am.setStreamVolume(stream, 0, 0)
        "unmute" -> am.setStreamVolume(stream, (max / 2).coerceAtLeast(1), 0)
        "toggle" -> am.setStreamVolume(stream, if (cur > 0) 0 else (max / 2).coerceAtLeast(1), 0)
        else -> {
            val pct = (args.getOrNull(0) as? Num)?.v ?: cmdArg.toDoubleOrNull()
            if (pct != null) {
                val target = ((pct.coerceIn(0.0, 100.0) / 100.0) * max).toInt()
                am.setStreamVolume(stream, target, 0)
            }
        }
    }
}

private fun handleTorchAction(context: Context, args: List<Value>, cmdArg: String) {
    val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
    val camId =
        runCatching {
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return
    val first = args.firstOrNull()
    val targetOn =
        when {
            first is Bool -> first.v
            first is Num -> first.v > 0.0
            cmdArg.equals("on", ignoreCase = true) || cmdArg.equals("true", ignoreCase = true) -> true
            cmdArg.equals("off", ignoreCase = true) || cmdArg.equals("false", ignoreCase = true) -> false
            cmdArg.equals("toggle", ignoreCase = true) -> !owlTorchEnabled
            else -> (cmdArg.toDoubleOrNull() ?: 0.0) > 0.0
        }
    runCatching {
        cm.setTorchMode(camId, targetOn)
        owlTorchEnabled = targetOn
    }
}

private fun handleDndAction(context: Context, args: List<Value>, cmdArg: String) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (!nm.isNotificationPolicyAccessGranted) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        return
    }
    val cur = nm.currentInterruptionFilter
    val filter =
        when {
            (args.firstOrNull() as? Bool)?.v == true || cmdArg.equals("on", true) -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            (args.firstOrNull() as? Bool)?.v == false || cmdArg.equals("off", true) || cmdArg.equals("all", true) -> NotificationManager.INTERRUPTION_FILTER_ALL
            cmdArg.equals("toggle", true) ->
                if (cur == NotificationManager.INTERRUPTION_FILTER_ALL) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            cmdArg.equals("priority", true) -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
            cmdArg.equals("alarms", true) -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            cmdArg.equals("none", true) -> NotificationManager.INTERRUPTION_FILTER_NONE
            else -> return
        }
    runCatching { nm.setInterruptionFilter(filter) }
}

private fun handleSettingsAction(context: Context, page: String) {
    val action =
        when (page.lowercase(Locale.ROOT)) {
            "internet", "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "data" -> Settings.ACTION_DATA_ROAMING_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "cast" -> Settings.ACTION_CAST_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "volume", "output", "sound" -> Settings.ACTION_SOUND_SETTINGS
            "dnd" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            "display", "dark" -> Settings.ACTION_DISPLAY_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "notifications" -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
    runCatching {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
        context.startActivity(intent)
    }
}

private fun handleMediaAction(context: Context, args: List<Value>, cmdArg: String) {
    val controller = activeMediaController(context)
    val sub = cmdArg.lowercase(Locale.ROOT)
    if (controller != null) {
        val tc = controller.transportControls
        when (sub) {
            "play" -> { tc.play(); return }
            "pause" -> { tc.pause(); return }
            "toggle" -> {
                if (controller.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) tc.pause()
                else tc.play()
                return
            }
            "next" -> { tc.skipToNext(); return }
            "previous" -> { tc.skipToPrevious(); return }
            "seek" -> {
                val sec = (args.getOrNull(1) as? Num)?.v ?: args.getOrNull(1)?.toString()?.toDoubleOrNull()
                if (sec != null) {
                    tc.seekTo((sec * 1000.0).toLong().coerceAtLeast(0L))
                    return
                }
            }
            "speed" -> {
                val spd = (args.getOrNull(1) as? Num)?.v ?: args.getOrNull(1)?.toString()?.toDoubleOrNull()
                if (spd != null && Build.VERSION.SDK_INT >= 29) {
                    tc.setPlaybackSpeed(spd.toFloat().coerceIn(0.25f, 4.0f))
                    return
                }
            }
            "action" -> {
                val id = args.getOrNull(1)?.toString().orEmpty()
                if (id.isNotBlank()) {
                    tc.sendCustomAction(id, null)
                    return
                }
            }
            "open" -> {
                val pkg = controller.packageName
                val i = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (i != null) {
                    runCatching { context.startActivity(i) }
                    return
                }
            }
        }
    }
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    val keyCode =
        when (sub) {
            "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> null
        }
    if (keyCode != null) {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return
    }
    if (sub == "open") {
        runCatching {
            val i = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        }
    }
}

private fun handleWorkAppsAction(context: Context, cmdArg: String) {
    if (Build.VERSION.SDK_INT < 28) return
    val um = context.getSystemService(Context.USER_SERVICE) as? android.os.UserManager ?: return
    val myHandle = android.os.Process.myUserHandle()
    val workProfile = um.userProfiles.firstOrNull { it != myHandle } ?: return
    val quietNow = um.isQuietModeEnabled(workProfile)
    val targetQuiet =
        when (cmdArg.lowercase(Locale.ROOT)) {
            "pause" -> true
            "resume" -> false
            "toggle" -> !quietNow
            else -> return
        }
    runCatching { um.requestQuietModeEnabled(targetQuiet, workProfile) }
}

private fun handleLatchAction(key: String, mode: String?) {
    val k = key.trim().lowercase(Locale.ROOT)
    if (k.isBlank()) return
    val cur = owlLatchedModifiers[k] == true
    val next =
        when (mode?.trim()?.lowercase(Locale.ROOT)) {
            "off" -> false
            "locked", "once" -> true
            else -> !cur
        }
    owlLatchedModifiers[k] = next
}

private fun mapOwlKeyToTerminalSeq(key: String): String? =
    when (key.trim().lowercase(Locale.ROOT)) {
        "enter", "return" -> "\r"
        "tab" -> "\t"
        "esc", "escape" -> "\u001b"
        "backspace" -> "\u007f"
        "up" -> "\u001b[A"
        "down" -> "\u001b[B"
        "right" -> "\u001b[C"
        "left" -> "\u001b[D"
        "home" -> "\u001b[H"
        "end" -> "\u001b[F"
        "ctrl+c" -> "\u0003"
        "ctrl+d" -> "\u0004"
        "ctrl+z" -> "\u001a"
        "ctrl+l" -> "\u000c"
        else -> if (key.length == 1) key else null
    }
