package com.rk.terminal

import com.rk.resources.getFilledString
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.resources.drawables
import com.rk.resources.getString
import com.rk.resources.strings
import com.rk.terminal.design.DesignMode
import com.rk.terminal.design.DesignState
import com.rk.theme.OmarchyTokens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Editor de texto nativo embutido para visualização em aba cheia ou tela dividida (Split Mode). */
@Composable
fun EmbeddedTextEditor(
    file: File?,
    context: Context,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = {},
    onRunInTerminal: ((String) -> Unit)? = null,
    onToggleSplit: () -> Unit = {},
) {
    if (file == null) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painter = painterResource(drawables.edit),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = com.rk.resources.strings.omarchy_no_file_open.getString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = com.rk.resources.strings.omarchy_editor_select_file_hint.getString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    val coroutineScope = rememberCoroutineScope()
    val fileType = remember(file.name) { EditorFileType.fromFile(file) }

    var textContent by remember(file.absolutePath) { mutableStateOf("") }
    var originalContent by remember(file.absolutePath) { mutableStateOf("") }
    var isLoading by remember(file.absolutePath) { mutableStateOf(true) }
    var blockedReason by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    var fontSizeSp by rememberSaveable { mutableFloatStateOf(13.5f) }
    var wordWrap by rememberSaveable { mutableStateOf(false) }

    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMatchesCount by remember { mutableIntStateOf(0) }

    val undoStack = remember(file.absolutePath) { mutableStateListOf<String>() }
    val redoStack = remember(file.absolutePath) { mutableStateListOf<String>() }

    val isModified = textContent != originalContent

    LaunchedEffect(file.absolutePath) {
        isLoading = true
        blockedReason = null
        withContext(Dispatchers.IO) {
            val reason = isLikelyBinaryOrTooLarge(file)
            if (reason != null) {
                textContent = ""
                originalContent = ""
                blockedReason = reason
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
                Toast.makeText(context, "✔ Salvo: ${file.name}", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, com.rk.resources.strings.omarchy_failed_save.getString(), Toast.LENGTH_SHORT).show()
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

    LaunchedEffect(textContent, searchQuery) {
        if (searchQuery.isNotBlank()) {
            val matches = runCatching {
                searchQuery.toRegex(RegexOption.IGNORE_CASE).findAll(textContent).count()
            }
                .getOrDefault(0)
            searchMatchesCount = matches
        } else {
            searchMatchesCount = 0
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Barra de Abas do Editor (TUI)
            if (WorkspaceState.openEditorFiles.isNotEmpty()) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(OmarchyTokens.VoidBg)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WorkspaceState.openEditorFiles.forEach { tabFile ->
                        val active = tabFile.absolutePath == file.absolutePath
                        val dirty = active && textContent != originalContent
                        Surface(
                            shape = OmarchyTokens.TagShape,
                            color = if (active) OmarchyTokens.ElevatedBg else OmarchyTokens.PanelBg,
                            border = OmarchyTokens.windowBorder(active),
                        ) {
                            Row(
                                modifier =
                                    Modifier.clickable { WorkspaceState.currentEditorFile = tabFile }
                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = if (dirty) "*${tabFile.name}" else tabFile.name,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) OmarchyTokens.Cyan else OmarchyTokens.TextSecondary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "✕",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    color = OmarchyTokens.TextMuted,
                                    modifier =
                                        Modifier.clickable { WorkspaceState.closeEditorFile(tabFile) }
                                            .padding(horizontal = 2.dp),
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = { WorkspaceState.currentMode = WorkspaceMode.FILES },
                        shape = OmarchyTokens.TagShape,
                        color = OmarchyTokens.PanelBg,
                        border = BorderStroke(1.dp, OmarchyTokens.Green.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = "+",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = OmarchyTokens.Green,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            // Header do Editor (TUI)
            Surface(
                color = OmarchyTokens.BarBg,
                border = OmarchyTokens.SubtleBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Text(
                                text = fileType.displayName.lowercase(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Cyan,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }

                        Text(
                            text = file.name + if (isModified) " *" else "",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isModified) OmarchyTokens.Yellow else OmarchyTokens.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )

                        val isLayoutXml =
                            file.extension.equals("xml", ignoreCase = true) &&
                                (file.parentFile?.name?.startsWith("layout") == true ||
                                    file.absolutePath.contains("/res/layout"))
                        if (isLayoutXml) {
                            Surface(
                                onClick = {
                                    DesignState.currentFile = file
                                    DesignState.mode = DesignMode.DESIGN
                                    DesignState.reloadTick++
                                    TilingManager.focusOrOpenSingle(WorkspaceMode.DESIGN)
                                },
                                shape = OmarchyTokens.TagShape,
                                color = OmarchyTokens.WindowBg,
                                border = BorderStroke(1.dp, OmarchyTokens.Mauve.copy(alpha = 0.5f)),
                                modifier = Modifier.padding(end = 4.dp),
                            ) {
                                Text(
                                    text = stringResource(strings.ws_design),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OmarchyTokens.Mauve,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }

                        // Formatar código (VS Code-style)
                        Surface(
                            onClick = {
                                val formatted = formatCodeDocument(textContent, fileType)
                                if (formatted != textContent) {
                                    onTextChange(formatted)
                                    Toast.makeText(context, strings.formatted_msg.getString(), Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = OmarchyTokens.TagShape,
                            color = OmarchyTokens.WindowBg,
                            border = OmarchyTokens.SubtleBorder,
                            modifier = Modifier.padding(end = 4.dp),
                        ) {
                            Text(
                                text = stringResource(strings.format_btn),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.Mauve,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            )
                        }

                        // Salvar
                        IconButton(
                            onClick = { saveFile() },
                            enabled = isModified && !isSaving,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                painter = painterResource(drawables.save),
                                contentDescription = com.rk.resources.strings.omarchy_save.getString(),
                                tint =
                                    if (isModified) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        // Executar no Terminal
                        if (
                            fileType == EditorFileType.PYTHON ||
                                fileType == EditorFileType.SHELL ||
                                fileType == EditorFileType.JAVASCRIPT
                        ) {
                            IconButton(
                                onClick = {
                                    saveFile()
                                    val cmd =
                                        when (fileType) {
                                            EditorFileType.PYTHON -> "python3 \"${file.absolutePath}\""
                                            EditorFileType.SHELL -> "bash \"${file.absolutePath}\""
                                            EditorFileType.JAVASCRIPT -> "node \"${file.absolutePath}\""
                                            else -> ""
                                        }
                                    if (cmd.isNotBlank()) onRunInTerminal?.invoke(cmd)
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    painter = painterResource(drawables.run),
                                    contentDescription = com.rk.resources.strings.omarchy_run_btn.getString(),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        // Alternar Split
                        IconButton(
                            onClick = onToggleSplit,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                painter = painterResource(drawables.refresh),
                                contentDescription = com.rk.resources.strings.omarchy_split_screen.getString(),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp),
                            )
                        }

                        // Fechar
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = com.rk.resources.strings.omarchy_close.getString(),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Barra de busca expansível
                    if (showSearchBar) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(com.rk.resources.strings.omarchy_find_in_code.getString(), fontSize = 12.sp) },
                                modifier = Modifier.weight(1f).height(42.dp),
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 12.sp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$searchMatchesCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // Corpo de Edição
            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            } else if (blockedReason != null) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().background(OmarchyTokens.VoidBg).padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = OmarchyTokens.WindowShape,
                        color = OmarchyTokens.WindowBg,
                        border = OmarchyTokens.SubtleBorder,
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = file.name,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = OmarchyTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = blockedReason ?: com.rk.resources.strings.omarchy_not_editable_text.getString(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = OmarchyTokens.TextSecondary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    onClick = { openFileExternally(context, file) },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = BorderStroke(1.dp, OmarchyTokens.Cyan.copy(alpha = 0.7f)),
                                ) {
                                    Text(
                                        text = com.rk.resources.strings.omarchy_open_externally.getString(),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OmarchyTokens.Cyan,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                                Surface(
                                    onClick = {
                                        WorkspaceState.closeEditorFile(file)
                                        onClose()
                                    },
                                    shape = OmarchyTokens.TagShape,
                                    color = OmarchyTokens.PanelBg,
                                    border = OmarchyTokens.SubtleBorder,
                                ) {
                                    Text(
                                        text = com.rk.resources.strings.omarchy_close.getString(),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = OmarchyTokens.TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val lines = remember(textContent) { textContent.lines() }
                val verticalScroll = rememberScrollState()
                val horizontalScroll = rememberScrollState()

                Row(modifier = Modifier.weight(1f).fillMaxWidth().background(OmarchyTokens.VoidBg)) {
                    // Coluna de Números de Linha
                    Column(
                        modifier =
                            Modifier.fillMaxHeight()
                                .width(40.dp)
                                .background(OmarchyTokens.BarBg)
                                .verticalScroll(verticalScroll)
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        lines.indices.forEach { index ->
                            Text(
                                text = "${index + 1}",
                                style =
                                    TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = (fontSizeSp * 1.35f).sp,
                                        color = OmarchyTokens.TextMuted,
                                    ),
                                maxLines = 1,
                            )
                        }
                    }

                    val syntaxTransformation = remember(fileType) { SyntaxHighlightTransformation(fileType) }

                    Box(
                        modifier =
                            Modifier.weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = 6.dp)
                                .then(
                                    if (wordWrap) Modifier.verticalScroll(verticalScroll)
                                    else Modifier.verticalScroll(verticalScroll).horizontalScroll(horizontalScroll)
                                )
                    ) {
                        BasicTextField(
                            value = textContent,
                            onValueChange = { onTextChange(it) },
                            visualTransformation = syntaxTransformation,
                            textStyle =
                                TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = fontSizeSp.sp,
                                    color = OmarchyTokens.TextPrimary,
                                    lineHeight = (fontSizeSp * 1.35f).sp,
                                ),
                            cursorBrush = SolidColor(OmarchyTokens.Blue),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

private class SyntaxHighlightTransformation(private val fileType: EditorFileType) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        // Limite de segurança para arquivos muito grandes
        if (raw.length > 60_000) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val highlighted = buildAnnotatedString {
            append(raw)
            // Comentários (//..., #..., /*...*/, <!--...-->)
            COMMENT_REGEX.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = OmarchyTokens.TextMuted), m.range.first, m.range.last + 1)
            }
            // Strings ("...", '...', `...`)
            STRING_REGEX.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = OmarchyTokens.Green), m.range.first, m.range.last + 1)
            }
            // Tags HTML/XML
            if (fileType == EditorFileType.HTML || fileType == EditorFileType.XML) {
                TAG_REGEX.findAll(raw).forEach { m ->
                    addStyle(SpanStyle(color = OmarchyTokens.Blue), m.range.first, m.range.last + 1)
                }
            }
            // Palavras-chave (VS Code Tokyo Night Mauve)
            KEYWORD_REGEX.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = OmarchyTokens.Mauve, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
            // Números
            NUMBER_REGEX.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = OmarchyTokens.Orange), m.range.first, m.range.last + 1)
            }
            // Anotações (@Composable, @Override, etc.)
            ANNOTATION_REGEX.findAll(raw).forEach { m ->
                addStyle(SpanStyle(color = OmarchyTokens.Yellow), m.range.first, m.range.last + 1)
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }

    companion object {
        private val COMMENT_REGEX = Regex("""(//[^\n]*|/\*[\s\S]*?\*/|<!--[\s\S]*?-->|#[^\n]*)""")
        private val STRING_REGEX = Regex("""("([^"\\]|\\.)*"|'([^'\\]|\\.)*'|`([^`\\]|\\.)*`)""")
        private val TAG_REGEX = Regex("""</?[A-Za-z0-9_:-]+|/?>""")
        private val KEYWORD_REGEX =
            Regex(
                """\b(fun|val|var|class|object|interface|enum|data|sealed|private|public|internal|override|suspend|return|if|else|when|for|while|do|try|catch|finally|import|package|true|false|null|def|async|await|const|let|function|export|from|in|is|as|new|this|super|void|int|boolean|string)\b"""
            )
        private val NUMBER_REGEX = Regex("""\b\d+(\.\d+)?\b""")
        private val ANNOTATION_REGEX = Regex("""@[A-Za-z_][A-Za-z0-9_]*""")
    }
}

private fun formatCodeDocument(content: String, fileType: EditorFileType): String {
    if (fileType == EditorFileType.JSON) {
        val trimmed = content.trim()
        runCatching {
            return if (trimmed.startsWith("{")) {
                org.json.JSONObject(trimmed).toString(2) + "\n"
            } else if (trimmed.startsWith("[")) {
                org.json.JSONArray(trimmed).toString(2) + "\n"
            } else content
        }
    }
    // Formatação leve de indentação e limpeza de espaços finais (funciona para Kotlin/JS/HTML/CSS/Python/Shell)
    val lines = content.lines()
    var indent = 0
    val out = ArrayList<String>(lines.size)
    for (rawLine in lines) {
        val line = rawLine.replace("\t", "    ").trimEnd()
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            out.add("")
            continue
        }
        if (fileType != EditorFileType.PYTHON) {
            if (trimmed.startsWith("}") || trimmed.startsWith("]") || trimmed.startsWith(")")) {
                indent = (indent - 1).coerceAtLeast(0)
            }
            out.add("    ".repeat(indent) + trimmed)
            val opens = trimmed.count { it == '{' || it == '[' } - trimmed.count { it == '}' || it == ']' }
            if (opens > 0) indent += opens
        } else {
            out.add(line)
        }
    }
    return out.joinToString("\n")
}

private val MEDIA_AND_BINARY_EXTENSIONS =
    setOf(
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif", "ico",
        "mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "flv", "wmv",
        "mp3", "wav", "ogg", "opus", "flac", "aac", "m4a", "mid", "midi", "wma",
        "pdf", "apk", "aab", "zip", "tar", "gz", "bz2", "xz", "7z", "rar",
        "so", "dex", "jar", "class", "o", "a", "bin", "db", "sqlite",
        "ttf", "otf", "woff", "woff2", "wasm", "exe", "dll", "iso", "img",
    )

internal fun isMediaOrBinaryExtension(ext: String): Boolean =
    ext.lowercase(java.util.Locale.ROOT) in MEDIA_AND_BINARY_EXTENSIONS

internal fun isLikelyBinaryOrTooLarge(file: File, maxEditorBytes: Long = 512L * 1024L): String? {
    val ext = file.extension.lowercase(java.util.Locale.ROOT)
    if (isMediaOrBinaryExtension(ext)) {
        return com.rk.resources.strings.omarchy_media_binary_file.getFilledString(ext)
    }
    val size = runCatching { file.length() }.getOrDefault(0L)
    if (size > maxEditorBytes) {
        return com.rk.resources.strings.omarchy_file_too_large.getFilledString(size / 1024)
    }
    val sample =
        runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                val read = input.read(buf)
                if (read <= 0) ByteArray(0) else buf.copyOf(read)
            }
        }
            .getOrDefault(ByteArray(0))
    if (sample.isNotEmpty()) {
        var controlCount = 0
        for (b in sample) {
            val u = b.toInt() and 0xFF
            if (u == 0) return com.rk.resources.strings.omarchy_binary_detected.getString()
            if (u < 0x20 && u != 0x09 && u != 0x0A && u != 0x0D) {
                controlCount++
            }
        }
        if (controlCount * 5 > sample.size) {
            return com.rk.resources.strings.omarchy_binary_detected.getString()
        }
    }
    return null
}

internal fun openFileExternally(context: Context, file: File) {
    val ext = file.extension.lowercase(java.util.Locale.ROOT)
    val mime =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "avi" -> "video/x-msvideo"
                "mov" -> "video/quicktime"
                "3gp" -> "video/3gpp"
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                "ogg", "opus" -> "audio/ogg"
                "flac" -> "audio/flac"
                "aac", "m4a" -> "audio/mp4"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "bmp" -> "image/bmp"
                "heic", "heif" -> "image/heif"
                "pdf" -> "application/pdf"
                "apk" -> "application/vnd.android.package-archive"
                "zip" -> "application/zip"
                else -> "*/*"
            }
    runCatching {
        val uri =
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        val intent =
            android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                )
            }
        context.startActivity(intent)
    }.onFailure { err ->
        android.widget.Toast.makeText(
            context,
            com.rk.resources.strings.omarchy_cannot_open_file.getFilledString(file.name,
                err.message ?: com.rk.resources.strings.omarchy_no_compatible_app.getString(),
            ),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}
