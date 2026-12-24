package com.example.frogreader.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.InlineMathNode
import com.example.frogreader.data.model.InlineMathStyle
import com.example.frogreader.data.model.RubySpan
import com.example.frogreader.data.model.completeMathInlineMarks
import java.lang.ref.WeakReference
import java.util.LinkedHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

internal data class MathGlyphMetrics(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val layout: TextLayoutResult? = null,
)

internal data class NativeMathGlyph(
    val layout: TextLayoutResult?,
    val topLeft: Offset,
    val scaleY: Float = 1f,
    val scaleX: Float = 1f,
    val color: Color = Color.Unspecified,
)

internal data class NativeMathRule(
    val start: Offset,
    val end: Offset,
    val width: Float,
    val color: Color = Color.Unspecified,
    val controls: Pair<Offset, Offset>? = null,
) {
    fun shifted(by: Offset): NativeMathRule = copy(
        start = start + by,
        end = end + by,
        controls = controls?.let { (first, second) -> first + by to second + by },
    )
}

/** Immutable glyph positions/rules shared between Compose measurement and Canvas. */
internal class NativeMathLayout(
    val widthPx: Float,
    val heightPx: Float,
    val glyphs: List<NativeMathGlyph>,
    val rules: List<NativeMathRule>,
    val scale: Float = 1f,
    val formulaOffset: Offset = Offset.Zero,
    val equationTag: NativeMathGlyph? = null,
) {
    fun fitted(maxWidthPx: Int?): NativeMathLayout {
        if (maxWidthPx == null || maxWidthPx <= 0 || widthPx <= maxWidthPx) return this
        val ratio = maxWidthPx / widthPx
        return NativeMathLayout(widthPx * ratio, heightPx * ratio, glyphs, rules, scale * ratio)
    }

    fun inDisplayColumn(maxWidthPx: Int?, tag: MathGlyphMetrics?, em: Float): NativeMathLayout {
        val tagWidth = tag?.width ?: 0f
        val tagGutter = if (tag == null) 0f else tagWidth + em * 0.65f
        val column = maxWidthPx?.coerceAtLeast(1)?.toFloat() ?: ceil(widthPx + 2f * tagGutter)
        val sameLineRoom = column - 2f * tagGutter
        val tagBelow = tag != null && sameLineRoom < min(widthPx, column) * 0.75f
        val formula = fitted((if (tagBelow) column else sameLineRoom).toInt().coerceAtLeast(1))
        val tagScale = (column / tagWidth).coerceAtMost(1f)
        val tagHeight = tag?.let { (it.ascent + it.descent) * tagScale } ?: 0f
        val firstLineHeight = if (tagBelow) formula.heightPx else max(formula.heightPx, tagHeight)
        val tagTop = if (tagBelow) firstLineHeight + em * 0.18f else (firstLineHeight - tagHeight) / 2f
        val tagGlyph = tag?.let {
            NativeMathGlyph(it.layout, Offset(column - tagWidth * tagScale, tagTop), tagScale, tagScale)
        }
        return NativeMathLayout(
            column,
            ceil(if (tagBelow) tagTop + tagHeight else firstLineHeight),
            formula.glyphs,
            formula.rules,
            formula.scale,
            Offset((column - formula.widthPx) / 2f, (firstLineHeight - formula.heightPx) / 2f),
            tagGlyph,
        )
    }
}

internal class MathInlinePlacement(
    val start: Int,
    val end: Int,
    val id: String,
    val placeholder: Placeholder,
    val layout: NativeMathLayout,
    val displayParagraph: Boolean,
    private val color: Color,
    private val description: String,
) {
    @Composable
    fun Content() {
        val background = LocalReaderColors.current?.background
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
            drawInlineMath(layout, color = color, background = background)
        }
    }
}

