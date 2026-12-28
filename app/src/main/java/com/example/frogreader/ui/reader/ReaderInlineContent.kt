package com.example.frogreader.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.example.frogreader.data.model.INLINE_IMAGE_TAG
import com.example.frogreader.data.model.INLINE_MATH_TAG
import com.example.frogreader.data.model.INLINE_RUBY_TAG
import com.example.frogreader.data.model.INLINE_TEXT_BOX_TAG
import com.example.frogreader.data.model.MARKDOWN_KBD_TAG
import com.example.frogreader.data.model.MARKDOWN_METER_TAG
import com.example.frogreader.data.model.MARKDOWN_TASK_TAG
import com.example.frogreader.data.model.completeMathInlineMarks
import com.example.frogreader.data.model.decodeInlineTextBoxSpec

/**
 * Ambient [ReaderColors] provided by [ReaderScreen] so every [ReaderText]
 * (paragraphs, headings, table cells, side boxes, note sheets) can resolve
 * theme-dynamic Markdown inline colors, pills, task glyphs, and meters without
 * threading colors through unrelated layout signatures.
 */
internal val LocalReaderColors = compositionLocalOf<ReaderColors?> { null }

internal enum class MarkdownTaskState {
    UNCHECKED,
    CHECKED,
    CANCELLED,
    QUESTION,
    IN_PROGRESS,
    IMPORTANT,
    OTHER,
}

internal fun parseMarkdownTaskState(marker: String?): MarkdownTaskState = when (marker?.trim()) {
    null, "" -> MarkdownTaskState.UNCHECKED
    "x", "X" -> MarkdownTaskState.CHECKED
    "-" -> MarkdownTaskState.CANCELLED
    "?" -> MarkdownTaskState.QUESTION
    "/" -> MarkdownTaskState.IN_PROGRESS
    "!" -> MarkdownTaskState.IMPORTANT
    else -> MarkdownTaskState.OTHER
}

/**
 * Parses a [MARKDOWN_METER_TAG] payload (`"0.65"`, `"65%"`, or `"value/max"`)
 * into a clamped `0f..1f` ratio.
 */
internal fun parseMarkdownMeterRatio(raw: String?): Float {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return 0f
    val slashIndex = trimmed.indexOf('/')
    if (slashIndex > 0 && slashIndex < trimmed.lastIndex) {
        val numerator = trimmed.substring(0, slashIndex).trim().toFloatOrNull()
        val denominator = trimmed.substring(slashIndex + 1).trim().toFloatOrNull()
        if (numerator != null && denominator != null && numerator.isFinite() && denominator.isFinite() && denominator > 0f) {
            return (numerator / denominator).coerceIn(0f, 1f)
        }
        return 0f
    }
    if (trimmed.endsWith('%')) {
        val percent = trimmed.dropLast(1).trim().toFloatOrNull()
        if (percent != null && percent.isFinite()) {
            return (percent / 100f).coerceIn(0f, 1f)
        }
        return 0f
    }
    val ratio = trimmed.toFloatOrNull()
    return if (ratio != null && ratio.isFinite()) ratio.coerceIn(0f, 1f) else 0f
}

private data class ReaderInlineEntry(
    val start: Int,
    val end: Int,
    val id: String,
    val content: InlineTextContent,
    val displayMath: Boolean = false,
)

private val readerInlineAnnotationTag = AnnotatedString.Builder().apply {
    appendInlineContent("reader-inline-probe")
}.toAnnotatedString().getStringAnnotations(0, 1).single().tag

internal fun hasAnyReaderInlineTag(text: AnnotatedString, publisherStyles: Boolean): Boolean {
    val length = text.length
    if (length == 0) return false
    return text.hasStringAnnotations(INLINE_IMAGE_TAG, 0, length) ||
        text.hasStringAnnotations(INLINE_MATH_TAG, 0, length) ||
        text.hasStringAnnotations(INLINE_RUBY_TAG, 0, length) ||
        (publisherStyles && text.hasStringAnnotations(INLINE_TEXT_BOX_TAG, 0, length)) ||
        text.hasStringAnnotations(MARKDOWN_TASK_TAG, 0, length) ||
        text.hasStringAnnotations(MARKDOWN_METER_TAG, 0, length)
}

