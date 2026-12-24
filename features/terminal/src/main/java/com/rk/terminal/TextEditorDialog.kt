package com.rk.terminal

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rk.resources.drawables
import com.rk.resources.getFilledString
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.theme.OmarchyTokens
import com.rk.theme.TuiProgressBar
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tipos de arquivos de código e texto suportados nativamente pelo editor */
enum class EditorFileType(val displayName: String, val extensions: Set<String>) {
    KOTLIN("Kotlin", setOf("kt", "kts")),
    JAVA("Java", setOf("java")),
    PYTHON("Python", setOf("py", "pyw")),
    JAVASCRIPT("JavaScript", setOf("js", "mjs", "cjs", "jsx")),
    TYPESCRIPT("TypeScript", setOf("ts", "tsx")),
    HTML("HTML", setOf("html", "htm")),
    CSS("CSS", setOf("css", "scss", "sass", "less")),
    JSON("JSON", setOf("json")),
    XML("XML", setOf("xml", "svg", "plist")),
    MARKDOWN("Markdown", setOf("md", "markdown")),
    SHELL("Shell Script", setOf("sh", "bash", "zsh")),
    C_CPP("C / C++", setOf("c", "cpp", "cc", "cxx", "h", "hpp")),
    YAML("YAML", setOf("yml", "yaml")),
    GRADLE("Gradle", setOf("gradle", "properties", "pro")),
    CONFIG("Config", setOf("conf", "ini", "env", "toml")),
    PLAIN("Texto Puro", emptySet());

    companion object {
        fun fromFile(file: File): EditorFileType {
            val ext = file.extension.lowercase()
            return entries.firstOrNull { it.extensions.contains(ext) } ?: PLAIN
        }
    }
}