/** The primitive typesetter also accepts synthetic metrics for platform-free geometry tests. */
internal class NativeMathTypesetter(
    private val density: Density,
    private val baseStyle: TextStyle,
    private val measure: (String, TextStyle) -> MathGlyphMetrics,
) {
    private data class Box(
        val width: Float,
        val ascent: Float,
        val descent: Float,
        val glyphs: List<NativeMathGlyph> = emptyList(),
        val rules: List<NativeMathRule> = emptyList(),
    ) {
        fun shifted(x: Float, baseline: Float): Box {
            val offset = Offset(x, baseline)
            return copy(
                glyphs = glyphs.map { it.copy(topLeft = it.topLeft + offset) },
                rules = rules.map { it.shifted(offset) },
            )
        }
    }

    fun layout(root: InlineMathNode, display: Boolean = false): NativeMathLayout? {
        val rootEm = with(density) { baseStyle.fontSize.toPx() }
        val displayStyle = if (display) resized(baseStyle, 1.12f) else baseStyle
        val box = visit(root, displayStyle, display)
        if (!rootEm.isFinite() || rootEm <= 0f || !box.width.isFinite() ||
            box.width <= 0f || box.width > rootEm * 512f ||
            box.ascent + box.descent > rootEm * 32f) return null
        // TextCenter aligns the formula's mathematical axis with the ordinary
        // text's center, keeping denominators below the surrounding baseline.
        val axis = -rootEm * 0.25f
        val half = max(box.ascent + axis, box.descent - axis).coerceAtLeast(rootEm * 0.45f)
        val top = axis - half
        val height = ceil(half * 2f).coerceAtLeast(1f)
        val shifted = box.shifted(0f, -top)
        return NativeMathLayout(ceil(box.width), height, shifted.glyphs, shifted.rules)
    }

    private fun visit(node: InlineMathNode, inherited: TextStyle, display: Boolean = false): Box {
        val resolved = styled(inherited, node.style)
        val style = if (display && node.kind == "token" && node.text in LARGE_OPERATORS) {
            resized(resolved, 1.22f)
        } else resolved
        val em = with(density) { style.fontSize.toPx() }
        return when (node.kind) {
            "token" -> {
                val glyph = measure(node.text, style)
                val left = node.leftSpaceEm * em
                Box(glyph.width + left + node.rightSpaceEm * em, glyph.ascent, glyph.descent,
                    listOf(NativeMathGlyph(glyph.layout, Offset(left, -glyph.ascent), color = style.color)))
            }
            "row", "td" -> row(node.children.map { visit(it, style, display) }, node.children)
            "frac" -> fraction(node, style, em, display)
            "sqrt", "root" -> radical(node, style, em, display)
            "sup", "sub", "subsup" -> scripts(node, style, em, display)
            "table" -> table(node, style, em, display)
            "under", "over", "underover" -> limits(node, style, em, display)
            "enclose" -> enclose(node, style, em, display)
            else -> error("Validated MathML node required")
        }
    }

    private fun row(children: List<Box>, nodes: List<InlineMathNode> = emptyList()): Box {
        val naturalAscent = children.maxOfOrNull { it.ascent } ?: 0f
        val naturalDescent = children.maxOfOrNull { it.descent } ?: 0f
        var x = 0f
        val glyphs = ArrayList<NativeMathGlyph>()
        val rules = ArrayList<NativeMathRule>()
        for ((index, original) in children.withIndex()) {
            val child = if (nodes.getOrNull(index)?.stretchy == true &&
                original.glyphs.size == 1 && original.rules.isEmpty() &&
                naturalAscent + naturalDescent > original.ascent + original.descent + 1f) {
                val ratio = ((naturalAscent + naturalDescent) / (original.ascent + original.descent))
                    .coerceIn(1f, 8f)
                val center = (naturalDescent - naturalAscent) / 2f
                val shift = center - (original.descent - original.ascent) * ratio / 2f
                original.copy(ascent = naturalAscent, descent = naturalDescent,
                    glyphs = original.glyphs.map { glyph -> glyph.copy(
                        topLeft = Offset(glyph.topLeft.x, glyph.topLeft.y * ratio + shift),
                        scaleY = glyph.scaleY * ratio,
                    ) })
            } else original
            val shifted = child.shifted(x, 0f)
            glyphs.addAll(shifted.glyphs)
            rules.addAll(shifted.rules)
            x += child.width
        }
        return Box(x, naturalAscent, naturalDescent, glyphs, rules)
    }

    private fun fraction(node: InlineMathNode, style: TextStyle, em: Float, display: Boolean): Box {
        val smaller = if (display) style else resized(style, 0.85f)
        val numerator = visit(node.children[0], smaller)
        val denominator = visit(node.children[1], smaller)
        val width = max(numerator.width, denominator.width) + em * 0.24f
        val axis = -em * 0.25f
        val gap = em * 0.13f
        val numeratorBaseline = axis - gap - numerator.descent
        val denominatorBaseline = axis + gap + denominator.ascent
        val upper = numerator.shifted((width - numerator.width) / 2f, numeratorBaseline)
        val lower = denominator.shifted((width - denominator.width) / 2f, denominatorBaseline)
        return Box(width, numerator.ascent - numeratorBaseline, denominator.descent + denominatorBaseline,
            upper.glyphs + lower.glyphs,
            upper.rules + lower.rules + NativeMathRule(Offset(0f, axis), Offset(width, axis), ruleWidth(em), style.color))
    }

    private fun radical(node: InlineMathNode, style: TextStyle, em: Float, display: Boolean): Box {
        val radicand = if (node.kind == "sqrt") row(node.children.map { visit(it, style, display) }, node.children)
            else visit(node.children[0], style, display)
        val index = if (node.kind == "root") visit(node.children[1], resized(style, 0.55f)) else null
        val inset = index?.width?.times(0.8f) ?: 0f
        val rootWidth = em * 0.62f
        val top = -radicand.ascent - em * 0.12f
        val content = radicand.shifted(inset + rootWidth, 0f)
        val width = inset + rootWidth + radicand.width + em * 0.08f
        val bottom = max(radicand.descent, em * 0.13f)
        val points = listOf(
            Offset(inset + em * 0.02f, -em * 0.12f),
            Offset(inset + em * 0.16f, -em * 0.18f),
            Offset(inset + em * 0.29f, bottom),
            Offset(inset + rootWidth, top),
            Offset(width, top),
        )
        val rootRules = points.zipWithNext { start, end -> NativeMathRule(start, end, ruleWidth(em), style.color) }
        val placedIndex = index?.shifted(0f, top + index.ascent * 0.70f)
        return Box(width, max(-top + em * 0.04f,
            placedIndex?.let { index.ascent - (top + index.ascent * 0.70f) } ?: 0f), bottom,
            content.glyphs + placedIndex?.glyphs.orEmpty(), content.rules + placedIndex?.rules.orEmpty() + rootRules)
    }

    private fun scripts(node: InlineMathNode, style: TextStyle, em: Float, display: Boolean): Box {
        val base = visit(node.children[0], style, display)
        val scriptStyle = resized(style, 0.70f)
        val sub = if (node.kind != "sup") visit(node.children[1], scriptStyle) else null
        val sup = if (node.kind == "sup") visit(node.children[1], scriptStyle)
            else if (node.kind == "subsup") visit(node.children[2], scriptStyle) else null
        var superBaseline = sup?.let { minOf(-em * 0.55f, -base.ascent + it.ascent * 0.25f) } ?: 0f
        var subBaseline = sub?.let { max(em * 0.25f, base.descent + it.ascent * 0.65f) } ?: 0f
        if (sup != null && sub != null) {
            val missingGap = em * 0.15f - (subBaseline - sub.ascent - superBaseline - sup.descent)
            if (missingGap > 0f) { superBaseline -= missingGap / 2f; subBaseline += missingGap / 2f }
        }
        val x = base.width + em * 0.04f
        val upper = sup?.shifted(x, superBaseline)
        val lower = sub?.shifted(x, subBaseline)
        return Box(x + max(sup?.width ?: 0f, sub?.width ?: 0f),
            max(base.ascent, sup?.let { it.ascent - superBaseline } ?: 0f),
            max(base.descent, sub?.let { it.descent + subBaseline } ?: 0f),
            base.glyphs + upper?.glyphs.orEmpty() + lower?.glyphs.orEmpty(),
            base.rules + upper?.rules.orEmpty() + lower?.rules.orEmpty())
    }

    private fun table(node: InlineMathNode, style: TextStyle, em: Float, display: Boolean): Box {
        val rows = node.children.map { row ->
            val rowStyle = styled(style, row.style)
            row.children.map { cell -> visit(cell, rowStyle, display) }
        }
        val widths = FloatArray(rows.maxOf { it.size })
        rows.forEach { row -> row.forEachIndexed { index, cell -> widths[index] = max(widths[index], cell.width) } }
        val columnGap = em * 0.65f
        val rowGap = em * 0.27f
        val ascents = rows.map { row -> max(row.maxOf { it.ascent }, em * 0.72f) }
        val descents = rows.map { row -> max(row.maxOf { it.descent }, em * 0.22f) }
        val height = ascents.sum() + descents.sum() + rowGap * (rows.size - 1)
        val axis = -em * 0.25f
        var top = axis - height / 2f
        val glyphs = ArrayList<NativeMathGlyph>()
        val rules = ArrayList<NativeMathRule>()
        for ((rowIndex, row) in rows.withIndex()) {
            var left = 0f
            val baseline = top + ascents[rowIndex]
            for ((column, cell) in row.withIndex()) {
                val remaining = widths[column] - cell.width
                val inset = when (node.children[rowIndex].children[column].align ?: node.align) {
                    "left" -> 0f
                    "right" -> remaining
                    else -> remaining / 2f
                }
                val placed = cell.shifted(left + inset, baseline)
                glyphs.addAll(placed.glyphs)
                rules.addAll(placed.rules)
                left += widths[column] + columnGap
            }
            top = baseline + descents[rowIndex] + rowGap
        }
        return Box(widths.sum() + columnGap * (widths.size - 1), height / 2f - axis, height / 2f + axis, glyphs, rules)
    }

    private fun limits(node: InlineMathNode, style: TextStyle, em: Float, display: Boolean): Box {
        val base = visit(node.children[0], style, display)
        val scriptStyle = resized(style, 0.70f)
        val under = node.children[1].takeUnless { node.kind == "over" }
        val over = when (node.kind) {
            "over" -> node.children[1]
            "underover" -> node.children[2]
            else -> null
        }
        val lower = under?.let { limit(it, scriptStyle, base.width, em) }
        val upper = over?.let { limit(it, scriptStyle, base.width, em) }
        val gap = em * 0.12f
        val width = maxOf(base.width, lower?.width ?: 0f, upper?.width ?: 0f)
        val lowerBaseline = lower?.let { base.descent + gap + it.ascent } ?: 0f
        val upperBaseline = upper?.let { -base.ascent - gap - it.descent } ?: 0f
        val placedBase = base.shifted((width - base.width) / 2f, 0f)
        val placedLower = lower?.shifted((width - lower.width) / 2f, lowerBaseline)
        val placedUpper = upper?.shifted((width - upper.width) / 2f, upperBaseline)
        return Box(
            width,
            upper?.let { it.ascent - upperBaseline } ?: base.ascent,
            lower?.let { it.descent + lowerBaseline } ?: base.descent,
            placedBase.glyphs + placedLower?.glyphs.orEmpty() + placedUpper?.glyphs.orEmpty(),
            placedBase.rules + placedLower?.rules.orEmpty() + placedUpper?.rules.orEmpty(),
        )
    }

    private fun limit(node: InlineMathNode, style: TextStyle, baseWidth: Float, em: Float): Box {
        if (node.kind == "token" && node.text in BRACES) {
            return horizontalBrace(baseWidth, em, styled(style, node.style).color, opensDown = node.text in UPPER_BRACES)
        }
        val box = visit(node, style)
        if (!node.stretchy || box.glyphs.size != 1 || box.rules.isNotEmpty() || box.width <= 0f ||
            baseWidth <= box.width) return box
        val ratio = baseWidth / box.width
        val glyph = box.glyphs.single()
        return box.copy(width = baseWidth, glyphs = listOf(glyph.copy(
            topLeft = Offset(glyph.topLeft.x * ratio, glyph.topLeft.y),
            scaleX = glyph.scaleX * ratio,
        )))
    }

    /** Draws the brace with a constant stroke even under a long expression. */
    private fun horizontalBrace(baseWidth: Float, em: Float, color: Color, opensDown: Boolean): Box {
        val width = max(baseWidth, em * 0.65f)
        val stroke = ruleWidth(em)
        val height = em * 0.26f
        val shoulder = min(em * 0.25f, width / 5f)
        val middle = width / 2f
        fun point(x: Float, y: Float) = Offset(x, (if (opensDown) 1f - y else y) * height - height * 0.5f)
        fun curve(start: Offset, first: Offset, second: Offset, end: Offset) =
            NativeMathRule(start, end, stroke, color, first to second)
        val leftShoulder = point(shoulder, 0.5f)
        val rightShoulder = point(width - shoulder, 0.5f)
        val tip = point(middle, 1f)
        val rules = listOf(
            curve(point(stroke / 2f, 0f), point(shoulder * 0.35f, 0.5f), point(shoulder * 0.6f, 0.5f), leftShoulder),
            curve(leftShoulder, point(middle - shoulder * 0.75f, 0.5f), point(middle - shoulder * 0.45f, 0.5f), tip),
            curve(tip, point(middle + shoulder * 0.45f, 0.5f), point(middle + shoulder * 0.75f, 0.5f), rightShoulder),
            curve(rightShoulder, point(width - shoulder * 0.6f, 0.5f), point(width - shoulder * 0.35f, 0.5f),
                point(width - stroke / 2f, 0f)),
        )
        return Box(width, (height + stroke) / 2f, (height + stroke) / 2f, rules = rules)
    }

    private fun enclose(node: InlineMathNode, style: TextStyle, em: Float, display: Boolean): Box {
        val content = row(node.children.map { visit(it, style, display) }, node.children)
        if (node.notation != "box") return content
        val stroke = ruleWidth(em)
        val padding = em * 0.16f + stroke
        val width = content.width + 2f * padding
        val ascent = content.ascent + padding
        val descent = content.descent + padding
        val left = stroke / 2f
        val right = width - left
        val top = -ascent + left
        val bottom = descent - left
        val outline = listOf(Offset(left, top), Offset(right, top), Offset(right, bottom), Offset(left, bottom), Offset(left, top))
        val placed = content.shifted(padding, 0f)
        return Box(width, ascent, descent, placed.glyphs, placed.rules + outline.zipWithNext { start, end ->
            NativeMathRule(start, end, stroke, style.color)
        })
    }

    private fun resized(style: TextStyle, factor: Float): TextStyle =
        style.copy(fontSize = boundedSize(style.fontSize.value * factor).sp)

    private fun styled(inherited: TextStyle, style: InlineMathStyle): TextStyle {
        val family = when (style.fontFamily) {
            "serif" -> FontFamily.Serif
            "sans-serif" -> FontFamily.SansSerif
            "monospace" -> FontFamily.Monospace
            "cursive" -> FontFamily.Cursive
            else -> inherited.fontFamily
        }
        val decorations = listOfNotNull(TextDecoration.Underline.takeIf { style.underline },
            TextDecoration.LineThrough.takeIf { style.strike })
        return inherited.copy(
            fontSize = boundedSize(inherited.fontSize.value * style.fontSizeEm).sp,
            fontStyle = style.italic?.let { if (it) FontStyle.Italic else FontStyle.Normal } ?: inherited.fontStyle,
            fontWeight = style.weight?.let(::FontWeight) ?: inherited.fontWeight,
            fontFamily = family,
            color = style.colorArgb?.let(::Color) ?: inherited.color,
            textDecoration = decorations.takeIf { it.isNotEmpty() }?.let(TextDecoration::combine) ?: inherited.textDecoration,
            fontFeatureSettings = style.fontFeatures ?: inherited.fontFeatureSettings,
            localeList = style.language?.let(::LocaleList) ?: inherited.localeList,
        )
    }

    private fun ruleWidth(em: Float): Float = max(em * 0.045f, density.density * 0.6f)
    private fun boundedSize(sizeSp: Float): Float =
        sizeSp.coerceIn(baseStyle.fontSize.value * 0.05f, baseStyle.fontSize.value * 8f)

    private companion object {
        val UPPER_BRACES = setOf("⏞", "︷")
        val BRACES = UPPER_BRACES + setOf("⏟", "︸")
        val LARGE_OPERATORS = setOf("∑", "∏", "∐", "∫", "∬", "∭", "∮", "⋂", "⋃", "⋀", "⋁", "⨁", "⨂", "⨆")
    }
}