/** A single native contract for measurement, page fragments and drawable text. */
private fun readerInlineEntries(
    text: AnnotatedString,
    style: TextStyle,
    measurer: TextMeasurer,
    density: Density,
    bookFonts: Map<String, FontFamily>,
    maxWidthPx: Int?,
    publisherStyles: Boolean,
    invertImages: Boolean = false,
    viewportHeightPx: Int? = null,
): List<ReaderInlineEntry> {
    val length = text.length
    if (length == 0) return emptyList()
    val hasImages = text.hasStringAnnotations(INLINE_IMAGE_TAG, 0, length)
    val hasMath = text.hasStringAnnotations(INLINE_MATH_TAG, 0, length)
    val hasRuby = text.hasStringAnnotations(INLINE_RUBY_TAG, 0, length)
    val hasTextBoxes = publisherStyles && text.hasStringAnnotations(INLINE_TEXT_BOX_TAG, 0, length)
    val hasMarkdownTasks = text.hasStringAnnotations(MARKDOWN_TASK_TAG, 0, length)
    val hasMarkdownMeters = text.hasStringAnnotations(MARKDOWN_METER_TAG, 0, length)
    if (!hasImages && !hasMath && !hasRuby && !hasTextBoxes && !hasMarkdownTasks && !hasMarkdownMeters) {
        return emptyList()
    }
    val entries = ArrayList<ReaderInlineEntry>()
    if (hasImages) {
        val fontSizePx = with(density) { if (style.fontSize.isSp) style.fontSize.toPx() else 20.dp.toPx() }
        for (image in inlineImages(text, fontSizePx, invertImages, InlineImageRoom.of(maxWidthPx, viewportHeightPx, density), publisherStyles)) {
            entries += ReaderInlineEntry(image.mark.start, image.mark.end, image.mark.item, image.content)
        }
    }
    if (hasMath) {
        for (math in mathInlinePlacements(text, style, measurer, density, maxWidthPx)) {
            entries += ReaderInlineEntry(math.start, math.end, math.id,
                InlineTextContent(math.placeholder) { math.Content() }, math.displayParagraph)
        }
    }
    if (hasRuby) {
        for (ruby in rubyInlineLayouts(text, style, measurer, density, bookFonts.takeIf { publisherStyles }.orEmpty(), publisherStyles)) {
            entries += ReaderInlineEntry(ruby.start, ruby.end, ruby.id,
                InlineTextContent(ruby.placeholder) { ruby.Content() })
        }
    }
    if (hasTextBoxes) {
        for (box in inlineTextBoxLayouts(text, style, measurer, density)) {
            entries += ReaderInlineEntry(box.start, box.end, box.id,
                InlineTextContent(box.placeholder) { box.Content() })
        }
    }
    if (hasMarkdownTasks) {
        for (mark in text.getStringAnnotations(MARKDOWN_TASK_TAG, 0, length)) {
            if (mark.start in 0 until length && mark.end in (mark.start + 1)..length) {
                val state = parseMarkdownTaskState(mark.item)
                entries += ReaderInlineEntry(
                    start = mark.start,
                    end = mark.end,
                    id = "md-task:${state.name}",
                    content = markdownTaskInlineContent(state),
                )
            }
        }
    }
    if (hasMarkdownMeters) {
        for (mark in text.getStringAnnotations(MARKDOWN_METER_TAG, 0, length)) {
            if (mark.start in 0 until length && mark.end in (mark.start + 1)..length) {
                val ratio = parseMarkdownMeterRatio(mark.item)
                entries += ReaderInlineEntry(
                    start = mark.start,
                    end = mark.end,
                    id = "md-meter:${mark.item}",
                    content = markdownMeterInlineContent(ratio),
                )
            }
        }
    }
    if (entries.isEmpty()) return emptyList()
    // Native placeholders cannot overlap. An unsupported nested composition
    // keeps its outer admitted layout; unadmitted ranges retain source text.
    val admitted = ArrayList<ReaderInlineEntry>(entries.size)
    var end = -1
    for (entry in entries.sortedWith(compareBy<ReaderInlineEntry> { it.start }.thenByDescending { it.end })) {
        if (entry.start < end || entry.start < 0 || entry.end > length || entry.start >= entry.end) continue
        admitted += entry.copy(id = "${entry.id}:range:${entry.start}:${entry.end}")
        end = entry.end
    }
    return admitted
}

