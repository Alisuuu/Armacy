package com.rk.terminal

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import java.util.UUID

data class TileWindow(
    val id: String = UUID.randomUUID().toString().take(8),
    val mode: WorkspaceMode,
    val title: String = mode.displayName.lowercase(),
)

/**
 * Gerenciador de janelas Tiling estilo Hyprland adaptado para toque:
 * - Suporta de 1 a 4 janelas ladrilhadas (1 = tela cheia, 2 = split, 3 = master+stack, 4 = grade 2x2).
 * - Borda ativa (#7AA2F7) vs inativa (#292E42), troca de orientação (vertical/horizontal), swap, tela cheia [F] e
 *   launcher TUI [+] por toque.
 */
object TilingManager {
    val windows = mutableStateListOf<TileWindow>()
    var focusedId by mutableStateOf<String?>(null)
    var fullscreenId by mutableStateOf<String?>(null)
    var horizontalMaster by mutableStateOf(false) // false = empilhado (ideal p/ celular), true = lado a lado
    var showLauncher by mutableStateOf(false)
    var showThemeSwitcher by mutableStateOf(false)

    val isTilingActive: Boolean
        get() = windows.size > 1

    fun ensureInitialized(defaultMode: WorkspaceMode = WorkspaceMode.TERMINAL) {
        if (windows.isEmpty()) {
            val w = TileWindow(mode = defaultMode)
            windows.add(w)
            focusedId = w.id
        }
    }

    fun addOrSplit(mode: WorkspaceMode) {
        if (windows.size >= 4) {
            // Substitui a última janela se já atingiu o limite legível no celular
            val idx = windows.lastIndex
            val replaced = TileWindow(mode = mode)
            windows[idx] = replaced
            focusedId = replaced.id
        } else {
            val w = TileWindow(mode = mode)
            windows.add(w)
            focusedId = w.id
        }
        fullscreenId = null
        WorkspaceState.isSplitMode = windows.size > 1
        WorkspaceState.currentMode = mode
        WorkspaceState.ensureModeTab(mode)
    }

    fun focusOrOpenSingle(mode: WorkspaceMode) {
        if (windows.size <= 1) {
            windows.clear()
            val w = TileWindow(mode = mode)
            windows.add(w)
            focusedId = w.id
            WorkspaceState.isSplitMode = false
        } else {
            val existing = windows.firstOrNull { it.mode == mode }
            if (existing != null) {
                focusedId = existing.id
            } else {
                val targetIdx = windows.indexOfFirst { it.id == focusedId }.takeIf { it >= 0 } ?: 0
                val updated = windows[targetIdx].copy(mode = mode, title = mode.displayName.lowercase())
                windows[targetIdx] = updated
                focusedId = updated.id
            }
        }
        fullscreenId = null
        WorkspaceState.currentMode = mode
        WorkspaceState.ensureModeTab(mode)
    }

    fun closeWindow(id: String) {
        if (windows.size <= 1) {
            WorkspaceState.isSplitMode = false
            return
        }
        windows.removeAll { it.id == id }
        if (fullscreenId == id) fullscreenId = null
        if (focusedId == id) focusedId = windows.firstOrNull()?.id
        WorkspaceState.isSplitMode = windows.size > 1
        windows.firstOrNull { it.id == focusedId }?.let { WorkspaceState.currentMode = it.mode }
    }

    fun swapWithMaster(id: String) {
        val idx = windows.indexOfFirst { it.id == id }
        if (idx <= 0) {
            // Se já é o master e há >= 2 janelas, troca com a segunda
            if (idx == 0 && windows.size > 1) {
                val tmp = windows[0]
                windows[0] = windows[1]
                windows[1] = tmp
            }
            return
        }
        val tmp = windows[0]
        windows[0] = windows[idx]
        windows[idx] = tmp
        focusedId = id
    }

    fun toggleFullscreen(id: String) {
        fullscreenId = if (fullscreenId == id) null else id
        focusedId = id
    }

    fun toggleOrientation() {
        horizontalMaster = !horizontalMaster
    }
}