/** Drawing consumes the exact glyph positions used to produce the placeholder. */
internal fun DrawScope.drawInlineMath(
    layout: NativeMathLayout,
    topLeft: Offset = Offset.Zero,
    color: Color = Color.Unspecified,
    background: Color? = null,
) {
    val ink = color.takeUnless { it == Color.Unspecified } ?: Color.Black
    val readable = mutableMapOf<Color, Color>()
    fun resolveColor(candidate: Color): Color = when {
        candidate == Color.Unspecified || candidate == color -> ink
        background == null -> candidate
        else -> readable.getOrPut(candidate) { readableReaderForeground(candidate, background) }
    }
    withTransform({ translate(topLeft.x, topLeft.y) }) {
        withTransform({
            translate(layout.formulaOffset.x, layout.formulaOffset.y)
            scale(layout.scale, layout.scale, Offset.Zero)
        }) {
            for (glyph in layout.glyphs) drawMathGlyph(glyph, resolveColor(glyph.color))
            for (rule in layout.rules) {
                val ruleInk = resolveColor(rule.color)
                val controls = rule.controls
                if (controls == null) {
                    drawLine(ruleInk, rule.start, rule.end, strokeWidth = rule.width)
                } else {
                    val (first, second) = controls
                    val path = Path().apply {
                        moveTo(rule.start.x, rule.start.y)
                        cubicTo(first.x, first.y, second.x, second.y, rule.end.x, rule.end.y)
                    }
                    drawPath(path, ruleInk, style = Stroke(rule.width, cap = StrokeCap.Round))
                }
            }
        }
        layout.equationTag?.let { drawMathGlyph(it, ink) }
    }
}