internal fun readerInlinePlaceholders(
    text: AnnotatedString,
    style: TextStyle,
    measurer: TextMeasurer,
    density: Density,
    bookFonts: Map<String, FontFamily> = emptyMap(),
    maxWidthPx: Int? = null,
    publisherStyles: Boolean = true,
): List<AnnotatedString.Range<Placeholder>> {
    val typography = readerTypographyPlan(text, style, density, publisherStyles, bookFonts)
    if (!hasAnyReaderInlineTag(typography.text, publisherStyles)) return emptyList()
    return readerInlineEntries(typography.text, typography.style, measurer, density, bookFonts, maxWidthPx, publisherStyles)
        .map { AnnotatedString.Range(it.content.placeholder, it.start, it.end) }
}

/** The wrapper prevents individual measurement paths from forgetting inline geometry. */
internal fun TextMeasurer.measureReader(
    text: AnnotatedString,
    style: TextStyle = TextStyle.Default,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    constraints: Constraints = Constraints(),
    density: Density,
    bookFonts: Map<String, FontFamily> = emptyMap(),
    publisherStyles: Boolean = true,
    /** Without it pictures stay as high as a letter. */
    viewportHeightPx: Int? = null,
): TextLayoutResult {
    val typography = readerTypographyPlan(text, style, density, publisherStyles, bookFonts)
    if (!hasAnyReaderInlineTag(typography.text, publisherStyles)) {
        return measure(typography.text, typography.style, overflow, softWrap, maxLines, constraints = constraints)
    }
    val entries = readerInlineEntries(typography.text, typography.style, this, density, bookFonts,
        constraints.maxWidth.takeIf { it != Constraints.Infinity }, publisherStyles, viewportHeightPx = viewportHeightPx)
    if (entries.isEmpty()) {
        return measure(typography.text, typography.style, overflow, softWrap, maxLines, constraints = constraints)
    }
    val ranges = entries.map { it.start to it.end }
    val displayMath = entries.singleOrNull()?.displayMath == true
    val layoutStyle = readerInlineLayoutStyle(typography.style,
        entries.map { it.content.placeholder }, density, entries.any { it.end - it.start > 1 },
        displayMath = displayMath)
    return measure(readerInlineLayoutText(typography.text, ranges, entries.associate { (it.start to it.end) to it.id },
        naturalMetrics = typography.style.lineHeight != layoutStyle.lineHeight, displayMath = displayMath), layoutStyle, overflow, softWrap, maxLines,
        placeholders = entries.map { AnnotatedString.Range(it.content.placeholder, it.start, it.end) },
        constraints = constraints)
}

private class ReaderInlineTextPlan(val text: AnnotatedString, val style: TextStyle,
    val content: Map<String, InlineTextContent>)

/** Android's fixed LineHeightSpan overwrites a later inline object's expanded metrics. */
internal fun readerInlineLayoutStyle(style: TextStyle, placeholders: List<Placeholder>, density: Density,
    hasRichReplacement: Boolean = false, displayMath: Boolean = false): TextStyle {
    // Android's justified caret positions can omit expanded word gaps around
    // multi-character ReplacementSpan runs. Keep native objects and visible
    // text in the same horizontal coordinate system until that platform path
    // can provide reliable justified positions.
    // High-quality line breaking may also leave a full-column replacement
    // after preceding words. Simple breaking accounts for its complete width
    // and moves it intact to the next line.
    val aligned = when {
        displayMath -> style.copy(textAlign = TextAlign.Center, textIndent = TextIndent.None, lineBreak = LineBreak.Simple)
        hasRichReplacement -> style.copy(
            textAlign = if (style.textAlign == TextAlign.Justify) TextAlign.Start else style.textAlign,
            lineBreak = LineBreak.Simple,
        )
        else -> style
    }
    if (style.lineHeight == TextUnit.Unspecified || style.fontSize.type != TextUnitType.Sp ||
        placeholders.isEmpty()) return aligned
    val fontPx = with(density) { style.fontSize.toPx() }
    val linePx = if (style.lineHeight.type == TextUnitType.Em) style.lineHeight.value * fontPx
        else with(density) { style.lineHeight.toPx() }
    val needsNaturalMetrics = placeholders.any { placeholder ->
        val height = if (placeholder.height.type == TextUnitType.Em) placeholder.height.value * fontPx
            else with(density) { placeholder.height.toPx() }
        height > linePx
    }
    // Only these paragraphs need per-line ascent/descent from ReplacementSpan.
    // A fixed height (including Minimum mode) caches the first line's metrics
    // on Android, so later formula/ruby lines cannot expand safely.
    return if (needsNaturalMetrics) aligned.copy(lineHeight = TextUnit.Unspecified, lineHeightStyle = null) else aligned
}

