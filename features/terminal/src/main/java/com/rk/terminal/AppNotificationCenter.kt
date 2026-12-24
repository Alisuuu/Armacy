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
    val targetMode: WorkspaceMode? = null,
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
        targetMode: WorkspaceMode? = null,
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
                targetMode = targetMode,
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

    fun onGradlePhaseTransition(old: GradlePhase, new: GradlePhase, detail: String) {
        if (old == new) return
        val wasRunning = old == GradlePhase.CONFIGURING || old == GradlePhase.EXECUTING
        val isNowRunning = new == GradlePhase.CONFIGURING || new == GradlePhase.EXECUTING
        when {
            !wasRunning && isNowRunning ->
                push(
                    strings.omarchy_notif_gradle_started.getString(),
                    detail.ifBlank { strings.omarchy_notif_gradle_started_desc.getString() },
                    NotificationLevel.INFO,
                    targetMode = WorkspaceMode.BUILD,
                )
            new == GradlePhase.SUCCESS ->
                push(
                    strings.omarchy_notif_gradle_done.getString(),
                    detail.ifBlank { strings.omarchy_notif_gradle_done_desc.getString() },
                    NotificationLevel.SUCCESS,
                    targetMode = WorkspaceMode.BUILD,
                )
            new == GradlePhase.FAILED ->
                push(
                    strings.omarchy_notif_gradle_failed.getString(),
                    detail.ifBlank { strings.omarchy_notif_gradle_failed_desc.getString() },
                    NotificationLevel.ERROR,
                    targetMode = WorkspaceMode.BUILD,
                )
            wasRunning && (new == GradlePhase.IDLE || new == GradlePhase.DAEMON_IDLE) ->
                push(
                    strings.omarchy_notif_gradle_cancelled.getString(),
                    strings.omarchy_notif_gradle_cancelled_desc.getString(),
                    NotificationLevel.WARN,
                    targetMode = WorkspaceMode.BUILD,
                )
        }
    }

    fun onBuildStatusTransition(old: BuildRunner.Status, new: BuildRunner.Status) {
        if (old == new) return
        when (new) {
            BuildRunner.Status.RUNNING ->
                push(
                    strings.omarchy_notif_gradle_started.getString(),
                    strings.omarchy_notif_gradle_started_desc.getString(),
                    NotificationLevel.INFO,
                    targetMode = WorkspaceMode.BUILD,
                )
            BuildRunner.Status.SUCCESS ->
                push(
                    strings.omarchy_notif_gradle_done.getString(),
                    strings.omarchy_notif_gradle_done_desc.getString(),
                    NotificationLevel.SUCCESS,
                    targetMode = WorkspaceMode.BUILD,
                )
            BuildRunner.Status.FAILED ->
                push(
                    strings.omarchy_notif_gradle_failed.getString(),
                    strings.omarchy_notif_gradle_failed_desc.getString(),
                    NotificationLevel.ERROR,
                    targetMode = WorkspaceMode.BUILD,
                )
            BuildRunner.Status.CANCELLED ->
                push(
                    strings.omarchy_notif_gradle_cancelled.getString(),
                    strings.omarchy_notif_gradle_cancelled_desc.getString(),
                    NotificationLevel.WARN,
                    targetMode = WorkspaceMode.BUILD,
                )
            else -> Unit
        }
    }
}
