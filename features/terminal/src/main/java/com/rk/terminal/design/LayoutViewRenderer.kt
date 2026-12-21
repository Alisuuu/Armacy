package com.rk.terminal.design

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import java.io.File
import kotlin.math.roundToInt

/**
 * Renderiza um [LayoutXmlDocument] em Views Android reais.
 *
 * Não usa LayoutInflater porque os recursos do projeto (@string, @color, @drawable) não existem no APK do terminal — em
 * vez disso resolve as referências lendo res/values diretamente do projeto e instancia as Views nativas à mão. View
 * classes desconhecidas (custom views do projeto) caem num placeholder legível em vez de quebrar a prévia.
 */
class LayoutViewRenderer(
    private val context: Context,
    private val projectDir: File,
) {
    private val density = context.resources.displayMetrics.density

    /** Espelhos de resolução de recursos do projeto (lazy). */
    private val projectStrings = HashMap<String, String>()
    private val projectColors = HashMap<String, String>()
    private val projectDimens = HashMap<String, String>()

    /** Caminho do nó -> View correspondente, para seleção no toque. */
    val viewByPath = HashMap<String, View>()

    fun render(document: LayoutXmlDocument): View {
        viewByPath.clear()
        val root =
            buildView(document, document.root, document.root.path)
                ?: placeholderView(document.root.simpleTag).also { viewByPath[document.root.path] = it }
        // A raiz sempre preenche a caixa da prévia.
        root.layoutParams =
            android.widget.FrameLayout.LayoutParams(
                document.root.attr("android:layout_width")?.let { parseLayoutSize(it) }
                    ?: ViewGroup.LayoutParams.MATCH_PARENT,
                document.root.attr("android:layout_height")?.let { parseLayoutSize(it) }
                    ?: ViewGroup.LayoutParams.MATCH_PARENT,
            )
        return root
    }

    private fun buildView(doc: LayoutXmlDocument, node: LayoutNode, path: String): View? {
        val view = createView(node) ?: return null
        viewByPath[path] = view
        applyCommonAttributes(view, node)

        if (view is ViewGroup) {
            for (child in node.children) {
                val childView = buildView(doc, child, child.path) ?: continue
                val childLp = generateLayoutParamsFor(view)
                applyLayoutParams(view, child, childLp)
                childView.layoutParams = childLp
                view.addView(childView)
            }
        }
        return view
    }

    private fun generateLayoutParamsFor(parent: ViewGroup): ViewGroup.MarginLayoutParams =
        when (parent) {
            is LinearLayout ->
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            is FrameLayout ->
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            is ConstraintLayout ->
                ConstraintLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            else ->
                ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
        }

    private fun createView(node: LayoutNode): View? =
        when (node.simpleTag) {
            "view",
            "View" -> View(context)
            "TextView" -> TextView(context)
            "Button" -> android.widget.Button(context)
            "EditText",
            "TextInputEditText" -> EditText(context)
            "ImageView",
            "ImageButton" -> ImageView(context)
            "Space" -> Space(context)
            "LinearLayout" -> LinearLayout(context)
            "FrameLayout" -> FrameLayout(context)
            "ConstraintLayout" -> ConstraintLayout(context)
            "ViewFlipper",
            "ViewSwitcher" -> android.widget.ViewSwitcher(context)
            "ProgressBar" -> android.widget.ProgressBar(context)
            "CheckBox" -> android.widget.CheckBox(context)
            "Switch" -> android.widget.Switch(context)
            "RadioButton" -> android.widget.RadioButton(context)
            else -> placeholderView(node.tag)
        }

    private fun placeholderView(label: String): View {
        val tv =
            TextView(context).apply {
                text = "⚠ $label"
                textSize = 11f
                setTextColor(Color.parseColor("#B00020"))
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                val pad = (6 * density).roundToInt()
                setPadding(pad, pad, pad, pad)
                background =
                    GradientDrawable().apply {
                        setColor(Color.parseColor("#1AB00020"))
                        setStroke((1 * density).roundToInt(), Color.parseColor("#B00020"))
                        cornerRadius = 6 * density
                    }
            }
        return tv
    }

    // ── Atributos comuns ────────────────────────────────────────────────

    private fun applyCommonAttributes(view: View, node: LayoutNode) {
        node.attr("android:id")?.let { raw ->
            // IDs sintéticos estáveis por caminho — só para exibição/seleção.
            view.setTag(R_DUMMY_ID, raw)
        }
        node.attr("android:visibility")?.let {
            view.visibility =
                when (it) {
                    "gone" -> View.GONE
                    "invisible" -> View.INVISIBLE
                    else -> View.VISIBLE
                }
        }
        node.attr("android:alpha")?.toFloatOrNull()?.let { view.alpha = it }
        node.attr("android:rotation")?.toFloatOrNull()?.let { view.rotation = it }
        node.attr("android:elevation")?.let { view.elevation = parseSize(it, 0f) }

        node.attr("android:background")?.let { raw ->
            resolveDrawableValue(raw)?.let {
                view.background =
                    GradientDrawable().apply {
                        setColor(it)
                        cornerRadius = 4 * density
                    }
            }
        }

        val padH = node.attr("android:padding")?.let { parseSize(it, 0f) }
        if (padH != null) {
            val p = padH.roundToInt()
            view.setPadding(p, p, p, p)
        } else {
            val l = node.attr("android:paddingLeft")?.let { parseSize(it, 0f)?.roundToInt() }
            val t = node.attr("android:paddingTop")?.let { parseSize(it, 0f)?.roundToInt() }
            val r = node.attr("android:paddingRight")?.let { parseSize(it, 0f)?.roundToInt() }
            val b = node.attr("android:paddingBottom")?.let { parseSize(it, 0f)?.roundToInt() }
            if (l != null || t != null || r != null || b != null) {
                view.setPadding(
                    l ?: 0,
                    t ?: 0,
                    r ?: 0,
                    b ?: 0,
                )
            }
        }

        if (view is TextView) applyTextViewAttributes(view, node)
        if (view is EditText) applyEditTextAttributes(view, node)
        if (view is ImageView) applyImageViewAttributes(view, node)
        if (view is LinearLayout) {
            node.attr("android:orientation")?.let {
                view.orientation = if (it == "vertical") LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            }
            node.attr("android:gravity")?.let { view.gravity = parseGravity(it) }
            node.attr("android:weightSum")?.toFloatOrNull()?.let { view.weightSum = it }
        }
    }

    private fun applyTextViewAttributes(view: TextView, node: LayoutNode) {
        val rawText = node.attr("android:text") ?: node.attr("tools:text")
        view.text = rawText?.let { resolveStringValue(it) }

        node.attr("android:textSize")?.let {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, parseSize(it, 14f * density))
        }
        node.attr("android:textColor")?.let { raw -> resolveDrawableValue(raw)?.let { view.setTextColor(it) } }
        node.attr("android:textStyle")?.let {
            val style =
                when {
                    it.contains("bold") && it.contains("italic") -> Typeface.BOLD_ITALIC
                    it.contains("bold") -> Typeface.BOLD
                    it.contains("italic") -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
            view.typeface = Typeface.create(Typeface.DEFAULT, style)
        }
        node.attr("android:gravity")?.let { view.gravity = parseGravity(it) }
        node.attr("android:maxLines")?.toIntOrNull()?.let { view.maxLines = it }
        node.attr("android:hint")?.let { view.hint = resolveStringValue(it) }
    }

    private fun applyEditTextAttributes(view: EditText, node: LayoutNode) {
        node.attr("android:inputType")?.let { raw ->
            view.inputType =
                when {
                    raw.contains("number") -> android.text.InputType.TYPE_CLASS_NUMBER
                    raw.contains("phone") -> android.text.InputType.TYPE_CLASS_PHONE
                    raw.contains("textPassword") ->
                        android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    else -> android.text.InputType.TYPE_CLASS_TEXT
                }
        }
        node.attr("android:maxLength")?.toIntOrNull()?.let { max ->
            view.filters = view.filters + android.text.InputFilter.LengthFilter(max)
        }
    }

    private fun applyImageViewAttributes(view: ImageView, node: LayoutNode) {
        node.attr("android:scaleType")?.let { raw ->
            view.scaleType =
                when (raw) {
                    "centerCrop" -> ImageView.ScaleType.CENTER_CROP
                    "centerInside" -> ImageView.ScaleType.CENTER_INSIDE
                    "fitXY" -> ImageView.ScaleType.FIT_XY
                    "fitStart" -> ImageView.ScaleType.FIT_START
                    "fitEnd" -> ImageView.ScaleType.FIT_END
                    "center" -> ImageView.ScaleType.CENTER
                    else -> ImageView.ScaleType.FIT_CENTER
                }
        }
        node.attr("android:src")?.let { raw -> resolveDrawableValue(raw)?.let { view.setColorFilter(it) } }
        node.attr("android:tint")?.let { raw ->
            resolveDrawableValue(raw)?.let { view.imageTintList = android.content.res.ColorStateList.valueOf(it) }
        }
    }

    private fun applyLayoutParams(parent: ViewGroup, node: LayoutNode, lp: ViewGroup.MarginLayoutParams) {
        val width =
            node.attr("android:layout_width")?.let { parseLayoutSize(it) }
                ?: if (parent is LinearLayout && parent.orientation == LinearLayout.VERTICAL) {
                    ViewGroup.LayoutParams.MATCH_PARENT
                } else {
                    ViewGroup.LayoutParams.WRAP_CONTENT
                }
        val height =
            node.attr("android:layout_height")?.let { parseLayoutSize(it) } ?: ViewGroup.LayoutParams.WRAP_CONTENT
        lp.width = width
        lp.height = height

        val margin = node.attr("android:layout_margin")?.let { parseSize(it, 0f)?.roundToInt() }
        if (margin != null) {
            lp.setMargins(margin, margin, margin, margin)
        } else {
            val l =
                node.attr("android:layout_marginLeft")?.let { parseSize(it, 0f)?.roundToInt() }
                    ?: node.attr("android:layout_marginStart")?.let { parseSize(it, 0f)?.roundToInt() }
            val t = node.attr("android:layout_marginTop")?.let { parseSize(it, 0f)?.roundToInt() }
            val r =
                node.attr("android:layout_marginRight")?.let { parseSize(it, 0f)?.roundToInt() }
                    ?: node.attr("android:layout_marginEnd")?.let { parseSize(it, 0f)?.roundToInt() }
            val b = node.attr("android:layout_marginBottom")?.let { parseSize(it, 0f)?.roundToInt() }
            if (l != null || t != null || r != null || b != null) {
                lp.setMargins(l ?: 0, t ?: 0, r ?: 0, b ?: 0)
            }
        }

        if (lp is LinearLayout.LayoutParams) {
            node.attr("android:layout_weight")?.toFloatOrNull()?.let { lp.weight = it }
            node.attr("android:layout_gravity")?.let { lp.gravity = parseGravity(it) }
        }
        if (lp is FrameLayout.LayoutParams) {
            node.attr("android:layout_gravity")?.let { lp.gravity = parseGravity(it) }
        }
    }

    // ── Resolução de valores ────────────────────────────────────────────

    private fun parseLayoutSize(raw: String): Int =
        when (raw) {
            "match_parent",
            "fill_parent" -> ViewGroup.LayoutParams.MATCH_PARENT
            "wrap_content" -> ViewGroup.LayoutParams.WRAP_CONTENT
            else -> parseSize(raw, 0f).roundToInt()
        }

    /** Converte "16dp"/"14sp"/"8px"/"@dimen/x" para pixels. */
    private fun parseSize(raw: String, fallbackPx: Float): Float {
        if (raw.startsWith("@dimen/")) {
            val name = raw.substringAfterLast('/')
            if (projectDimens.isEmpty()) loadProjectDimens()
            projectDimens[name]?.let {
                return parseSize(it, fallbackPx)
            }
            return fallbackPx
        }
        val num =
            raw.removeSuffix("dp").removeSuffix("dip").removeSuffix("sp").removeSuffix("px").toFloatOrNull()
                ?: return fallbackPx
        return when {
            raw.endsWith("dp") || raw.endsWith("dip") -> num * density
            raw.endsWith("sp") -> num * context.resources.displayMetrics.scaledDensity
            raw.endsWith("px") -> num
            else -> num * density
        }
    }

    private fun parseGravity(raw: String): Int {
        var gravity = 0
        for (part in raw.split('|')) {
            gravity =
                gravity or
                    when (part.trim()) {
                        "center" -> Gravity.CENTER
                        "center_horizontal" -> Gravity.CENTER_HORIZONTAL
                        "center_vertical" -> Gravity.CENTER_VERTICAL
                        "left" -> Gravity.LEFT
                        "right" -> Gravity.RIGHT
                        "top" -> Gravity.TOP
                        "bottom" -> Gravity.BOTTOM
                        "start" -> Gravity.START
                        "end" -> Gravity.END
                        else -> 0
                    }
        }
        return gravity
    }

    private fun resolveStringValue(raw: String): String {
        if (raw.startsWith("@string/")) {
            val name = raw.substringAfterLast('/')
            if (projectStrings.isEmpty()) loadProjectValues()
            projectStrings[name]?.let {
                return it
            }
            return name
        }
        return raw
    }

    /** Resolve cor/drawable simples para Int de cor; null se não resolver. */
    private fun resolveDrawableValue(raw: String): Int? {
        if (raw == "@null" || raw == "none") return null
        if (raw.startsWith("#")) {
            return runCatching { Color.parseColor(raw) }.getOrNull()
        }
        if (raw.startsWith("@color/")) {
            val name = raw.substringAfterLast('/')
            if (projectColors.isEmpty()) loadProjectValues()
            projectColors[name]?.let {
                return runCatching { Color.parseColor(it) }.getOrNull()
            }
            return null
        }
        if (raw.startsWith("?attr/") || raw.startsWith("?android:attr/")) return null
        return runCatching { Color.parseColor(raw) }.getOrNull()
    }

    // ── Leitura de res/values do projeto ────────────────────────────────

    private fun loadProjectValues() {
        val resDir = findResDir() ?: return
        for (dir in resDir.listFiles().orEmpty()) {
            if (!dir.isDirectory || !dir.name.startsWith("values")) continue
            for (file in dir.listFiles().orEmpty()) {
                if (file.isFile && file.name.endsWith(".xml")) parseValuesFile(file)
            }
        }
    }

    private fun loadProjectDimens() {
        if (projectStrings.isEmpty()) loadProjectValues()
    }

    private fun parseValuesFile(file: File) {
        runCatching {
            val text = file.readText()
            val doc = LayoutXmlDocument.parse(text)
            for (element in doc.elements) {
                val name = element.attr("name") ?: continue
                when (element.tag) {
                    "string" -> {
                        if (name !in projectStrings) projectStrings[name] = elementText(text, element)
                    }
                    "color" -> {
                        if (name !in projectColors) projectColors[name] = elementText(text, element)
                    }
                    "dimen" -> {
                        if (name !in projectDimens) projectDimens[name] = elementText(text, element)
                    }
                }
            }
        }
    }

    /** Texto cru entre a tag de abertura e o fechamento (para <string>). */
    private fun elementText(text: String, node: LayoutNode): String {
        val start = node.openTagEnd
        val closeTag = "</${node.tag}>"
        val end = text.indexOf(closeTag, start).let { if (it < 0) text.length else it }
        return text.substring(start, end).trim()
    }

    private fun findResDir(): File? {
        val base = projectDir
        for (candidate in listOf(File(base, "app/src/main/res"), File(base, "src/main/res"), File(base, "res"))) {
            if (candidate.isDirectory) return candidate
        }
        // Procura rasa por qualquer <modulo>/src/main/res.
        if (!base.isDirectory) return null
        val children = base.listFiles() ?: return null
        for (child in children) {
            if (!child.isDirectory || child.name == "build" || child.name == ".git" || child.name == ".gradle") continue
            val direct = File(child, "src/main/res")
            if (direct.isDirectory) return direct
            val grandchildren = child.listFiles() ?: continue
            for (grand in grandchildren) {
                if (!grand.isDirectory) continue
                val nested = File(grand, "src/main/res")
                if (nested.isDirectory) return nested
            }
        }
        return null
    }

    private companion object {
        const val R_DUMMY_ID = 0x7f0d0001
    }
}