@Composable
internal fun readerInlineContent(
    text: AnnotatedString,
    style: TextStyle,
    invertImages: Boolean = false,
    bookFonts: Map<String, FontFamily> = emptyMap(),
    maxWidthPx: Int? = null,
    publisherStyles: Boolean = true,
): Map<String, InlineTextContent> = readerInlineTextPlan(text, style, invertImages, bookFonts,
    maxWidthPx, publisherStyles).content

@Composable
private fun readerInlineTextPlan(
    text: AnnotatedString,
    style: TextStyle,
    invertImages: Boolean,
    bookFonts: Map<String, FontFamily>,
    maxWidthPx: Int?,
    publisherStyles: Boolean,
    viewportHeightPx: Int? = null,
): ReaderInlineTextPlan {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, measurer, density, bookFonts, maxWidthPx, publisherStyles, invertImages, viewportHeightPx) {
        val typography = readerTypographyPlan(text, style, density, publisherStyles, bookFonts)
        if (!hasAnyReaderInlineTag(typography.text, publisherStyles)) {
            return@remember ReaderInlineTextPlan(typography.text, typography.style, emptyMap())
        }
        val entries = readerInlineEntries(typography.text, typography.style, measurer, density, bookFonts, maxWidthPx, publisherStyles, invertImages, viewportHeightPx)
        if (entries.isEmpty()) {
            return@remember ReaderInlineTextPlan(typography.text, typography.style, emptyMap())
        }
        val displayMath = entries.singleOrNull()?.displayMath == true
        val layoutStyle = readerInlineLayoutStyle(typography.style, entries.map { it.content.placeholder }, density,
            entries.any { it.end - it.start > 1 }, displayMath = displayMath)
        ReaderInlineTextPlan(readerInlineLayoutText(typography.text, entries.map { it.start to it.end },
            entries.associate { (it.start to it.end) to it.id }, naturalMetrics = typography.style.lineHeight != layoutStyle.lineHeight,
            displayMath = displayMath),
            layoutStyle,
            entries.associate { it.id to it.content })
    }
}

@Composable
internal fun ReaderText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    invertImages: Boolean = false,
    bookFonts: Map<String, FontFamily> = emptyMap(),
    maxWidthPx: Int? = null,
    publisherStyles: Boolean = true,
    rest: AnnotatedString? = null,
    viewportHeightPx: Int? = null,
) {
    val readerColors = LocalReaderColors.current
    val measurer = if (rest != null) rememberTextMeasurer(cacheSize = 0) else null
    val density = LocalDensity.current
    // With the lines of the text as it goes on, of which only the first ones are shown.
    val (styledText, shownLines) = remember(text, rest, readerColors, style, measurer, density, bookFonts, maxWidthPx, publisherStyles, viewportHeightPx) {
        val styled = if (readerColors != null) applyMarkdownInlineStyles(text, readerColors) else text
        if (measurer == null || rest == null || maxWidthPx == null) return@remember styled to Int.MAX_VALUE
        val measure = { piece: AnnotatedString ->
            measurer.measureReader(piece, style, constraints = Constraints.fixedWidth(maxWidthPx.coerceAtLeast(1)),
                density = density, bookFonts = bookFonts, publisherStyles = publisherStyles, viewportHeightPx = viewportHeightPx)
        }
        val whole = styled + rest
        measure(whole).linesUpTo(styled.length)?.let { return@remember whole to it }
        justifyLastLine(styled, density, measure) to Int.MAX_VALUE
    }
    val shown = if (shownLines == Int.MAX_VALUE) modifier else modifier.semantics { this.text = text }
    val plan = readerInlineTextPlan(styledText, style, invertImages, bookFonts, maxWidthPx, publisherStyles, viewportHeightPx)
    val hasKbd = remember(plan.text) { plan.text.hasStringAnnotations(MARKDOWN_KBD_TAG, 0, plan.text.length) }
    if (hasKbd && readerColors != null) {
        val layoutState = remember { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = plan.text,
            style = plan.style,
            modifier = shown.drawMarkdownKbd(
                text = plan.text,
                layoutState = layoutState,
                readerColors = readerColors,
                fontSize = plan.style.fontSize,
            ),
            softWrap = softWrap,
            overflow = overflow,
            onTextLayout = { layout ->
                layoutState.value = layout
                onTextLayout(layout)
            },
            inlineContent = plan.content,
            maxLines = shownLines,
        )
    } else {
        Text(
            text = plan.text,
            style = plan.style,
            modifier = shown,
            maxLines = shownLines,
            softWrap = softWrap,
            overflow = overflow,
            onTextLayout = onTextLayout,
            inlineContent = plan.content,
        )
    }
}

