package com.rk.terminal.design

import com.rk.resources.getString
/**
 * Modelo leve de um documento XML de layout Android.
 *
 * Diferente de um DOM comum, cada atributo guarda seus offsets no texto original. Isso permite editar um atributo
 * pontualmente (setter do inspetor) e regravar o arquivo preservando formatação, comentários, namespaces e atributos
 * desconhecidos (tools:, app:, etc.) exatamente onde estão.
 */
class LayoutXmlDocument
private constructor(
    val text: String,
    val root: LayoutNode,
) {
    /** Todos os elementos em ordem de pré-ordem (para árvore e busca). */
    val elements: List<LayoutNode> = buildList { root.collect(this) }

    fun nodeAt(path: String?): LayoutNode? {
        if (path == null) return null
        var current: LayoutNode = root
        if (path.isEmpty()) return root
        for (index in path.split('/')) {
            val i = index.toIntOrNull() ?: return null
            current = current.children.getOrNull(i) ?: return null
        }
        return current
    }

    /**
     * Retorna NOVO documento com [attributeName] definido como [value] em [node]. Se [value] for null, o atributo é
     * removido. Fora-de-caso vira no-op.
     */
    fun withAttribute(node: LayoutNode, attributeName: String, value: String?): LayoutXmlDocument {
        val existing = node.attributes.firstOrNull { it.name == attributeName }
        val newText: String
        if (value == null) {
            if (existing == null) return this
            // Remove o atributo incluindo o espaço que o precede.
            var start = existing.fullStart
            while (start > 0 && text[start - 1].isWhitespace()) start--
            newText = text.substring(0, start) + text.substring(existing.fullEnd)
        } else if (existing != null) {
            val escaped = escapeAttribute(value)
            newText = text.substring(0, existing.valueStart) + escaped + text.substring(existing.valueEnd)
        } else {
            // Insere antes do '>' ou '/>' da tag de abertura.
            val insertAt = node.openTagEnd - 1
            val needsSlash = text.getOrNull(insertAt - 1) == '/'
            val anchor = if (needsSlash) insertAt - 1 else insertAt
            val prefix = if (text.getOrNull(anchor - 1)?.isWhitespace() == true) "" else " "
            newText =
                text.substring(0, anchor) + "$prefix$attributeName=\"${escapedValue(value)}\"" + text.substring(anchor)
        }
        return parse(newText)
    }

    fun parentOf(node: LayoutNode): LayoutNode? {
        if (node.path.isEmpty()) return null
        val parentPath = node.path.substringBeforeLast('/', "")
        return nodeAt(parentPath)
    }

    fun deleteNode(node: LayoutNode): LayoutXmlDocument {
        if (node.path.isEmpty()) return this // never delete root
        var start = node.elementStart
        while (start > 0 && (text[start - 1] == ' ' || text[start - 1] == '\t')) start--
        if (start > 0 && text[start - 1] == '\n') start--
        val newText = text.substring(0, start) + text.substring(node.elementEnd)
        return parse(newText)
    }

    fun moveNode(node: LayoutNode, delta: Int): Pair<LayoutXmlDocument, String>? {
        val parent = parentOf(node) ?: return null
        val siblings = parent.children
        val idx = siblings.indexOf(node)
        if (idx < 0) return null
        val targetIdx = idx + delta
        if (targetIdx !in siblings.indices) return null

        val a = if (idx < targetIdx) siblings[idx] else siblings[targetIdx]
        val b = if (idx < targetIdx) siblings[targetIdx] else siblings[idx]
        val sliceA = text.substring(a.elementStart, a.elementEnd)
        val sliceB = text.substring(b.elementStart, b.elementEnd)
        val newText =
            text.substring(0, a.elementStart) +
                sliceB +
                text.substring(a.elementEnd, b.elementStart) +
                sliceA +
                text.substring(b.elementEnd)
        val newDoc = parse(newText)
        val newPath = if (parent.path.isEmpty()) targetIdx.toString() else "${parent.path}/$targetIdx"
        return newDoc to newPath
    }

    fun insertComponent(target: LayoutNode, tag: String): LayoutXmlDocument {
        val snippet = defaultSnippetForTag(tag)
        val isContainer =
            !target.isSelfClosing &&
                target.simpleTag in setOf("LinearLayout", "FrameLayout", "RelativeLayout", "ConstraintLayout", "ScrollView", "CardView")
        val newText =
            if (isContainer) {
                val closeStart = text.lastIndexOf("</", target.elementEnd - 1)
                if (closeStart >= target.openTagEnd) {
                    text.substring(0, closeStart) + "\n    " + snippet + "\n" + text.substring(closeStart)
                } else {
                    text.substring(0, target.elementEnd) + "\n    " + snippet + text.substring(target.elementEnd)
                }
            } else {
                text.substring(0, target.elementEnd) + "\n    " + snippet + text.substring(target.elementEnd)
            }
        return parse(newText)
    }

    private fun defaultSnippetForTag(tag: String): String =
        when (tag) {
            "TextView" ->
                "<TextView\n        android:layout_width=\"wrap_content\"\n        android:layout_height=\"wrap_content\"\n        android:text=\"Text\" />"
            "Button" ->
                "<Button\n        android:layout_width=\"wrap_content\"\n        android:layout_height=\"wrap_content\"\n        android:text=\"Button\" />"
            "EditText" ->
                "<EditText\n        android:layout_width=\"match_parent\"\n        android:layout_height=\"wrap_content\"\n        android:hint=\"Input\" />"
            "ImageView" ->
                "<ImageView\n        android:layout_width=\"48dp\"\n        android:layout_height=\"48dp\" />"
            "Switch" ->
                "<Switch\n        android:layout_width=\"wrap_content\"\n        android:layout_height=\"wrap_content\"\n        android:text=\"Switch\" />"
            "ProgressBar" ->
                "<ProgressBar\n        android:layout_width=\"wrap_content\"\n        android:layout_height=\"wrap_content\" />"
            "LinearLayout" ->
                "<LinearLayout\n        android:layout_width=\"match_parent\"\n        android:layout_height=\"wrap_content\"\n        android:orientation=\"vertical\">\n    </LinearLayout>"
            else ->
                "<$tag\n        android:layout_width=\"wrap_content\"\n        android:layout_height=\"wrap_content\" />"
        }

    companion object {
        fun parse(text: String): LayoutXmlDocument {
            val root = XmlTreeParser.parse(text) ?: throw LayoutXmlException(com.rk.resources.strings.omarchy_design_invalid_root.getString())
            return LayoutXmlDocument(text, root)
        }

        private fun escapeAttribute(value: String): String = escapedValue(value)

        private fun escapedValue(value: String): String =
            buildString(value.length) {
                for (c in value) {
                    when (c) {
                        '&' -> append("&amp;")
                        '<' -> append("&lt;")
                        '>' -> append("&gt;")
                        '"' -> append("&quot;")
                        else -> append(c)
                    }
                }
            }
    }
}

