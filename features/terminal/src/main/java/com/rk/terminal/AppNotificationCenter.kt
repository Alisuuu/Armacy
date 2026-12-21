package com.rk.terminal

import androidx.compose.runtime.mutableStateListOf
import com.rk.build.BuildRunner
import com.rk.resources.getString
import com.rk.resources.strings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NotificationLevel {
    INFO,
    SUCCESS,
    WARN,
    ERROR,
}

data class AppNotification(
    val id: Long,
    val title: String,
    val detail: String,
    val level: NotificationLevel,
    val timeText: String,
    val unread: Boolean = true,
)

object AppNotificationCenter {
    val items = mutableStateListOf<AppNotification>()
    private var nextId = 1L

    val unreadCount: Int
        get() = items.count { it.unread }

    fun push(
        title: String,
        detail: String = "",
        level: NotificationLevel = NotificationLevel.INFO,
    ) {
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        items.add(
            0,
            AppNotification(
                id = nextId++,
                title = title,
                detail = detail,
                level = level,
                timeText = timeStr,
                unread = true,
            ),
        )
        if (items.size > 30) {
            items.removeAt(items.lastIndex)
        }
    }

    fun markAllRead() {
        for (i in items.indices) {
            if (items[i].unread) {
                items[i] = items[i].copy(unread = false)
            }
        }
    }

    fun clear() {
        items.clear()
    }

    fun onBuildStatusTransition(old: BuildRunner.Status, new: BuildRunner.Status) {
        if (old == new) return
        when (new) {
            BuildRunner.Status.RUNNING ->
                push(
                    strings.omarchy_notif_gradle_started.getString(),
                    strings.omarchy_notif_gradle_started_desc.getString(),
                    NotificationLevel.INFO,
                )
            BuildRunner.Status.SUCCESS ->
                push(
                    strings.omarchy_notif_gradle_done.getString(),
                    strings.omarchy_notif_gradle_done_desc.getString(),
                    NotificationLevel.SUCCESS,
                )
            BuildRunner.Status.FAILED ->
                push(
                    strings.omarchy_notif_gradle_failed.getString(),
                    strings.omarchy_notif_gradle_failed_desc.getString(),
                    NotificationLevel.ERROR,
                )
            BuildRunner.Status.CANCELLED ->
                push(
                    strings.omarchy_notif_gradle_cancelled.getString(),
                    strings.omarchy_notif_gradle_cancelled_desc.getString(),
                    NotificationLevel.WARN,
                )
            else -> Unit
        }
    }
}