/**
 * Computes per-line bounding boxes for `[start, end)` in [layout], supporting
 * wrapped multi-line spans and BiDi runs cleanly without using `INLINE_TEXT_BOX_TAG`.
 */
internal fun markdownInlineRects(
    layout: TextLayoutResult,
    start: Int,
    end: Int,
): List<Rect> {
    val textLength = layout.layoutInput.text.length
    if (textLength == 0) return emptyList()
    val safeStart = start.coerceIn(0, textLength)
    val safeEnd = end.coerceIn(safeStart, textLength)
    if (safeStart >= safeEnd) return emptyList()
    val startLine = layout.getLineForOffset(safeStart)
    val endLine = layout.getLineForOffset((safeEnd - 1).coerceAtLeast(safeStart))
    val rects = ArrayList<Rect>((endLine - startLine + 1).coerceAtLeast(1))
    for (line in startLine..endLine) {
        val lineStart = maxOf(safeStart, layout.getLineStart(line))
        val lineEnd = minOf(safeEnd, layout.getLineEnd(line, visibleEnd = true))
        if (lineStart >= lineEnd) continue
        var minLeft = Float.POSITIVE_INFINITY
        var maxRight = Float.NEGATIVE_INFINITY
        var minTop = Float.POSITIVE_INFINITY
        var maxBottom = Float.NEGATIVE_INFINITY
        for (offset in lineStart until lineEnd) {
            val box = layout.getBoundingBox(offset)
            if (box.left < minLeft) minLeft = box.left
            if (box.right > maxRight) maxRight = box.right
            if (box.top < minTop) minTop = box.top
            if (box.bottom > maxBottom) maxBottom = box.bottom
        }
        if (minLeft.isFinite() && maxRight.isFinite() && maxRight > minLeft && maxBottom > minTop) {
            rects += Rect(minLeft, minTop, maxRight, maxBottom)
        }
    }
    return rects
}

private fun Modifier.drawMarkdownKbd(
    text: AnnotatedString,
    layoutState: State<TextLayoutResult?>,
    readerColors: ReaderColors,
    fontSize: TextUnit,
): Modifier = drawBehind {
    val layout = layoutState.value ?: return@drawBehind
    val length = text.length
    if (length == 0) return@drawBehind
    val strokePx = 1.dp.toPx()
    val glyphHeightPx = if (fontSize.isSp) fontSize.toPx() * 1.15f else 0f

    fun tightenVertical(rect: Rect): Pair<Float, Float> {
        val rawHeight = rect.height
        if (glyphHeightPx > 0f && rawHeight > glyphHeightPx) {
            val inset = ((rawHeight - glyphHeightPx) / 2f).coerceAtLeast(0.5.dp.toPx())
            return (rect.top + inset) to (rect.bottom - inset)
        }
        val minInset = 0.5.dp.toPx().coerceAtMost(rawHeight * 0.15f)
        return (rect.top + minInset) to (rect.bottom - minInset)
    }

    val kbdMarks = text.getStringAnnotations(MARKDOWN_KBD_TAG, 0, length)
    if (kbdMarks.isNotEmpty()) {
        val padX = 3.5.dp.toPx()
        val cornerPx = 4.dp.toPx()
        val radius = CornerRadius(cornerPx, cornerPx)
        for (mark in kbdMarks) {
            for (rect in markdownInlineRects(layout, mark.start, mark.end)) {
                val left = (rect.left - padX).coerceAtLeast(0f)
                val right = (rect.right + padX).coerceAtMost(size.width)
                val (top, bottom) = tightenVertical(rect)
                val w = (right - left).coerceAtLeast(1f)
                val h = (bottom - top).coerceAtLeast(1f)
                drawRoundRect(
                    color = readerColors.kbdBackground,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    color = readerColors.kbdBorder,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = radius,
                    style = Stroke(width = strokePx),
                )
            }
        }
    }
}