class LayoutXmlException(message: String) : Exception(message)

/** Um atributo com seus offsets no texto original. */
class LayoutAttribute(
    /** Nome completo com prefixo, ex.: "android:text". */
    val name: String,
    val value: String,
    /** Índice do primeiro caractere do valor (após a abertura da aspa). */
    val valueStart: Int,
    /** Índice exclusivo do último caractere do valor (antes do fecho da aspa). */
    val valueEnd: Int,
    /** Início do espaço/atributo precedente, para remoção limpa. */
    val fullStart: Int,
    /** Fim do atributo (após a aspa de fecho). */
    val fullEnd: Int,
)

/** Um elemento do layout. [path] é o índice dos filhos separado por '/'. */
class LayoutNode(
    val tag: String,
    val path: String,
    /** Início da tag de abertura ('<'). */
    val elementStart: Int,
    /** Fim da tag de abertura (índice exclusivo do '>'). */
    val openTagEnd: Int,
    val attributes: List<LayoutAttribute>,
    val children: MutableList<LayoutNode> = mutableListOf(),
    val isSelfClosing: Boolean,
    var elementEnd: Int = openTagEnd,
) {
    val simpleTag: String
        get() = tag.substringAfterLast('.')

    fun attr(name: String): String? = attributes.firstOrNull { it.name == name }?.value

    /** android:id simplificado: "@+id/botao" -> "botao". */
    val idName: String?
        get() = attr("android:id")?.substringAfterLast('/')

    fun collect(into: MutableList<LayoutNode>) {
        into.add(this)
        children.forEach { it.collect(into) }
    }
}