private fun DrawScope.drawMathGlyph(glyph: NativeMathGlyph, color: Color) {
    val measured = glyph.layout ?: return
    withTransform({
        translate(glyph.topLeft.x, glyph.topLeft.y)
        scale(glyph.scaleX, glyph.scaleY, Offset.Zero)
    }) {
        drawText(measured, color = color, topLeft = Offset.Zero)
    }
}

internal fun mathInlinePlacements(
    text: AnnotatedString,
    style: TextStyle,
    measurer: TextMeasurer,
    density: Density,
    maxWidthPx: Int? = null,
): List<MathInlinePlacement> {
    val marks = completeMathInlineMarks(text)
    if (marks.isEmpty()) return emptyList()
    fun measureToken(token: String, tokenStyle: TextStyle): MathGlyphMetrics {
        val typography = readerTypographyPlan(AnnotatedString(token), tokenStyle, density, true)
        val measured = measurer.measure(typography.text, typography.style, softWrap = false, maxLines = 1)
        return MathGlyphMetrics(measured.size.width.toFloat(), measured.firstBaseline,
            measured.size.height - measured.firstBaseline, measured)
    }
    return marks.mapNotNull { mark ->
        val inherited = inheritedMathStyle(text, mark.start, mark.end, style, mark.math.wholeStyles)
        val key = MathLayoutKey(mark.payload, inherited, density.density, density.fontScale,
            WeakMeasurerKey(measurer))
        val tag = mark.math.tag?.let { "($it)" }
        val measuredNative = synchronized(mathLayouts) {
            mathLayouts[key] ?: NativeMathTypesetter(density, inherited, ::measureToken)
                .layout(mark.math.root, mark.math.display)?.let { layout ->
                    val tagMetrics = tag?.let { measureToken(it, inherited.copy(fontStyle = FontStyle.Normal)) }
                    MeasuredEquation(layout, tagMetrics).also { mathLayouts[key] = it }
                }
        } ?: return@mapNotNull null
        val displayParagraph = mark.math.display && mark.start == 0 && mark.end == text.length
        val native = if (displayParagraph) {
            measuredNative.formula.inDisplayColumn(maxWidthPx, measuredNative.tag, with(density) { inherited.fontSize.toPx() })
        } else {
            val punctuationEnd = mathInlineTrailingPunctuationEnd(text.text, mark.end)
            val punctuationWidthPx = if (maxWidthPx != null && punctuationEnd > mark.end) {
                val punctuation = text.subSequence(mark.end, punctuationEnd)
                // Use the surrounding glyph styles without the paragraph's indentation.
                val typography = readerTypographyPlan(punctuation, style.copy(textIndent = TextIndent.None), density, true)
                measurer.measure(typography.text, typography.style, softWrap = false, maxLines = 1).size.width
            } else 0
            measuredNative.formula.fitted(mathInlineAvailableWidthPx(maxWidthPx,
                mark.start, style, density, punctuationWidthPx))
        }
        val description = mark.math.description.ifBlank { mark.math.fallback }
        MathInlinePlacement(mark.start, mark.end, mark.id,
            with(density) { Placeholder(native.widthPx.toSp(), native.heightPx.toSp(), PlaceholderVerticalAlign.TextCenter) },
            native, displayParagraph, inherited.color, if (displayParagraph && tag != null) "$description $tag" else description)
    }
}