private fun markdownTaskInlineContent(state: MarkdownTaskState): InlineTextContent = InlineTextContent(
    placeholder = Placeholder(
        width = 1.15.em,
        height = 1.05.em,
        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
    ),
) {
    val readerColors = LocalReaderColors.current
    val fallbackInk = LocalContentColor.current
    val accentColor = readerColors?.accent ?: fallbackInk
    val onAccentColor = readerColors?.onAccent ?: fallbackInk
    val secondaryColor = readerColors?.secondaryText ?: fallbackInk
    Canvas(Modifier.fillMaxSize()) {
        val stroke = (size.minDimension * 0.11f).coerceIn(1.2.dp.toPx(), 2.dp.toPx())
        val boxSide = (size.minDimension - stroke * 2f).coerceAtLeast(4f)
        val left = (size.width - boxSide) / 2f
        val top = (size.height - boxSide) / 2f
        val corner = CornerRadius(boxSide * 0.22f, boxSide * 0.22f)
        val boxSize = Size(boxSide, boxSide)
        val topLeft = Offset(left, top)
        val innerStroke = (boxSide * 0.14f).coerceIn(1.3.dp.toPx(), 2.2.dp.toPx())

        when (state) {
            MarkdownTaskState.UNCHECKED -> {
                drawRoundRect(
                    color = secondaryColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = stroke),
                )
            }

            MarkdownTaskState.CHECKED -> {
                drawRoundRect(
                    color = accentColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                )
                val check = Path().apply {
                    moveTo(left + boxSide * 0.22f, top + boxSide * 0.52f)
                    lineTo(left + boxSide * 0.42f, top + boxSide * 0.72f)
                    lineTo(left + boxSide * 0.78f, top + boxSide * 0.30f)
                }
                drawPath(
                    path = check,
                    color = onAccentColor,
                    style = Stroke(width = innerStroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            MarkdownTaskState.CANCELLED -> {
                drawRoundRect(
                    color = secondaryColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = secondaryColor,
                    start = Offset(left + boxSide * 0.25f, top + boxSide * 0.5f),
                    end = Offset(left + boxSide * 0.75f, top + boxSide * 0.5f),
                    strokeWidth = innerStroke,
                    cap = StrokeCap.Round,
                )
            }

            MarkdownTaskState.IN_PROGRESS -> {
                val halfFill = Path().apply {
                    moveTo(left + boxSide * 0.12f, top + boxSide * 0.88f)
                    lineTo(left + boxSide * 0.88f, top + boxSide * 0.12f)
                    lineTo(left + boxSide * 0.88f, top + boxSide * 0.88f)
                    close()
                }
                drawPath(path = halfFill, color = accentColor.copy(alpha = 0.26f))
                drawRoundRect(
                    color = accentColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = accentColor,
                    start = Offset(left + boxSide * 0.24f, top + boxSide * 0.76f),
                    end = Offset(left + boxSide * 0.76f, top + boxSide * 0.24f),
                    strokeWidth = innerStroke,
                    cap = StrokeCap.Round,
                )
            }

            MarkdownTaskState.QUESTION -> {
                drawRoundRect(
                    color = accentColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = stroke),
                )
                val qPath = Path().apply {
                    moveTo(left + boxSide * 0.36f, top + boxSide * 0.34f)
                    cubicTo(
                        left + boxSide * 0.36f, top + boxSide * 0.18f,
                        left + boxSide * 0.66f, top + boxSide * 0.18f,
                        left + boxSide * 0.66f, top + boxSide * 0.36f,
                    )
                    cubicTo(
                        left + boxSide * 0.66f, top + boxSide * 0.48f,
                        left + boxSide * 0.50f, top + boxSide * 0.48f,
                        left + boxSide * 0.50f, top + boxSide * 0.60f,
                    )
                }
                drawPath(
                    path = qPath,
                    color = accentColor,
                    style = Stroke(width = innerStroke * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(
                    color = accentColor,
                    radius = innerStroke * 0.55f,
                    center = Offset(left + boxSide * 0.50f, top + boxSide * 0.76f),
                )
            }

            MarkdownTaskState.IMPORTANT -> {
                drawRoundRect(
                    color = accentColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = stroke),
                )
                drawLine(
                    color = accentColor,
                    start = Offset(left + boxSide * 0.50f, top + boxSide * 0.24f),
                    end = Offset(left + boxSide * 0.50f, top + boxSide * 0.58f),
                    strokeWidth = innerStroke,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accentColor,
                    radius = innerStroke * 0.55f,
                    center = Offset(left + boxSide * 0.50f, top + boxSide * 0.76f),
                )
            }

            MarkdownTaskState.OTHER -> {
                drawRoundRect(
                    color = secondaryColor,
                    topLeft = topLeft,
                    size = boxSize,
                    cornerRadius = corner,
                    style = Stroke(width = stroke),
                )
                drawCircle(
                    color = secondaryColor,
                    radius = boxSide * 0.14f,
                    center = Offset(left + boxSide * 0.5f, top + boxSide * 0.5f),
                )
            }
        }
    }
}

private fun markdownMeterInlineContent(ratio: Float): InlineTextContent = InlineTextContent(
    placeholder = Placeholder(
        width = 4.5.em,
        height = 0.65.em,
        placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
    ),
) {
    val readerColors = LocalReaderColors.current
    val fallbackInk = LocalContentColor.current
    val trackColor = readerColors?.track ?: fallbackInk.copy(alpha = 0.24f)
    val progressColor = readerColors?.progress ?: fallbackInk
    val clamped = ratio.coerceIn(0f, 1f)
    Canvas(Modifier.fillMaxSize()) {
        val barHeight = (size.height * 0.72f).coerceIn(4.dp.toPx(), size.height)
        val top = (size.height - barHeight) / 2f
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, top),
            size = Size(size.width, barHeight),
            cornerRadius = radius,
        )
        if (clamped > 0f && size.width > 0f) {
            val fillWidth = (size.width * clamped).coerceIn(barHeight.coerceAtMost(size.width), size.width)
            drawRoundRect(
                color = progressColor,
                topLeft = Offset(0f, top),
                size = Size(fillWidth, barHeight),
                cornerRadius = radius,
            )
        }
    }
}

