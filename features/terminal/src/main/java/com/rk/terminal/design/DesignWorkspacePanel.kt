package com.rk.terminal.design

import com.rk.resources.getString
import android.os.FileObserver
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.rk.activities.terminal.Terminal
import com.rk.resources.strings
import com.rk.terminal.EmbeddedTextEditor
import com.rk.terminal.ProjectsManager
import com.rk.terminal.WorkspaceMode
import com.rk.terminal.WorkspaceState
import com.rk.theme.OmarchyTokens
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Aba "Design" do workspace — Visual Designer nativo.
 *
 * Esquerda: árvore de componentes do XML. Centro: prévia renderizada com Views Android reais (toque para selecionar).
 * Direita: inspetor de propriedades que grava de volta no XML preservando o restante do arquivo.
 */
@Composable
fun DesignWorkspacePanel(
    terminalActivity: Terminal,
    scope: CoroutineScope,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = {},
) {
    val context = LocalContext.current
    val explorerPath = terminalActivity.explorerPath
    val projectDir =
        remember(WorkspaceState.activeProjectDir, explorerPath) {
            val expFile = File(explorerPath)
            if (explorerPath.isNotBlank() &&
                explorerPath != "/sdcard" &&
                explorerPath != "/sdcard/" &&
                expFile.isDirectory &&
                ProjectsManager.isAndroidProject(expFile)
            ) {
                explorerPath
            } else {
                WorkspaceState.activeProjectDir
            }
        }
    val renderer = remember(projectDir) { LayoutViewRenderer(context, File(projectDir)) }

    var layoutFiles by remember(projectDir) { mutableStateOf(emptyList<File>()) }
    var document by remember(projectDir) { mutableStateOf<LayoutXmlDocument?>(null) }
    var composeModel by remember(projectDir) { mutableStateOf<ComposeScreenModel?>(null) }
    var selectedComposeNode by remember(projectDir) { mutableStateOf<ComposeUiNode?>(null) }
    var parseError by remember(projectDir) { mutableStateOf<String?>(null) }
    var renderVersion by remember(projectDir) { mutableStateOf(0) }

    // ── Descobre res/layout/*.xml e telas @Composable (.kt) do projeto ───
    LaunchedEffect(projectDir, DesignState.reloadTick) {
        val root = File(projectDir)
        val (allFiles, entryFile) =
            withContext(Dispatchers.IO) {
                val xmls = discoverLayoutFiles(root)
                val kts = ComposeUiAnalyzer.discoverComposeFiles(root)
                val entry = ComposeUiAnalyzer.findLauncherEntryFile(root, xmls, kts)
                (xmls + kts) to (entry ?: xmls.firstOrNull() ?: kts.firstOrNull())
            }
        layoutFiles = allFiles
        val current = DesignState.currentFile
        if (current == null || current !in allFiles) {
            DesignState.currentFile = entryFile
        }
    }

    // ── Carrega e parseia o XML ou @Composable atual ────────────────────
    val currentFile = DesignState.currentFile
    LaunchedEffect(currentFile, DesignState.reloadTick, DesignState.externalChangeTick) {
        val file = currentFile ?: return@LaunchedEffect
        if (file.extension.equals("kt", ignoreCase = true)) {
            document = null
            val parsed = withContext(Dispatchers.IO) { ComposeUiAnalyzer.parseFile(file) }
            composeModel = parsed
            selectedComposeNode = null
            parseError = if (parsed == null) com.rk.resources.strings.omarchy_design_failed_composable.getString() else null
        } else {
            composeModel = null
            selectedComposeNode = null
            withContext(Dispatchers.IO) {
                runCatching {
                    file.readText()
                }
                    .onSuccess { text ->
                        runCatching { LayoutXmlDocument.parse(text) }
                            .onSuccess {
                                document = it
                                parseError = null
                            }
                            .onFailure { parseError = it.message ?: com.rk.resources.strings.omarchy_design_invalid_xml.getString() }
                    }
                    .onFailure { parseError = it.message ?: com.rk.resources.strings.omarchy_design_failed_read.getString() }
            }
            if (DesignState.selectedPath != null && document?.nodeAt(DesignState.selectedPath) == null) {
                DesignState.clearSelection()
            }
        }
    }

    // ── FileObserver: detecta edições externas (editor/terminal/git) ────
    DisposableEffect(currentFile) {
        val file = currentFile
        if (file == null) {
            onDispose {}
        } else {
            val observer =
                object :
                    FileObserver(
                        file.absolutePath,
                        FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO,
                    ) {
                    override fun onEvent(event: Int, path: String?) {
                        DesignState.externalChangeTick++
                    }
                }
            observer.startWatching()
            onDispose { observer.stopWatching() }
        }
    }

    val doc = document
    val selectedNode = doc?.nodeAt(DesignState.selectedPath)
    val mode = DesignState.mode

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        DesignToolbar(
            files = layoutFiles,
            currentFile = currentFile,
            mode = mode,
            onFileSelected = { file ->
                DesignState.currentFile = file
                DesignState.clearSelection()
            },
            onModeChange = { newMode ->
                DesignState.mode = newMode
                if (newMode == DesignMode.DESIGN) DesignState.reloadTick++
            },
            onPickFolder = { WorkspaceState.currentMode = WorkspaceMode.FILES },
            onClose = onClose,
        )
        HorizontalDivider()

        if (mode == DesignMode.CODE) {
            // Modo Código: editor embutido, grava direto no arquivo.
            EmbeddedTextEditor(
                file = currentFile,
                context = context,
                modifier = Modifier.fillMaxSize(),
                onClose = { DesignState.mode = DesignMode.DESIGN },
            )
        } else if (currentFile?.extension.equals("kt", ignoreCase = true)) {
            // Modo Jetpack Compose (@Composable)
            Column(modifier = Modifier.fillMaxSize()) {
                ComposePreviewCanvas(
                    model = composeModel,
                    selectedNodeId = selectedComposeNode?.id,
                    onSelectNode = { selectedComposeNode = it },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                val sel = selectedComposeNode
                if (sel != null && sel.textRange != null && mode == DesignMode.DESIGN) {
                    var editTxt by remember(sel.id, sel.label) { mutableStateOf(sel.label.orEmpty()) }
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .background(OmarchyTokens.PanelBg)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = editTxt,
                            onValueChange = { editTxt = it },
                            label = { Text("${sel.tag} text", fontSize = 10.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        ModeChip(
                            label = "✓",
                            selected = true,
                            onClick = {
                                val f = currentFile ?: return@ModeChip
                                val range = sel.textRange
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        val raw = f.readText()
                                        if (range.first >= 0 && range.last < raw.length) {
                                            val updated = raw.substring(0, range.first) + editTxt.replace("\"", "\\\"") + raw.substring(range.last + 1)
                                            f.writeText(updated)
                                            DesignState.reloadTick++
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else {
            fun commitDoc(newDoc: LayoutXmlDocument, newSelectedPath: String? = DesignState.selectedPath) {
                document = newDoc
                if (newSelectedPath != null) DesignState.select(newSelectedPath)
                val file = currentFile
                if (file != null) {
                    scope.launch(Dispatchers.IO) { runCatching { file.writeText(newDoc.text) } }
                }
                renderVersion++
            }

            var showTreeSheet by remember { mutableStateOf(false) }
            var showPropsSheet by remember { mutableStateOf(false) }
            var showAddMenu by remember { mutableStateOf(false) }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 680.dp
                if (isWide) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (mode == DesignMode.DESIGN) {
                            ComponentTree(
                                document = doc,
                                modifier =
                                    Modifier.width(160.dp)
                                        .fillMaxHeight()
                                        .background(OmarchyTokens.PanelBg)
                                        .padding(vertical = 6.dp),
                            )
                        }
                        PreviewPane(
                            document = doc,
                            parseError = parseError,
                            currentFile = currentFile,
                            renderer = renderer,
                            renderVersion = renderVersion + DesignState.reloadTick,
                            selectable = mode == DesignMode.DESIGN,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        if (mode == DesignMode.DESIGN) {
                            InspectorPanel(
                                document = doc,
                                node = selectedNode,
                                onAttributeChange = { name, value ->
                                    val d = document ?: return@InspectorPanel
                                    val n = selectedNode ?: return@InspectorPanel
                                    runCatching { d.withAttribute(n, name, value) }.onSuccess { commitDoc(it) }
                                },
                                modifier = Modifier.width(220.dp).fillMaxHeight().background(OmarchyTokens.PanelBg),
                            )
                        }
                    }
                } else {
                    // Phone / portrait: full-width Android UI Preview + graphical bottom bar & overlays
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            PreviewPane(
                                document = doc,
                                parseError = parseError,
                                currentFile = currentFile,
                                renderer = renderer,
                                renderVersion = renderVersion + DesignState.reloadTick,
                                selectable = mode == DesignMode.DESIGN,
                                modifier = Modifier.fillMaxSize(),
                            )

                            if (mode == DesignMode.DESIGN && showTreeSheet) {
                                Surface(
                                    shape = OmarchyTokens.WindowShape,
                                    color = OmarchyTokens.WindowBg.copy(alpha = 0.96f),
                                    border = OmarchyTokens.windowBorder(true),
                                    modifier = Modifier.fillMaxWidth().height(230.dp).align(Alignment.BottomCenter),
                                ) {
                                    ComponentTree(
                                        document = doc,
                                        modifier = Modifier.fillMaxSize().padding(vertical = 6.dp),
                                    )
                                }
                            }

                            if (mode == DesignMode.DESIGN && showPropsSheet) {
                                Surface(
                                    shape = OmarchyTokens.WindowShape,
                                    color = OmarchyTokens.WindowBg.copy(alpha = 0.96f),
                                    border = OmarchyTokens.windowBorder(true),
                                    modifier = Modifier.fillMaxWidth().height(270.dp).align(Alignment.BottomCenter),
                                ) {
                                    InspectorPanel(
                                        document = doc,
                                        node = selectedNode,
                                        onAttributeChange = { name, value ->
                                            val d = document ?: return@InspectorPanel
                                            val n = selectedNode ?: return@InspectorPanel
                                            runCatching { d.withAttribute(n, name, value) }.onSuccess { commitDoc(it) }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }

                        if (mode == DesignMode.DESIGN) {
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .background(OmarchyTokens.PanelBg)
                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                ModeChip(
                                    label = "tree",
                                    selected = showTreeSheet,
                                    onClick = {
                                        showTreeSheet = !showTreeSheet
                                        if (showTreeSheet) showPropsSheet = false
                                    },
                                )
                                ModeChip(
                                    label = "props",
                                    selected = showPropsSheet,
                                    onClick = {
                                        showPropsSheet = !showPropsSheet
                                        if (showPropsSheet) showTreeSheet = false
                                    },
                                )
                                Box {
                                    ModeChip(
                                        label = "+ add",
                                        selected = showAddMenu,
                                        onClick = { showAddMenu = true },
                                    )
                                    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                                        listOf("TextView", "Button", "EditText", "ImageView", "Switch", "ProgressBar", "LinearLayout")
                                            .forEach { tag ->
                                                DropdownMenuItem(
                                                    text = { Text(tag, fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                                                    onClick = {
                                                        showAddMenu = false
                                                        val d = document ?: return@DropdownMenuItem
                                                        val target = selectedNode ?: d.root
                                                        runCatching { d.insertComponent(target, tag) }.onSuccess { commitDoc(it) }
                                                    },
                                                )
                                            }
                                    }
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                ModeChip(
                                    label = "↑",
                                    selected = false,
                                    onClick = {
                                        val d = document ?: return@ModeChip
                                        val n = selectedNode ?: return@ModeChip
                                        runCatching { d.moveNode(n, -1) }.getOrNull()?.let { (nd, np) -> commitDoc(nd, np) }
                                    },
                                )
                                ModeChip(
                                    label = "↓",
                                    selected = false,
                                    onClick = {
                                        val d = document ?: return@ModeChip
                                        val n = selectedNode ?: return@ModeChip
                                        runCatching { d.moveNode(n, +1) }.getOrNull()?.let { (nd, np) -> commitDoc(nd, np) }
                                    },
                                )
                                ModeChip(
                                    label = "✕",
                                    selected = false,
                                    onClick = {
                                        val d = document ?: return@ModeChip
                                        val n = selectedNode ?: return@ModeChip
                                        if (n.path.isNotEmpty()) {
                                            runCatching { d.deleteNode(n) }.onSuccess {
                                                DesignState.select("")
                                                commitDoc(it, "")
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ── Barra de ferramentas (arquivo + modos) ──────────────────────────────

@Composable
private fun DesignToolbar(
    files: List<File>,
    currentFile: File?,
    mode: DesignMode,
    onFileSelected: (File) -> Unit,
    onModeChange: (DesignMode) -> Unit,
    onPickFolder: () -> Unit,
    onClose: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            Text(
                text = currentFile?.name ?: com.rk.resources.strings.omarchy_design_no_layout.getString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier.clip(RoundedCornerShape(0.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(enabled = files.isNotEmpty()) { menuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                files.forEach { file ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = file.parentFile?.name + "/" + file.name,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onFileSelected(file)
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        DesignMode.entries.forEach { m ->
            ModeChip(
                label =
                    when (m) {
                        DesignMode.DESIGN -> "Design"
                        DesignMode.CODE -> stringResource(strings.source_code_label)
                        DesignMode.PREVIEW -> stringResource(strings.preview_btn)
                    },
                selected = mode == m,
                onClick = { onModeChange(m) },
            )
        }

        ModeChip(
            label = "dir",
            selected = false,
            onClick = onPickFolder,
        )

        ModeChip(
            label = "✕",
            selected = false,
            onClick = onClose,
        )
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        color =
            if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        modifier =
            Modifier.clip(RoundedCornerShape(0.dp))
                .background(
                    if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

// ── Árvore ──────────────────────────────────────────────────────────────

@Composable
private fun ComponentTree(document: LayoutXmlDocument?, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = "Componentes",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
        if (document != null) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(document.elements, key = { it.path }) { node ->
                    ComponentTreeRow(
                        node = node,
                        isSelected = node.path == DesignState.selectedPath,
                        onClick = { DesignState.select(node.path) },
                    )
                }
            }
        } else {
            EmptyHint(com.rk.resources.strings.omarchy_design_no_xml.getString())
        }
    }
}

@Composable
private fun ComponentTreeRow(
    node: LayoutNode,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val depth = if (node.path.isEmpty()) 0 else node.path.count { it == '/' } + 1
    val color =
        when {
            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
            node.simpleTag.endsWith("Layout") -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = (8 + depth * 12).dp, end = 6.dp)
                .background(
                    if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    RoundedCornerShape(0.dp),
                )
                .clickable(onClick = onClick)
                .padding(vertical = 3.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = node.simpleTag,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = color,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
        node.idName?.let {
            Text(
                text = " #$it",
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
            )
        }
    }
}

// ── Prévia renderizada ──────────────────────────────────────────────────

@Composable
private fun PreviewPane(
    document: LayoutXmlDocument?,
    parseError: String?,
    currentFile: File?,
    renderer: LayoutViewRenderer,
    renderVersion: Int,
    selectable: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(
                    text = currentFile?.name ?: com.rk.resources.strings.omarchy_design_no_layout_open.getString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text =
                        when {
                            parseError != null -> "⚠ $parseError"
                            currentFile == null -> com.rk.resources.strings.omarchy_design_no_xml_found.getString()
                            else -> currentFile.parentFile?.name + "/" + currentFile.name
                        },
                    style = MaterialTheme.typography.labelSmall,
                    color =
                        if (parseError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    maxLines = 1,
                )
            }
        }
        HorizontalDivider()

        if (document != null && parseError == null) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFFFAFAFA))) {
                // Ler renderVersion aqui garante recomposição e re-execução do
                // update do AndroidView quando a prévia precisa mudar.
                @Suppress("UNUSED_EXPRESSION") renderVersion
                AndroidView(
                    factory = { ctx ->
                        android.widget.FrameLayout(ctx).apply {
                            setBackgroundColor(android.graphics.Color.parseColor("#FAFAFA"))
                        }
                    },
                    update = { frame ->
                        frame.removeAllViews()
                        val view = renderer.render(document)
                        frame.addView(view)
                        if (selectable) {
                            // Mapeia toques em cada View de volta ao caminho do nó.
                            renderer.viewByPath.forEach { (path, v) ->
                                v.isClickable = true
                                v.setOnClickListener { DesignState.select(path) }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            EmptyHint(parseError ?: stringResource(strings.omarchy_design_waiting_layout))
        }
    }
}

// ── Inspetor ────────────────────────────────────────────────────────────

@Composable
private fun InspectorPanel(
    document: LayoutXmlDocument?,
    node: LayoutNode?,
    onAttributeChange: (name: String, value: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(10.dp).verticalScroll(rememberScrollState())) {
        if (node == null) {
            EmptyHint(stringResource(strings.omarchy_design_tap_to_edit))
        } else {
            Text(
                text = node.simpleTag,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            node.idName?.let {
                Text(
                    text = "id: $it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            // Campos relevantes por tipo de componente.
            for (field in buildInspectorFields(node)) {
                InspectorField(
                    label = field.label,
                    attributeName = field.attribute,
                    value = node.attr(field.attribute) ?: "",
                    onCommit = { onAttributeChange(field.attribute, it.ifBlank { null }) },
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

private data class InspectorField(val label: String, val attribute: String)

private fun buildInspectorFields(node: LayoutNode): List<InspectorField> {
    val fields =
        mutableListOf(
            InspectorField("ID", "android:id"),
            InspectorField("Largura", "android:layout_width"),
            InspectorField("Altura", "android:layout_height"),
        )
    when (node.simpleTag) {
        "TextView",
        "Button",
        "EditText" -> {
            fields += InspectorField("Texto", "android:text")
            fields += InspectorField("Tamanho", "android:textSize")
            fields += InspectorField("Cor texto", "android:textColor")
        }
        "ImageView",
        "ImageButton" -> {
            fields += InspectorField("Src", "android:src")
            fields += InspectorField("Escala", "android:scaleType")
        }
        "LinearLayout" -> {
            fields += InspectorField(com.rk.resources.strings.omarchy_design_orientation.getString(), "android:orientation")
            fields += InspectorField("Gravity", "android:gravity")
        }
    }
    fields += InspectorField("Margem", "android:layout_margin")
    fields += InspectorField("Padding", "android:padding")
    fields += InspectorField("Background", "android:background")
    fields += InspectorField("Visibilidade", "android:visibility")
    return fields
}

@Composable
private fun InspectorField(
    label: String,
    attributeName: String,
    value: String,
    onCommit: (String) -> Unit,
) {
    var local by remember(attributeName, value) { mutableStateOf(value) }
    OutlinedTextField(
        value = local,
        onValueChange = { local = it },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        modifier = Modifier.fillMaxWidth().border(0.dp, Color.Transparent, RoundedCornerShape(0.dp)),
        trailingIcon = {
            if (local != value) {
                Text(
                    text = "✓",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 4.dp).clickable { onCommit(local) },
                )
            }
        },
    )
}

// ── Utilitários ─────────────────────────────────────────────────────────

@Composable
private fun EmptyHint(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

private fun discoverLayoutFiles(root: File): List<File> {
    if (!root.isDirectory) return emptyList()
    val results = mutableListOf<File>()
    val queue = ArrayDeque<File>()
    queue.add(root)
    var visited = 0
    while (queue.isNotEmpty() && visited < 4000 && results.size < 500) {
        val dir = queue.removeFirst()
        visited++
        val name = dir.name
        if (name == "build" || name == ".git" || name == ".gradle" || name == "node_modules") continue
        val children = dir.listFiles() ?: continue
        for (child in children) {
            if (child.isDirectory) {
                if (child.name.startsWith("layout") && dir.name == "res") {
                    child.listFiles()?.filter { it.isFile && it.extension == "xml" }?.let { results += it }
                } else {
                    queue.add(child)
                }
            }
        }
    }
    return results.sortedBy { it.absolutePath }
}
