package com.rk.terminal

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.num
import dev.omalauncher.widgets.lang.textOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class OwlMediaListener : NotificationListenerService() {
    override fun onListenerConnected() {
        connected = this
        changes.update { it + 1 }
    }

    override fun onListenerDisconnected() {
        if (connected === this) connected = null
        changes.update { it + 1 }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        changes.update { it + 1 }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        changes.update { it + 1 }
    }

    override fun onDestroy() {
        if (connected === this) connected = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var connected: OwlMediaListener? = null
            private set

        val changes = MutableStateFlow(0)
        val mediaArtCache = ConcurrentHashMap<String, ImageBitmap>()
    }
}

internal fun isNotificationAccessGranted(context: Context): Boolean {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return false
    val cn = ComponentName(context, OwlMediaListener::class.java)
    return nm.isNotificationListenerAccessGranted(cn)
}

internal fun openNotificationAccessSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

internal fun activeMediaController(context: Context): MediaController? {
    if (!isNotificationAccessGranted(context)) return null
    val msm = context.getSystemService(MediaSessionManager::class.java) ?: return null
    val cn = ComponentName(context, OwlMediaListener::class.java)
    val list = runCatching { msm.getActiveSessions(cn) }.getOrNull().orEmpty()
    return list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list.firstOrNull()
}

internal fun readRichMediaValue(context: Context): Value {
    val granted = isNotificationAccessGranted(context)
    val controller = activeMediaController(context)
    if (controller == null) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val active = am?.isMusicActive == true
        return Obj(
            mapOf(
                "available" to Bool(granted),
                "granted" to Bool(granted),
                "playing" to Bool(active),
                "title" to Str(""),
                "artist" to Str(""),
                "album" to Str(""),
                "package" to Str(""),
                "position" to Num(0.0),
                "duration" to Num(0.0),
                "speed" to Num(1.0),
                "art" to Null,
                "actions" to Lst(emptyList()),
            ),
        )
    }
    val meta = controller.metadata
    val pb = controller.playbackState
    val playing = pb?.state == PlaybackState.STATE_PLAYING
    val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
    val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty()
    val album = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
    val duration = (meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L) / 1000.0
    val position = (pb?.position ?: 0L).coerceAtLeast(0L) / 1000.0
    val speed = (pb?.playbackSpeed ?: 1f).toDouble()
    val bmp: Bitmap? =
        meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
    val artKey =
        if (bmp != null) {
            val k = "media:${controller.packageName}:${title.hashCode()}"
            OwlMediaListener.mediaArtCache[k] = bmp.asImageBitmap()
            Str(k)
        } else {
            Null
        }
    val customActions =
        pb?.customActions.orEmpty().map { ca ->
            Obj(mapOf("id" to Str(ca.action), "title" to Str(ca.name?.toString().orEmpty())))
        }
    return Obj(
        mapOf(
            "available" to Bool(true),
            "granted" to Bool(true),
            "playing" to Bool(playing),
            "title" to Str(title),
            "artist" to Str(artist),
            "album" to Str(album),
            "package" to Str(controller.packageName),
            "position" to Num(position),
            "duration" to Num(duration),
            "speed" to Num(speed),
            "art" to artKey,
            "actions" to Lst(customActions),
        ),
    )
}