/**
 * Android ReplacementSpan must own one uninterrupted shaping run. Internal
 * fallback styles otherwise split a rich multi-character placeholder. The
 * native child receives the original styled text. Source text and every
 * annotation offset remain unchanged for selection and accessibility.
 */
internal fun readerInlineLayoutText(text: AnnotatedString, ranges: List<Pair<Int, Int>>,
    contentIds: Map<Pair<Int, Int>, String> = emptyMap(), naturalMetrics: Boolean = false,
    displayMath: Boolean = false): AnnotatedString {
    if (ranges.isEmpty()) return text
    val ordered = ranges.sortedBy { it.first }
    // One-character images keep inherited em sizing. There is no internal
    // font boundary that could split their ReplacementSpan.
    val masked = ordered.filter { it.second - it.first > 1 }
    return AnnotatedString.Builder(text.text).apply {
        for (span in text.spanStyles) {
            var start = span.start
            for ((first, last) in masked) {
                if (last <= start) continue
                if (first >= span.end) break
                if (first > start) addStyle(span.item, start, minOf(first, span.end))
                start = maxOf(start, last)
                if (start >= span.end) break
            }
            if (start < span.end) addStyle(span.item, start, span.end)
        }
        for (range in text.paragraphStyles) {
            val rich = masked.any { it.first < range.end && it.second > range.start }
            val item = if (rich || displayMath) range.item.copy(
                textAlign = when {
                    displayMath -> TextAlign.Center
                    range.item.textAlign == TextAlign.Justify -> TextAlign.Start
                    else -> range.item.textAlign
                },
                textIndent = if (displayMath) TextIndent.None else range.item.textIndent,
                lineHeight = if (naturalMetrics) TextUnit.Unspecified else range.item.lineHeight,
                lineHeightStyle = if (naturalMetrics) null else range.item.lineHeightStyle,
            ) else range.item
            addStyle(item, range.start, range.end)
        }
        for (range in text.getStringAnnotations(0, text.length)) {
            // Ruby can own an adjacent Latin word while keeping its source
            // annotation on the original base/reading. The admitted native
            // range is the authoritative Foundation placeholder range.
            if (range.tag == readerInlineAnnotationTag &&
                contentIds.keys.any { it.first < range.end && it.second > range.start }) continue
            addStringAnnotation(range.tag, range.item, range.start, range.end)
        }
        for ((range, id) in contentIds) addStringAnnotation(readerInlineAnnotationTag, id, range.first, range.second)
        for (range in text.getTtsAnnotations(0, text.length)) addTtsAnnotation(range.item, range.start, range.end)
        for (range in text.getLinkAnnotations(0, text.length)) when (val link = range.item) {
            is LinkAnnotation.Url -> addLink(link, range.start, range.end)
            is LinkAnnotation.Clickable -> addLink(link, range.start, range.end)
        }
    }.toAnnotatedString()
}