@Composable
fun TiledWorkspaceLayout(
    renderWindowContent: @Composable (TileWindow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val wins = TilingManager.windows
    if (wins.isEmpty()) return

    val fsId = TilingManager.fullscreenId
    val fsWin = if (fsId != null) wins.firstOrNull { it.id == fsId } else null

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(
        modifier =
            modifier.fillMaxSize()
                .padding(
                    horizontal = if (isLandscape) 8.dp else 2.dp,
                    vertical = if (isLandscape) 6.dp else 2.dp,
                )
    ) {
        if (fsWin != null) {
            TileFrame(
                window = fsWin,
                showChrome = true,
                modifier = Modifier.fillMaxSize(),
                content = { renderWindowContent(fsWin) },
            )
        } else {
            when (wins.size) {
                1 -> {
                    TileFrame(
                        window = wins[0],
                        showChrome = false,
                        modifier = Modifier.fillMaxSize(),
                        content = { renderWindowContent(wins[0]) },
                    )
                }
                2 -> {
                    val sideBySide = if (isLandscape) !TilingManager.horizontalMaster else TilingManager.horizontalMaster
                    if (sideBySide) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            TileFrame(
                                window = wins[0],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[0]) },
                            )
                            TileFrame(
                                window = wins[1],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[1]) },
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            TileFrame(
                                window = wins[0],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                content = { renderWindowContent(wins[0]) },
                            )
                            TileFrame(
                                window = wins[1],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                content = { renderWindowContent(wins[1]) },
                            )
                        }
                    }
                }
                3 -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        TileFrame(
                            window = wins[0],
                            showChrome = true,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            content = { renderWindowContent(wins[0]) },
                        )
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            TileFrame(
                                window = wins[1],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[1]) },
                            )
                            TileFrame(
                                window = wins[2],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[2]) },
                            )
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            TileFrame(
                                window = wins[0],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[0]) },
                            )
                            TileFrame(
                                window = wins[1],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[1]) },
                            )
                        }
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            TileFrame(
                                window = wins[2],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[2]) },
                            )
                            TileFrame(
                                window = wins[3],
                                showChrome = true,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                content = { renderWindowContent(wins[3]) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TileFrame(
    window: TileWindow,
    showChrome: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isFocused = TilingManager.focusedId == window.id
    val borderColor = if (isFocused) OmarchyTokens.BorderActive else OmarchyTokens.BorderInactive
    Surface(
        modifier = modifier.clickable {
            TilingManager.focusedId = window.id
            WorkspaceState.currentMode = window.mode
        },
        shape = OmarchyTokens.WindowShape,
        color = OmarchyTokens.VoidBg.copy(alpha = com.rk.settings.Settings.terminal_bg_opacity.coerceIn(0, 100) / 100f),
        border = BorderStroke(if (isFocused && showChrome) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (showChrome) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .height(24.dp)
                            .background(if (isFocused) OmarchyTokens.PanelBg else OmarchyTokens.BarBg)
                            .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier.size(5.dp)
                                    .background(
                                        if (isFocused) OmarchyTokens.Green else OmarchyTokens.TextMuted,
                                        androidx.compose.foundation.shape.CircleShape,
                                    )
                        )
                        Text(
                            text = window.title,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Normal,
                            color = if (isFocused) OmarchyTokens.TextPrimary else OmarchyTokens.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TileActionBtn("⇄", OmarchyTokens.TextSecondary) { TilingManager.swapWithMaster(window.id) }
                    TileActionBtn(
                        label = if (TilingManager.fullscreenId == window.id) "⊡" else "F",
                        color = if (TilingManager.fullscreenId == window.id) OmarchyTokens.TextPrimary else OmarchyTokens.TextSecondary,
                    ) { TilingManager.toggleFullscreen(window.id) }
                    TileActionBtn("+", OmarchyTokens.TextSecondary) { TilingManager.showLauncher = true }
                    TileActionBtn("×", OmarchyTokens.TextSecondary) { TilingManager.closeWindow(window.id) }
                }
                HorizontalDivider(thickness = 1.dp, color = OmarchyTokens.BorderSubtle)
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun TileActionBtn(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = OmarchyTokens.ModuleShape,
        color = OmarchyTokens.WindowBg,
        border = OmarchyTokens.SubtleBorder,
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

/**
 * Launcher TUI estilo wofi/rofi para toque: abre qualquer painel como nova janela tiling ou alterna orientação.
 */
@Composable
fun TuiLauncherDialog(onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val entries =
        WorkspaceMode.entries
            .filter { it != WorkspaceMode.HOME }
            .filter {
                query.isBlank() || it.displayName.contains(query, ignoreCase = true)
            }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = OmarchyTokens.DialogShape,
            color = OmarchyTokens.WindowBg,
            border = OmarchyTokens.windowBorder(true),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(strings.launcher_tiling_title),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = OmarchyTokens.Blue,
                        modifier = Modifier.weight(1f),
                    )
                    TileActionBtn(
                        label =
                            if (TilingManager.horizontalMaster) stringResource(strings.stack_mode)
                            else stringResource(strings.side_mode),
                        color = OmarchyTokens.Cyan,
                    ) {
                        TilingManager.toggleOrientation()
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    TileActionBtn("×", OmarchyTokens.Red, onDismiss)
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(strings.filter_window_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(entries) { mode ->
                        Surface(
                            onClick = {
                                TilingManager.addOrSplit(mode)
                                onDismiss()
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.PanelBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "> + ${mode.displayName.lowercase()}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = OmarchyTokens.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "[tile]",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = OmarchyTokens.Green,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