/** Closing marks share the formula's line; words and whitespace keep their ordinary layout. */
internal fun mathInlineTrailingPunctuationEnd(text: CharSequence, sourceEnd: Int): Int {
    val start = sourceEnd.coerceIn(0, text.length)
    var end = start
    val limit = minOf(text.length, start + 8)
    while (end < limit && text[end] in ".,;:!?)]}»”’…\"") end++
    return end
}

/** A leading formula shares the first-line indent and leaves room for closing punctuation. */
internal fun mathInlineAvailableWidthPx(
    columnWidthPx: Int?,
    sourceStart: Int,
    style: TextStyle,
    density: Density,
    trailingPunctuationWidthPx: Int = 0,
): Int? {
    if (columnWidthPx == null) return null
    val first = if (sourceStart == 0) style.textIndent?.firstLine ?: TextUnit.Unspecified
        else TextUnit.Unspecified
    val indent = when (first.type) {
        TextUnitType.Sp -> with(density) { first.toPx() }
        TextUnitType.Em -> with(density) {
            (style.fontSize.takeUnless { it == TextUnit.Unspecified } ?: 16.sp).toPx() * first.value
        }
        else -> 0f
    }.takeIf { it.isFinite() && it > 0f } ?: 0f
    return (columnWidthPx - ceil(indent).toInt() - trailingPunctuationWidthPx.coerceAtLeast(0))
        .coerceAtLeast(1)
}