@Composable
fun TextEditorDialog(
    file: File,
    context: Context,
    onDismissRequest: () -> Unit,
    onRunInTerminal: ((String) -> Unit)? = null,
    onOpenHtmlPreview: ((File) -> Unit)? = null,
) {
    val coroutineScope = rememberCoroutineScope()
    val fileType = remember(file.name) { EditorFileType.fromFile(file) }

    var textContent by remember { mutableStateOf("") }
    var originalContent by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var showUnsavedAlert by remember { mutableStateOf(false) }

    // Configurações do editor
    var fontSizeSp by rememberSaveable { mutableFloatStateOf(13.5f) }
    var wordWrap by rememberSaveable { mutableStateOf(false) }

    // Busca no arquivo
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMatchesCount by remember { mutableIntStateOf(0) }

    // Histórico de Undo / Redo
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }

    val isModified = textContent != originalContent

    // Carrega o arquivo do disco em background
    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            val reason = isLikelyBinaryOrTooLarge(file)
            if (reason != null) {
                val notice = "[$reason]\nArquivo: ${file.name}\nCaminho: ${file.absolutePath}"
                textContent = notice
                originalContent = notice
                isLoading = false
            } else {
                val text = runCatching { file.readText() }.getOrDefault("")
                textContent = text
                originalContent = text
                isLoading = false
            }
        }
    }

    fun saveFile() {
        if (!isModified || isSaving) return
        isSaving = true
        coroutineScope.launch {
            val ok =
                withContext(Dispatchers.IO) {
                    runCatching {
                            file.writeText(textContent)
                            true
                        }
                        .getOrDefault(false)
                }
            isSaving = false
            if (ok) {
                originalContent = textContent
                Toast.makeText(context, strings.omarchy_file_saved.getFilledString(file.name), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, strings.omarchy_failed_save_file.getString(), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun onTextChange(newText: String) {
        if (newText != textContent) {
            if (undoStack.size > 50) undoStack.removeAt(0)
            undoStack.add(textContent)
            redoStack.clear()
            textContent = newText
        }
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            val previous = undoStack.removeAt(undoStack.lastIndex)
            redoStack.add(textContent)
            textContent = previous
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            val next = redoStack.removeAt(redoStack.lastIndex)
            undoStack.add(textContent)
            textContent = next
        }
    }

    // Conta matches de busca
    LaunchedEffect(textContent, searchQuery) {
        if (searchQuery.isNotBlank()) {
            val matches = searchQuery.toRegex(RegexOption.IGNORE_CASE).findAll(textContent).count()
            searchMatchesCount = matches
        } else {
            searchMatchesCount = 0
        }
    }

    Dialog(
        onDismissRequest = {
            if (isModified) {
                showUnsavedAlert = true
            } else {
                onDismissRequest()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Barra superior do Editor
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    if (isModified) {
                                        showUnsavedAlert = true
                                    } else {
                                        onDismissRequest()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(strings.omarchy_back_btn),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = file.name + if (isModified) " •" else "",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color =
                                            if (isModified) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = fileType.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = file.parentFile?.absolutePath ?: file.absolutePath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // Botões de Ação na barra superior
                            IconButton(onClick = { undo() }, enabled = undoStack.isNotEmpty()) {
                                Icon(
                                    painter = painterResource(drawables.undo),
                                    contentDescription = "Desfazer",
                                    modifier = Modifier.size(20.dp),
                                    tint =
                                        if (undoStack.isNotEmpty()) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                )
                            }

                            IconButton(onClick = { redo() }, enabled = redoStack.isNotEmpty()) {
                                Icon(
                                    painter = painterResource(drawables.redo),
                                    contentDescription = "Refazer",
                                    modifier = Modifier.size(20.dp),
                                    tint =
                                        if (redoStack.isNotEmpty()) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                )
                            }

                            IconButton(onClick = { showSearchBar = !showSearchBar }) {
                                Icon(
                                    painter = painterResource(drawables.search),
                                    contentDescription = stringResource(strings.omarchy_search_btn),
                                    modifier = Modifier.size(20.dp),
                                    tint =
                                        if (showSearchBar) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            if (fileType == EditorFileType.HTML && onOpenHtmlPreview != null) {
                                IconButton(onClick = { onOpenHtmlPreview(file) }) {
                                    Icon(
                                        painter = painterResource(drawables.eye),
                                        contentDescription = "Preview HTML",
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            IconButton(
                                onClick = { saveFile() },
                                enabled = isModified && !isSaving,
                            ) {
                                if (isSaving) {
                                    TuiProgressBar(widthChars = 6, color = OmarchyTokens.Cyan, showPercent = false, fontSize = 9.sp)
                                } else {
                                    Icon(
                                        painter = painterResource(drawables.save),
                                        contentDescription = stringResource(strings.omarchy_save_btn),
                                        modifier = Modifier.size(20.dp),
                                        tint =
                                            if (isModified) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    )
                                }
                            }
                        }

                        // Barra de busca expansível
                        if (showSearchBar) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    label = { Text("Localizar no arquivo...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (searchQuery.isBlank()) "" else "$searchMatchesCount resultados",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        // Barra de ferramentas secundária (zoom da fonte, quebra de linha, atalhos de execução)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { if (fontSizeSp > 9f) fontSizeSp -= 1.5f }) {
                                    Text("A-", style = MaterialTheme.typography.labelMedium)
                                }
                                Text(
                                    text = "${fontSizeSp.toInt()}sp",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { if (fontSizeSp < 28f) fontSizeSp += 1.5f }) {
                                    Text("A+", style = MaterialTheme.typography.labelMedium)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                TextButton(onClick = { wordWrap = !wordWrap }) {
                                    Text(
                                        if (wordWrap) "Quebrar Linha: ON" else "Quebrar Linha: OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        color =
                                            if (wordWrap) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            // Botão de Execução rápida se for Python, Node ou Bash
                            if (onRunInTerminal != null) {
                                when (fileType) {
                                    EditorFileType.PYTHON -> {
                                        TextButton(onClick = { onRunInTerminal("python3 \"${file.absolutePath}\"") }) {
                                            Text(
                                                "▶ Executar (python3)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                            )
                                        }
                                    }
                                    EditorFileType.JAVASCRIPT,
                                    EditorFileType.TYPESCRIPT -> {
                                        TextButton(onClick = { onRunInTerminal("node \"${file.absolutePath}\"") }) {
                                            Text(
                                                "▶ Executar (node)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                            )
                                        }
                                    }
                                    EditorFileType.SHELL -> {
                                        TextButton(onClick = { onRunInTerminal("bash \"${file.absolutePath}\"") }) {
                                            Text(
                                                stringResource(strings.omarchy_run_bash_btn),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                            )
                                        }
                                    }
                                    else -> {}
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Área do Editor com Numeração de Linhas
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        TuiProgressBar(widthChars = 16, color = OmarchyTokens.Cyan, showPercent = false)
                    }
                } else {
                    val lines = remember(textContent) { textContent.lines() }
                    val totalLines = lines.size
                    val scrollState = rememberScrollState()
                    val horizScrollState = rememberScrollState()

                    Row(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState)) {
                        // Coluna de Números de Linha
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.width(46.dp).fillMaxHeight(),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.End,
                            ) {
                                for (i in 1..totalLines) {
                                    Text(
                                        text = "$i",
                                        style =
                                            TextStyle(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = fontSizeSp.sp,
                                                lineHeight = (fontSizeSp * 1.35f).sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            ),
                                    )
                                }
                            }
                        }

                        // Campo de Texto do Código
                        val textModifier =
                            if (wordWrap) {
                                Modifier.weight(1f).padding(8.dp)
                            } else {
                                Modifier.weight(1f).horizontalScroll(horizScrollState).padding(8.dp)
                            }

                        BasicTextField(
                            value = textContent,
                            onValueChange = { onTextChange(it) },
                            modifier = textModifier,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSizeSp.sp,
                                    lineHeight = (fontSizeSp * 1.35f).sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        )
                    }

                    // Rodapé com contagem de linhas e caracteres
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$totalLines linhas • ${textContent.length} caracteres",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "UTF-8",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    // Alerta de alterações não salvas ao fechar
    if (showUnsavedAlert) {
        AlertDialog(
            shape = OmarchyTokens.DialogShape,
            containerColor = OmarchyTokens.WindowBg,
            titleContentColor = OmarchyTokens.TextPrimary,
            textContentColor = OmarchyTokens.TextSecondary,
            onDismissRequest = { showUnsavedAlert = false },
            title = { Text(strings.omarchy_unsaved_changes.getString()) },
            text = { Text(strings.omarchy_unsaved_changes_msg.getFilledString(file.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnsavedAlert = false
                        saveFile()
                        onDismissRequest()
                    }
                ) {
                    Text(strings.omarchy_save_and_exit.getString())
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnsavedAlert = false
                        onDismissRequest()
                    }
                ) {
                    Text(strings.omarchy_discard.getString(), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}