internal fun readNotificationsValue(context: Context): Value {
    val listener = OwlMediaListener.connected
    val available = isNotificationAccessGranted(context) && listener != null
    if (!available || listener == null) {
        return Obj(mapOf("available" to Bool(false), "count" to Num(0.0), "items" to Lst(emptyList())))
    }
    val pm = context.packageManager
    val all = runCatching { listener.activeNotifications }.getOrNull().orEmpty()
    val hidden = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
    val shown =
        all.filter { sbn ->
            (sbn.notification.flags and hidden == 0) &&
                (
                    runCatching { sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE) }.getOrNull()?.isNotBlank() == true ||
                        runCatching { sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT) }.getOrNull()?.isNotBlank() == true
                    )
        }.sortedByDescending { it.postTime }

    val items =
        shown.take(30).map { sbn ->
            val title = runCatching { sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE) }.getOrNull()?.toString().orEmpty()
            val text = runCatching { sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT) }.getOrNull()?.toString().orEmpty()
            val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName)
            val actions =
                sbn.notification.actions.orEmpty().map { a ->
                    val reply = a.remoteInputs.orEmpty().any { it.allowFreeFormInput }
                    Obj(mapOf("title" to Str(a.title?.toString().orEmpty()), "reply" to Bool(reply)))
                }
            Obj(
                mapOf(
                    "key" to Str(sbn.key),
                    "app" to Str(appLabel),
                    "package" to Str(sbn.packageName),
                    "title" to Str(title),
                    "text" to Str(text),
                    "time" to Num(kotlin.math.floor(sbn.postTime / 1000.0)),
                    "clearable" to Bool(sbn.isClearable),
                    "actions" to Lst(actions),
                ),
            )
        }
    return Obj(mapOf("available" to Bool(true), "count" to Num(shown.size.toDouble()), "items" to Lst(items)))
}

internal fun handleNotificationAction(context: Context, args: List<Value>) {
    val cmd = args.firstOrNull()?.toString().orEmpty()
    val key = args.getOrNull(1)?.textOrNull()
    val arg = args.getOrNull(2)
    val listener = OwlMediaListener.connected
    if (!isNotificationAccessGranted(context) || listener == null) {
        openNotificationAccessSettings(context)
        return
    }
    when (cmd) {
        "clear" -> runCatching { listener.cancelAllNotifications() }
        "snoozeAll" -> {
            val sec = key?.toDoubleOrNull() ?: return
            val ms = (sec * 1000.0).toLong().coerceAtLeast(1000L)
            runCatching { listener.activeNotifications }.getOrNull().orEmpty()
                .filter { it.isClearable }
                .forEach { sbn -> runCatching { listener.snoozeNotification(sbn.key, ms) } }
        }
        "unsnooze", "unsnoozeAll" -> {
            val snoozed = runCatching { listener.snoozedNotifications }.getOrNull().orEmpty()
            snoozed.forEach { sbn ->
                if (cmd == "unsnoozeAll" || sbn.key == key) {
                    runCatching { listener.snoozeNotification(sbn.key, 1000L) }
                }
            }
        }
        else -> {
            val sbn = key?.let { runCatching { listener.getActiveNotifications(arrayOf(it)) }.getOrNull()?.firstOrNull() } ?: return
            when (cmd) {
                "open" -> {
                    val pi = sbn.notification.contentIntent ?: return
                    runCatching {
                        pi.send()
                        if ((sbn.notification.flags and Notification.FLAG_AUTO_CANCEL) != 0 && sbn.isClearable) {
                            listener.cancelNotification(sbn.key)
                        }
                    }
                }
                "dismiss" -> runCatching { listener.cancelNotification(sbn.key) }
                "snooze" -> {
                    val sec = arg?.num() ?: return
                    val ms = (sec * 1000.0).toLong().coerceAtLeast(1000L)
                    if (sbn.isClearable) runCatching { listener.snoozeNotification(sbn.key, ms) }
                }
                "action" -> {
                    val idx = arg?.num()?.toInt() ?: return
                    val action = sbn.notification.actions?.getOrNull(idx) ?: return
                    val hasReply = action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
                    if (!hasReply) runCatching { action.actionIntent?.send() }
                }
                "reply" -> {
                    val text = arg?.textOrNull()?.takeIf { it.isNotBlank() } ?: return
                    val action = sbn.notification.actions?.firstOrNull { a -> a.remoteInputs.orEmpty().any { it.allowFreeFormInput } } ?: return
                    val inputs = action.remoteInputs.filter { it.allowFreeFormInput }.toTypedArray()
                    val fill = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    val bundle = Bundle()
                    inputs.forEach { ri -> bundle.putCharSequence(ri.resultKey, text) }
                    RemoteInput.addResultsToIntent(inputs, fill, bundle)
                    runCatching { action.actionIntent.send(context, 0, fill) }
                }
            }
        }
    }
}