/** Pure style resolution keeps appended reader/theme spans while applying MathML spans once. */
internal fun inheritedMathStyle(
    text: AnnotatedString,
    start: Int,
    end: Int,
    style: TextStyle,
    ownedStyles: List<RubySpan>,
): TextStyle {
    val mathStyles = ownedStyles.toMutableList()
    var inherited = style.copy(fontSize = style.fontSize.takeUnless { it == TextUnit.Unspecified } ?: 16.sp)
    for (span in text.spanStyles) {
        if (span.start > start || span.end < end) continue
        if (span.start == start && span.end == end) {
            val owned = mathStyles.indexOf(RubySpan.from(span.item, 0, 0))
            if (owned >= 0) { mathStyles.removeAt(owned); continue }
        }
        val resolved = if (span.item.fontSize.type == TextUnitType.Em) {
            span.item.copy(fontSize = (inherited.fontSize.value * span.item.fontSize.value).sp)
        } else span.item
        inherited = inherited.merge(resolved)
    }
    return inherited.copy(textAlign = TextAlign.Left, textIndent = TextIndent.None,
        lineHeight = TextUnit.Unspecified, lineHeightStyle = null, baselineShift = BaselineShift.None)
}

internal fun mathInlineContent(
    text: AnnotatedString,
    style: TextStyle,
    measurer: TextMeasurer,
    density: Density,
    maxWidthPx: Int? = null,
): Map<String, InlineTextContent> = mathInlinePlacements(text, style, measurer, density, maxWidthPx)
    .associate { placement -> placement.id to InlineTextContent(placement.placeholder) { placement.Content() } }

private data class MathLayoutKey(val payload: String, val style: TextStyle,
    val density: Float, val fontScale: Float, val measurer: WeakMeasurerKey)

private data class MeasuredEquation(val formula: NativeMathLayout, val tag: MathGlyphMetrics?)

private class WeakMeasurerKey(measurer: TextMeasurer) {
    private val reference = WeakReference(measurer)
    private val identity = System.identityHashCode(measurer)
    override fun hashCode(): Int = identity
    override fun equals(other: Any?): Boolean = other is WeakMeasurerKey &&
        identity == other.identity && reference.get()?.let { it === other.reference.get() } == true
}

private val mathLayouts = object : LinkedHashMap<MathLayoutKey, MeasuredEquation>(128, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MathLayoutKey, MeasuredEquation>?): Boolean = size > 128
}