/** Retreat an otherwise legal word break out of an atomic authored inline run. */
internal fun readerAtomicRanges(text: AnnotatedString): List<Pair<Int, Int>> {
    val length = text.length
    if (length == 0) return emptyList()
    val hasImages = text.hasStringAnnotations(INLINE_IMAGE_TAG, 0, length)
    val hasMath = text.hasStringAnnotations(INLINE_MATH_TAG, 0, length)
    val hasRuby = text.hasStringAnnotations(INLINE_RUBY_TAG, 0, length)
    val hasTextBoxes = text.hasStringAnnotations(INLINE_TEXT_BOX_TAG, 0, length)
    val hasMarkdownTasks = text.hasStringAnnotations(MARKDOWN_TASK_TAG, 0, length)
    val hasMarkdownMeters = text.hasStringAnnotations(MARKDOWN_METER_TAG, 0, length)
    if (!hasImages && !hasMath && !hasRuby && !hasTextBoxes && !hasMarkdownTasks && !hasMarkdownMeters) {
        return emptyList()
    }
    val marks = ArrayList<Pair<Int, Int>>()
    if (hasImages) text.getStringAnnotations(INLINE_IMAGE_TAG, 0, length).forEach { marks += it.start to it.end }
    if (hasMath) completeMathInlineMarks(text).forEach { marks += it.start to it.end }
    if (hasRuby) rubyInlineSourceRanges(text).forEach { marks += it.start to it.end }
    if (hasTextBoxes) text.getStringAnnotations(INLINE_TEXT_BOX_TAG, 0, length).forEach { mark ->
        val box = decodeInlineTextBoxSpec(mark.item)
        if (box != null && mark.end - mark.start == box.sourceLength) marks += mark.start to mark.end
    }
    if (hasMarkdownTasks) text.getStringAnnotations(MARKDOWN_TASK_TAG, 0, length).forEach {
        if (it.start in 0 until length && it.end in (it.start + 1)..length) marks += it.start to it.end
    }
    if (hasMarkdownMeters) text.getStringAnnotations(MARKDOWN_METER_TAG, 0, length).forEach {
        if (it.start in 0 until length && it.end in (it.start + 1)..length) marks += it.start to it.end
    }
    return marks.sortedBy { it.first }
}

internal fun readerAtomicBreakOffset(text: AnnotatedString, candidate: Int, start: Int = 0): Int {
    val offset = candidate.coerceIn(start, text.length)
    val marks = readerAtomicRanges(text)
    if (marks.isEmpty()) return offset
    var adjusted = offset
    for ((first, last) in marks.sortedByDescending { it.second - it.first }) {
        if (adjusted > first && adjusted < last) adjusted = if (first > start) first else last
    }
    return adjusted
}

/** Whitespace inside an inline object does not create a column break opportunity. */
internal fun readerUnbreakableRuns(text: AnnotatedString): List<IntRange> {
    val atoms = readerAtomicRanges(text)
    val result = ArrayList<IntRange>()
    var atom = 0
    var cursor = 0
    var start = -1
    while (cursor < text.length) {
        while (atom < atoms.size && atoms[atom].second <= cursor) atom++
        if (atom < atoms.size && atoms[atom].first == cursor && atoms[atom].second > cursor) {
            if (start < 0) start = cursor
            cursor = atoms[atom].second
            continue
        }
        if (text[cursor] in " \t\n\r\u000C") {
            if (start >= 0) result += start until cursor
            start = -1
        } else if (start < 0) start = cursor
        cursor++
    }
    if (start >= 0) result += start until cursor
    return result
}
