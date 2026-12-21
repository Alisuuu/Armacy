package com.rk.terminal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rk.activities.terminal.Terminal
import com.rk.build.BuildActivity
import com.rk.build.BuildRunner
import com.rk.build.BuildType
import com.rk.resources.drawables
import com.rk.resources.strings
import com.rk.theme.greenStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Bolhas de Processos Ativos estilo Desktop: Concentra compilações do Gradle, servidores Node/HTTP e tarefas em segundo
 * plano em bolhas visuais com as quais o usuário pode tocar com 1 clique para ver o progresso, interagir ou cancelar,
 * sem ter que dar voltas por menus ou gavetas.
 */
@Composable
fun ProcessBubblesDock(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val context = terminalActivity
    val buildStatus by produceState(BuildRunner.status.value) { BuildRunner.status.collect { value = it } }
    val buildMeta by produceState(BuildRunner.meta.value) { BuildRunner.meta.collect { value = it } }
    val buildOutput by produceState(BuildRunner.output.value) { BuildRunner.output.collect { value = it } }

    var isBuildBubbleDismissed by remember { mutableStateOf(false) }

    // Reseta o dismiss quando um novo build inicia
    if (buildStatus == BuildRunner.Status.RUNNING && isBuildBubbleDismissed) {
        isBuildBubbleDismissed = false
    }

    val service = terminalActivity.sessionBinder?.get()?.getService()
    val sessions = service?.sessionList ?: emptyList()
    val currentSession = service?.currentSession?.value

    // Detecta sessões com servidores rodando (Node, HTTP, serve, 3000, 8080)
    val serverSessions =
        remember(sessions) {
            sessions.filter { name ->
                val lower = name.lowercase()
                lower.contains("node") ||
                    lower.contains("http") ||
                    lower.contains("serve") ||
                    lower.contains("3000") ||
                    lower.contains("8080") ||
                    lower.contains("live")
            }
        }

    val hasActiveProcesses =
        (!isBuildBubbleDismissed && buildStatus != BuildRunner.Status.IDLE) || serverSessions.isNotEmpty()

    AnimatedVisibility(
        visible = hasActiveProcesses,
        enter = fadeIn() + slideInVertically(),
        exit = fadeOut() + slideOutVertically(),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            shape = RoundedCornerShape(0.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            tonalElevation = 6.dp,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(strings.omarchy_processes_hdr),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, end = 2.dp),
                )

                // ── Bolha 1: Build do Gradle ──────────────────────────────────────
                if (!isBuildBubbleDismissed && buildStatus != BuildRunner.Status.IDLE) {
                    val bubbleColor =
                        when (buildStatus) {
                            BuildRunner.Status.RUNNING -> MaterialTheme.colorScheme.primaryContainer
                            BuildRunner.Status.SUCCESS -> MaterialTheme.colorScheme.greenStatus.copy(alpha = 0.2f)
                            BuildRunner.Status.FAILED -> MaterialTheme.colorScheme.errorContainer
                            BuildRunner.Status.CANCELLED -> MaterialTheme.colorScheme.surfaceContainerHighest
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        }

                    Surface(
                        onClick = {
                            val dir = buildMeta?.projectDir
                            val type = buildMeta?.type ?: BuildType.DEBUG
                            val mode = buildMeta?.mode ?: BuildRunner.Mode.BUILD
                            BuildActivity.start(context, dir, type, mode)
                        },
                        shape = RoundedCornerShape(0.dp),
                        color = bubbleColor,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            when (buildStatus) {
                                BuildRunner.Status.RUNNING -> {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = stringResource(strings.omarchy_building_apk),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                BuildRunner.Status.SUCCESS -> {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.greenStatus,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(strings.omarchy_apk_ready_tap),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.greenStatus,
                                    )
                                }
                                BuildRunner.Status.FAILED -> {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(strings.omarchy_build_failed_log),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                BuildRunner.Status.CANCELLED -> {
                                    Text(
                                        text = stringResource(strings.omarchy_build_cancelled_short),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                else -> Unit
                            }

                            // Botão fechar bolha se concluído/cancelado, ou cancelar se rodando
                            IconButton(
                                onClick = {
                                    if (buildStatus == BuildRunner.Status.RUNNING) {
                                        BuildRunner.cancel()
                                    } else {
                                        isBuildBubbleDismissed = true
                                    }
                                },
                                modifier = Modifier.size(20.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(strings.omarchy_close_bubble),
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // ── Bolhas de Servidores (Node / HTTP) ────────────────────────────
                serverSessions.forEach { serverName ->
                    val isCurrent = serverName == currentSession
                    Surface(
                        onClick = { scope.launch { terminalActivity.changeSession(serverName) } },
                        shape = RoundedCornerShape(0.dp),
                        color =
                            if (isCurrent) MaterialTheme.colorScheme.tertiaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(drawables.server),
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint =
                                    if (isCurrent) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = serverName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color =
                                    if (isCurrent) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            // Indicador verde de rodando
                            Box(
                                modifier =
                                    Modifier.size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.greenStatus)
                            )
                        }
                    }
                }
            }
        }
    }
}
