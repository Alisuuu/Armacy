package com.rk.terminal.design

import com.rk.resources.getString
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rk.theme.OmarchyTokens
import java.io.File

data class ComposeUiNode(
    val id: String,
    val tag: String,
    val label: String?,
    val textRange: IntRange?,
    val children: List<ComposeUiNode> = emptyList(),
)

data class ComposeScreenModel(
    val file: File,
    val composableName: String,
    val roots: List<ComposeUiNode>,
)

object ComposeUiAnalyzer {
    private val LAYOUT_TAGS =
        setOf(
            "Column",
            "Row",
            "Box",
            "Surface",
            "Card",
            "Scaffold",
            "LazyColumn",
            "LazyRow",
            "AlertDialog",
        )
    private val LEAF_TAGS =
        setOf(
            "Text",
            "Button",
            "OutlinedButton",
            "TextButton",
            "OutlinedTextField",
            "TextField",
            "Switch",
            "Checkbox",
            "LinearProgressIndicator",
            "HorizontalDivider",
            "Spacer",
            "Icon",
        )
    private val ALL_TAGS = LAYOUT_TAGS + LEAF_TAGS

    fun discoverComposeFiles(root: File): List<File> {
        if (!root.isDirectory) return emptyList()
        val results = mutableListOf<File>()
        val queue = ArrayDeque<File>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 4000 && results.size < 250) {
            val dir = queue.removeFirst()
            visited++
            val name = dir.name
            if (name == "build" || name == ".git" || name == ".gradle" || name == "node_modules") continue
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    queue.add(child)
                } else if (child.isFile && child.extension == "kt") {
                    val text = runCatching { child.readText() }.getOrNull() ?: continue
                    if (text.contains("@Composable")) {
                        results.add(child)
                    }
                }
            }
        }
        return results.sortedBy { it.name.lowercase() }
    }

    /**
     * Resolves the AndroidManifest.xml LAUNCHER Activity and returns either its layout XML
     * (from setContentView(R.layout.xxx)) or its Kotlin file (from setContent { ... }).
     */
    fun findLauncherEntryFile(projectRoot: File, layoutFiles: List<File>, composeFiles: List<File>): File? {
        val manifests =
            listOf(
                File(projectRoot, "app/src/main/AndroidManifest.xml"),
                File(projectRoot, "src/main/AndroidManifest.xml"),
            ).filter { it.isFile }
        val manifestText = manifests.firstOrNull()?.let { runCatching { it.readText() }.getOrNull() } ?: return null

        // Find <activity ... android:name="..."> block containing MAIN + LAUNCHER
        val activityRegex = Regex("""<activity\b([^>]*)>([\s\S]*?)</activity>""")
        var launcherActivityName: String? = null
        for (m in activityRegex.findAll(manifestText)) {
            val body = m.groupValues[2]
            if (body.contains("android.intent.action.MAIN") && body.contains("android.intent.category.LAUNCHER")) {
                val attrs = m.groupValues[1]
                launcherActivityName =
                    Regex("""android:name\s*=\s*"([^"]+)"""")
                        .find(attrs)
                        ?.groupValues
                        ?.get(1)
                break
            }
        }
        val simpleName = launcherActivityName?.substringAfterLast('.') ?: return null

        val activityKt =
            composeFiles.firstOrNull { it.nameWithoutExtension == simpleName }
                ?: findFileByName(projectRoot, "$simpleName.kt")
                ?: findFileByName(projectRoot, "$simpleName.java")
                ?: return null

        val actText = runCatching { activityKt.readText() }.getOrNull() ?: return activityKt
        Regex("""setContentView\(\s*R\.layout\.([A-Za-z0-9_]+)\s*\)""").find(actText)?.let { lm ->
            val layoutName = "${lm.groupValues[1]}.xml"
            layoutFiles.firstOrNull { it.name == layoutName }?.let { return it }
        }
        if (actText.contains("setContent")) {
            // Check if it calls a Screen composable in composeFiles
            val calledScreen =
                Regex("""([A-Z][A-Za-z0-9_]*Screen|[A-Z][A-Za-z0-9_]*App|[A-Z][A-Za-z0-9_]*Content)\s*\(""")
                    .find(actText)
                    ?.groupValues
                    ?.get(1)
            if (calledScreen != null) {
                composeFiles.firstOrNull {
                    runCatching { it.readText().contains("fun $calledScreen(") }.getOrDefault(false)
                }?.let { return it }
            }
            if (activityKt in composeFiles) return activityKt
        }
        return null
    }

    private fun findFileByName(root: File, targetName: String): File? {
        val q = ArrayDeque<File>()
        q.add(root)
        var visited = 0
        while (q.isNotEmpty() && visited < 3000) {
            val d = q.removeFirst()
            visited++
            if (d.name in setOf("build", ".git", ".gradle")) continue
            d.listFiles()?.forEach { c ->
                if (c.isDirectory) q.add(c) else if (c.name == targetName) return c
            }
        }
        return null
    }

    fun parseFile(file: File): ComposeScreenModel? {
        val src = runCatching { file.readText() }.getOrNull() ?: return null
        val fnMatch = Regex("""@Composable[\s\S]{0,120}?fun\s+([A-Za-z0-9_]+)\s*\(""").find(src)
        val fnName = fnMatch?.groupValues?.get(1) ?: file.nameWithoutExtension
        val bodyStart = fnMatch?.let { src.indexOf('{', it.range.last) } ?: 0
        val bodyEnd = if (bodyStart > 0) findMatchingBrace(src, bodyStart) else src.length
        val sliceStart = if (bodyStart > 0) bodyStart + 1 else 0
        val nodes = parseCallsInRange(src, sliceStart, bodyEnd, "0")
        return ComposeScreenModel(file = file, composableName = fnName, roots = nodes)
    }

    private fun parseCallsInRange(src: String, start: Int, end: Int, prefix: String): List<ComposeUiNode> {
        val out = mutableListOf<ComposeUiNode>()
        var i = start
        var childIdx = 0
        while (i < end) {
            val m = Regex("""\b(${ALL_TAGS.joinToString("|")})\s*(?:\(|\{)""").find(src, i) ?: break
            if (m.range.first >= end) break
            val tag = m.groupValues[1]
            val openCharIdx = m.range.last
            var argsEnd = openCharIdx
            var literalRange: IntRange? = null
            var literalLabel: String? = null

            if (src[openCharIdx] == '(') {
                argsEnd = findMatchingParen(src, openCharIdx)
                val argsText = src.substring(openCharIdx + 1, argsEnd)
                val strMatch =
                    Regex("""(?:text|label|title|placeholder)\s*=\s*"((?:\\"|[^"])*)"""")
                        .find(argsText)
                        ?: Regex("""^\s*"((?:\\"|[^"])*)"""")
                            .find(argsText)
                if (strMatch != null) {
                    literalLabel = strMatch.groupValues[1]
                    val absStart = openCharIdx + 1 + strMatch.groups[1]!!.range.first
                    val absEnd = openCharIdx + 1 + strMatch.groups[1]!!.range.last
                    literalRange = absStart..absEnd
                }
            }

            // Check for trailing lambda '{ ... }'
            var k = argsEnd + 1
            while (k < end && src[k].isWhitespace()) k++
            var blockEnd = argsEnd + 1
            val children =
                if (k < end && src[k] == '{') {
                    blockEnd = findMatchingBrace(src, k) + 1
                    parseCallsInRange(src, k + 1, blockEnd - 1, "$prefix.$childIdx")
                } else if (src[openCharIdx] == '{') {
                    blockEnd = findMatchingBrace(src, openCharIdx) + 1
                    parseCallsInRange(src, openCharIdx + 1, blockEnd - 1, "$prefix.$childIdx")
                } else {
                    emptyList()
                }

            out.add(
                ComposeUiNode(
                    id = "$prefix.$childIdx",
                    tag = tag,
                    label = literalLabel,
                    textRange = literalRange,
                    children = children,
                )
            )
            childIdx++
            i = maxOf(blockEnd, m.range.last + 1)
        }
        return out
    }

    private fun findMatchingParen(s: String, openIdx: Int): Int {
        var depth = 0
        var inStr = false
        for (i in openIdx until s.length) {
            val c = s[i]
            if (c == '"' && (i == 0 || s[i - 1] != '\\')) inStr = !inStr
            else if (!inStr) {
                if (c == '(') depth++
                else if (c == ')') {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return s.length - 1
    }

    private fun findMatchingBrace(s: String, openIdx: Int): Int {
        var depth = 0
        var inStr = false
        for (i in openIdx until s.length) {
            val c = s[i]
            if (c == '"' && (i == 0 || s[i - 1] != '\\')) inStr = !inStr
            else if (!inStr) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return s.length - 1
    }
}

@Composable
fun ComposePreviewCanvas(
    model: ComposeScreenModel?,
    selectedNodeId: String?,
    onSelectNode: (ComposeUiNode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize().background(OmarchyTokens.VoidBg),
        color = OmarchyTokens.VoidBg,
    ) {
        if (model == null || model.roots.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = com.rk.resources.strings.omarchy_design_no_composable.getString(),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = OmarchyTokens.TextMuted,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "@Composable ${model.composableName}()",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Cyan,
                )
                model.roots.forEach { node ->
                    RenderComposeNode(node, selectedNodeId, onSelectNode)
                }
            }
        }
    }
}

@Composable
private fun RenderComposeNode(
    node: ComposeUiNode,
    selectedNodeId: String?,
    onSelectNode: (ComposeUiNode) -> Unit,
) {
    val isSel = node.id == selectedNodeId
    val selBorder =
        if (isSel) Modifier.border(1.5.dp, OmarchyTokens.Cyan)
        else Modifier

    when (node.tag) {
        "Column", "LazyColumn", "Scaffold" -> {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .then(selBorder)
                        .clickable { onSelectNode(node) }
                        .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                node.children.forEach { RenderComposeNode(it, selectedNodeId, onSelectNode) }
            }
        }
        "Row", "LazyRow" -> {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .then(selBorder)
                        .clickable { onSelectNode(node) }
                        .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                node.children.forEach { child ->
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        RenderComposeNode(child, selectedNodeId, onSelectNode)
                    }
                }
            }
        }
        "Surface", "Card", "Box", "AlertDialog" -> {
            Surface(
                shape = OmarchyTokens.WindowShape,
                color = OmarchyTokens.WindowBg,
                border = if (isSel) BorderStroke(1.5.dp, OmarchyTokens.Cyan) else OmarchyTokens.SubtleBorder,
                modifier = Modifier.fillMaxWidth().clickable { onSelectNode(node) },
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (node.children.isEmpty()) {
                        Text(
                            text = "[${node.tag}]",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = OmarchyTokens.TextMuted,
                        )
                    } else {
                        node.children.forEach { RenderComposeNode(it, selectedNodeId, onSelectNode) }
                    }
                }
            }
        }
        "Text" -> {
            Text(
                text = node.label ?: "[Text]",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = OmarchyTokens.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = selBorder.clickable { onSelectNode(node) }.padding(2.dp),
            )
        }
        "Button", "OutlinedButton", "TextButton" -> {
            val txt = node.label ?: node.children.firstOrNull { it.tag == "Text" }?.label ?: node.tag
            Surface(
                onClick = { onSelectNode(node) },
                shape = OmarchyTokens.TagShape,
                color = OmarchyTokens.PanelBg,
                border = BorderStroke(1.dp, if (isSel) OmarchyTokens.Cyan else OmarchyTokens.Blue),
            ) {
                Text(
                    text = txt,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OmarchyTokens.Blue,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        "OutlinedTextField", "TextField" -> {
            OutlinedTextField(
                value = node.label ?: "",
                onValueChange = {},
                readOnly = true,
                label = { Text(node.label ?: node.tag, fontSize = 10.sp) },
                modifier = Modifier.fillMaxWidth().then(selBorder).clickable { onSelectNode(node) },
            )
        }
        "Switch" -> {
            Switch(checked = true, onCheckedChange = { onSelectNode(node) }, modifier = selBorder)
        }
        "Checkbox" -> {
            Checkbox(checked = true, onCheckedChange = { onSelectNode(node) }, modifier = selBorder)
        }
        "LinearProgressIndicator" -> {
            LinearProgressIndicator(progress = { 0.6f }, modifier = Modifier.fillMaxWidth().then(selBorder))
        }
        "HorizontalDivider" -> HorizontalDivider(color = OmarchyTokens.BorderSubtle)
        "Spacer" -> Spacer(modifier = Modifier.height(6.dp))
    }
}