/** Parser incremental por offsets — suficiente para layout XML bem-formado. */
private object XmlTreeParser {
    fun parse(text: String): LayoutNode? {
        var pos = 0
        val n = text.length
        var root: LayoutNode? = null
        val stack = ArrayDeque<LayoutNode>()
        val indexStack = ArrayDeque<Int>()

        while (pos < n) {
            val lt = text.indexOf('<', pos)
            if (lt < 0) break
            if (text.startsWith("<!--", lt)) {
                val end = text.indexOf("-->", lt)
                if (end < 0) return null
                pos = end + 3
                continue
            }
            if (text.startsWith("<?", lt) || text.startsWith("<!", lt)) {
                val end = text.indexOf('>', lt)
                if (end < 0) return null
                pos = end + 1
                continue
            }
            if (text.startsWith("</", lt)) {
                val end = text.indexOf('>', lt)
                if (end < 0) return null
                stack.removeLastOrNull()?.let { closed -> closed.elementEnd = end + 1 }
                indexStack.removeLastOrNull()
                pos = end + 1
                continue
            }

            // Tag de abertura.
            var i = lt + 1
            val nameStart = i
            while (i < n && !text[i].isWhitespace() && text[i] != '>' && text[i] != '/') i++
            if (i == nameStart) return null
            val tag = text.substring(nameStart, i)

            val attributes = mutableListOf<LayoutAttribute>()
            var selfClosing = false
            var openTagEnd = -1
            var tagDone = false

            while (i < n && !tagDone) {
                while (i < n && text[i].isWhitespace()) i++
                if (i >= n) return null
                when {
                    text[i] == '>' -> {
                        openTagEnd = i + 1
                        i++
                        tagDone = true
                    }
                    text[i] == '/' && i + 1 < n && text[i + 1] == '>' -> {
                        selfClosing = true
                        openTagEnd = i + 2
                        i += 2
                        tagDone = true
                    }
                    else -> {
                        val attrFullStart = i
                        val attrNameStart = i
                        while (
                            i < n && text[i] != '=' && !text[i].isWhitespace() && text[i] != '>' && text[i] != '/'
                        ) i++
                        if (i == attrNameStart) return null
                        val attrName = text.substring(attrNameStart, i)
                        while (i < n && text[i].isWhitespace()) i++
                        if (i >= n) return null
                        if (text[i] != '=') {
                            // Atributo sem valor (ex.: "checked") — o loop
                            // trata '>' ou '/' na próxima passagem.
                            continue
                        }
                        i++
                        while (i < n && text[i].isWhitespace()) i++
                        if (i >= n || (text[i] != '"' && text[i] != '\'')) return null
                        val quote = text[i]
                        val valueStart = i + 1
                        val valueEnd = text.indexOf(quote, valueStart).let { if (it < 0) return null else it }
                        attributes.add(
                            LayoutAttribute(
                                name = attrName,
                                value = text.substring(valueStart, valueEnd),
                                valueStart = valueStart,
                                valueEnd = valueEnd,
                                fullStart = attrFullStart,
                                fullEnd = valueEnd + 1,
                            )
                        )
                        i = valueEnd + 1
                    }
                }
            }
            if (openTagEnd < 0) return null

            val parent = stack.lastOrNull()
            val path =
                if (parent == null) {
                    ""
                } else {
                    val idx = indexStack.last()
                    if (parent.path.isEmpty()) idx.toString() else "${parent.path}/$idx"
                }
            val node = LayoutNode(tag, path, lt, openTagEnd, attributes, isSelfClosing = selfClosing, elementEnd = openTagEnd)
            if (parent == null) {
                if (root != null) return null // múltiplos elementos raiz
                root = node
            } else {
                parent.children.add(node)
                indexStack[indexStack.lastIndex] = indexStack.last() + 1
            }

            if (!selfClosing) {
                stack.addLast(node)
                indexStack.addLast(0)
            }
            pos = openTagEnd
        }

        return root
    }
}
