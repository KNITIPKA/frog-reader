package com.example.frogreader.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.isSpecified
import com.example.frogreader.data.model.FontTypography
import com.example.frogreader.data.model.INLINE_FONT_TYPOGRAPHY_TAG
import com.example.frogreader.data.model.MARKDOWN_ABBR_TAG
import com.example.frogreader.data.model.MARKDOWN_HIGHLIGHT_TAG
import com.example.frogreader.data.model.MARKDOWN_KBD_TAG
import com.example.frogreader.data.model.MARKDOWN_SYNTAX_TAG
import com.example.frogreader.data.model.MARKDOWN_TAG_PILL_TAG
import com.example.frogreader.data.model.MARKDOWN_UNRESOLVED_LINK_TAG
import com.example.frogreader.data.model.decodeFontTypography
import com.example.frogreader.ui.theme.fileFontTextRuns
import com.example.frogreader.ui.theme.resolveFontTypography
import com.example.frogreader.ui.theme.resolveRegisteredFontTypography
import com.example.frogreader.ui.theme.sourceFontTypography
import java.util.TreeMap

internal data class ReaderTypographyPlan(val text: AnnotatedString, val style: TextStyle)

private val decodedTypography = object : LinkedHashMap<String, FontTypography?>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FontTypography?>?): Boolean = size > 128
}

private fun typographyOf(value: String): FontTypography? = synchronized(decodedTypography) {
    if (decodedTypography.containsKey(value)) decodedTypography[value]
    else decodeFontTypography(value).also { decodedTypography[value] = it }
}

/**
 * Theme-dynamic Markdown inline styling pass applied at render time from
 * [readerColors], so Light / Beige / Midnight theme switches take effect
 * instantaneously without re-parsing `.frb`.
 */
internal fun applyMarkdownInlineStyles(
    text: AnnotatedString,
    readerColors: ReaderColors,
): AnnotatedString {
    val length = text.length
    if (length == 0) return text
    val hasHighlight = text.hasStringAnnotations(MARKDOWN_HIGHLIGHT_TAG, 0, length)
    val hasSyntax = text.hasStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, length)
    val hasTag = text.hasStringAnnotations(MARKDOWN_TAG_PILL_TAG, 0, length)
    val hasKbd = text.hasStringAnnotations(MARKDOWN_KBD_TAG, 0, length)
    val hasAbbr = text.hasStringAnnotations(MARKDOWN_ABBR_TAG, 0, length)
    val hasUnresolvedLink = text.hasStringAnnotations(MARKDOWN_UNRESOLVED_LINK_TAG, 0, length)
    if (!hasHighlight && !hasSyntax && !hasTag && !hasKbd && !hasAbbr && !hasUnresolvedLink) {
        return text
    }
    return AnnotatedString.Builder(text).apply {
        if (hasHighlight) {
            for (ann in text.getStringAnnotations(MARKDOWN_HIGHLIGHT_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(SpanStyle(background = readerColors.markdownHighlight(ann.item)), ann.start, ann.end)
                }
            }
        }
        if (hasSyntax) {
            for (ann in text.getStringAnnotations(MARKDOWN_SYNTAX_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    val color = readerColors.markdownSyntaxColor(ann.item) ?: Color.Unspecified
                    if (color != Color.Unspecified) {
                        addStyle(SpanStyle(color = color), ann.start, ann.end)
                    }
                }
            }
        }
        if (hasTag) {
            val tagStyle = SpanStyle(
                color = readableReaderForeground(readerColors.accent, readerColors.background),
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline,
            )
            for (ann in text.getStringAnnotations(MARKDOWN_TAG_PILL_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(tagStyle, ann.start, ann.end)
                }
            }
        }
        if (hasKbd) {
            val kbdStyle = SpanStyle(color = readerColors.kbdText, fontFamily = FontFamily.Monospace)
            for (ann in text.getStringAnnotations(MARKDOWN_KBD_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(kbdStyle, ann.start, ann.end)
                }
            }
        }
        if (hasAbbr) {
            val abbrStyle = SpanStyle(textDecoration = TextDecoration.Underline)
            for (ann in text.getStringAnnotations(MARKDOWN_ABBR_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(abbrStyle, ann.start, ann.end)
                }
            }
        }
        if (hasUnresolvedLink) {
            val unresolvedStyle = SpanStyle(
                color = readerColors.unresolvedLinkText,
                textDecoration = TextDecoration.Underline,
            )
            for (ann in text.getStringAnnotations(MARKDOWN_UNRESOLVED_LINK_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(unresolvedStyle, ann.start, ann.end)
                }
            }
        }
    }.toAnnotatedString()
}

/**
 * Metric-affecting subset of Markdown inline styles applied identically during
 * pagination measurement and rendering so line breaks stay pixel-accurate.
 */
private fun applyMarkdownMetricStyles(text: AnnotatedString): AnnotatedString {
    val length = text.length
    if (length == 0) return text
    val hasTag = text.hasStringAnnotations(MARKDOWN_TAG_PILL_TAG, 0, length)
    val hasKbd = text.hasStringAnnotations(MARKDOWN_KBD_TAG, 0, length)
    if (!hasTag && !hasKbd) return text
    return AnnotatedString.Builder(text).apply {
        if (hasTag) {
            val tagMetric = SpanStyle(fontWeight = FontWeight.Medium)
            for (ann in text.getStringAnnotations(MARKDOWN_TAG_PILL_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(tagMetric, ann.start, ann.end)
                }
            }
        }
        if (hasKbd) {
            val kbdMetric = SpanStyle(fontFamily = FontFamily.Monospace)
            for (ann in text.getStringAnnotations(MARKDOWN_KBD_TAG, 0, length)) {
                if (ann.start in 0 until length && ann.end in (ann.start + 1)..length) {
                    addStyle(kbdMetric, ann.start, ann.end)
                }
            }
        }
    }.toAnnotatedString()
}

/** A span this many times larger than the text of its paragraph needs a taller line. */
private const val LARGE_SPAN_SCALE = 1.15f

/** What a font takes from top to bottom, roughly, in its own size. */
private const val FONT_HEIGHT_EM = 1.25f

/** Longer texts are for reading, and keep the line spacing for it. */
private const val MAX_DISPLAY_TEXT_CHARS = 400

/** A title or a caption with text in it that does not fit the height of its lines. */
internal fun AnnotatedString.outgrowsLines(style: TextStyle): Boolean {
    if (length > MAX_DISPLAY_TEXT_CHARS || !style.lineHeight.isSpecified || !style.fontSize.isSp) return false
    val lineEm = if (style.lineHeight.isEm) style.lineHeight.value else style.lineHeight.value / style.fontSize.value
    val sizes = spanStyles.filter { it.start < it.end && (it.item.fontSize.isEm || it.item.fontSize.isSp) }
    return sizes.any { span ->
        // Sizes inside one another multiply: <big><big>.
        val scale = sizes.filter { span.start in it.start until it.end }.fold(1f) { scale, around ->
            val size = around.item.fontSize
            if (size.isEm) scale * size.value else size.value / style.fontSize.value
        }
        scale >= LARGE_SPAN_SCALE && scale * FONT_HEIGHT_EM > lineEm
    }
}

/**
 * Lines with larger text in them grow, as they do in a browser, and do not run into the ones above.
 * Compose gives all lines of a text one height, so here they take the height of their letters.
 */
private fun TextStyle.withRoomForLargeText(text: AnnotatedString): TextStyle =
    if (text.outgrowsLines(this)) copy(lineHeight = TextUnit.Unspecified) else this

/** Same family/size/axis resolution for native measurement and the displayed text. */
internal fun readerTypographyPlan(
    sourceText: AnnotatedString,
    authoredStyle: TextStyle,
    density: Density,
    publisherStyles: Boolean,
    bookFonts: Map<String, FontFamily> = emptyMap(),
): ReaderTypographyPlan {
    val style = authoredStyle.withRoomForLargeText(sourceText)
    // Ready/PagePart keep the parser's settings-independent annotations. An
    // old Ready can therefore be measured with a new preference immediately,
    // without carrying the previous publisher face into the new page cache.
    val text = applyMarkdownMetricStyles(sourceText.withBookFonts(bookFonts, enabled = publisherStyles))
    val baseSize = style.fontSize.takeIf { it.type == TextUnitType.Sp }?.value ?: 14f
    val baseFamily = style.fontFamily
    val baseSource = baseFamily?.let(::sourceFontTypography)
    val baseRequest = baseSource?.request
    val resolvedBase = if (baseFamily != null && baseSource != null) {
        resolveRegisteredFontTypography(baseFamily, baseSource, baseSize * density.fontScale)
    } else baseFamily
    val resolvedStyle = if (resolvedBase != baseFamily) style.copy(fontFamily = resolvedBase) else style
    if (text.isEmpty()) return ReaderTypographyPlan(text, resolvedStyle)

    val hasMarks = publisherStyles && bookFonts !is ReplacedBookFonts && text.hasStringAnnotations(INLINE_FONT_TYPOGRAPHY_TAG, 0, text.length)
    val spanStyles = text.spanStyles
    if (!hasMarks) {
        if (baseSource == null) {
            var hasRegisteredSpanFamily = false
            for (i in spanStyles.indices) {
                val span = spanStyles[i]
                if (span.start < span.end) {
                    val spanFamily = span.item.fontFamily
                    if (spanFamily != null && sourceFontTypography(spanFamily) != null) {
                        hasRegisteredSpanFamily = true
                        break
                    }
                }
            }
            if (!hasRegisteredSpanFamily) return ReaderTypographyPlan(text, resolvedStyle)
        } else {
            val hasFiles = baseSource.plan.hasFiles
            var needsSweep = false
            for (i in spanStyles.indices) {
                val span = spanStyles[i]
                if (span.start < span.end) {
                    val item = span.item
                    val sizeType = item.fontSize.type
                    if (item.fontFamily != null ||
                        sizeType == TextUnitType.Sp || sizeType == TextUnitType.Em ||
                        (hasFiles && (item.fontWeight != null || item.fontStyle != null))
                    ) {
                        needsSweep = true
                        break
                    }
                }
            }
            if (!needsSweep) {
                if (!hasFiles) return ReaderTypographyPlan(text, resolvedStyle)
                val fileTextRuns = fileFontTextRuns(
                    resolvedBase!!,
                    baseSize * density.fontScale,
                    style.fontWeight?.weight ?: 400,
                    style.fontStyle == FontStyle.Italic,
                    text.text,
                    0,
                    text.length,
                )
                if (fileTextRuns.isNullOrEmpty()) return ReaderTypographyPlan(text, resolvedStyle)
                val result = AnnotatedString.Builder(text).apply {
                    for (i in fileTextRuns.indices) {
                        val run = fileTextRuns[i]
                        addStyle(
                            SpanStyle(
                                fontFamily = run.family,
                                fontWeight = run.fallback?.weight?.let(::FontWeight),
                                fontStyle = run.fallback?.let { if (it.italic) FontStyle.Italic else FontStyle.Normal },
                            ),
                            run.start,
                            run.end,
                        )
                    }
                }.toAnnotatedString()
                return ReaderTypographyPlan(result, resolvedStyle)
            }
        }
    }
    val marks = if (hasMarks) text.getStringAnnotations(INLINE_FONT_TYPOGRAPHY_TAG, 0, text.length) else emptyList()

    // Sweep boundaries once. The active ranges are kept in Compose's source
    // order, including relative font-size spans from nested emphasis/ruby.
    val starts = HashMap<Int, MutableList<Int>>()
    val ends = HashMap<Int, MutableList<Int>>()
    val markStarts = HashMap<Int, MutableList<Int>>()
    val markEnds = HashMap<Int, MutableList<Int>>()
    val boundaries = sortedSetOf(0, text.length)
    text.spanStyles.forEachIndexed { index, span ->
        if (span.start < span.end) {
            starts.getOrPut(span.start) { ArrayList() }.add(index)
            ends.getOrPut(span.end) { ArrayList() }.add(index)
            boundaries += span.start; boundaries += span.end
        }
    }
    marks.forEachIndexed { index, mark ->
        if (mark.start < mark.end) {
            markStarts.getOrPut(mark.start) { ArrayList() }.add(index)
            markEnds.getOrPut(mark.end) { ArrayList() }.add(index)
            boundaries += mark.start; boundaries += mark.end
        }
    }
    val active = TreeMap<Int, SpanStyle>()
    val activeMarks = TreeMap<Int, FontTypography?>()
    data class Run(val start: Int, var end: Int, val family: FontFamily)
    val runs = ArrayList<Run>()
    data class FileRun(val start: Int, var end: Int, val family: FontFamily,
        val size: Float, val weight: Int, val italic: Boolean)
    val fileRuns = ArrayList<FileRun>()
    val fallbackRuns = ArrayList<AnnotatedString.Range<SpanStyle>>()
    val points = boundaries.toList()
    for (pointIndex in 0 until points.lastIndex) {
        val start = points[pointIndex]
        val end = points[pointIndex + 1]
        ends[start]?.forEach(active::remove)
        markEnds[start]?.forEach(activeMarks::remove)
        starts[start]?.forEach { active[it] = text.spanStyles[it].item }
        markStarts[start]?.forEach { activeMarks[it] = typographyOf(marks[it].item) }
        var family = baseFamily
        var size = baseSize
        var weight = style.fontWeight?.weight ?: 400
        var italic = style.fontStyle == FontStyle.Italic
        active.values.forEach { span ->
            span.fontFamily?.let { family = it }
            span.fontWeight?.let { weight = it.weight }
            span.fontStyle?.let { italic = it == FontStyle.Italic }
            when (span.fontSize.type) {
                TextUnitType.Sp -> size = span.fontSize.value
                TextUnitType.Em -> size *= span.fontSize.value
                else -> Unit
            }
        }
        val source = family ?: continue
        val authored = activeMarks.lastEntry()?.value
        val request = if (authored == null) baseRequest else FontTypography(
            variationAxes = authored.variationAxes ?: baseRequest?.variationAxes,
            stretchPercent = authored.stretchPercent ?: baseRequest?.stretchPercent,
            opticalSizing = authored.opticalSizing ?: baseRequest?.opticalSizing,
        )
        val resolved = resolveFontTypography(source, size * density.fontScale, request)
        val fileRun = fileRuns.lastOrNull()
        val physicalSize = size * density.fontScale
        if (fileRun != null && fileRun.end == start && fileRun.family === resolved &&
            fileRun.size == physicalSize && fileRun.weight == weight && fileRun.italic == italic) fileRun.end = end
        else fileRuns += FileRun(start, end, resolved, physicalSize, weight, italic)
        if (resolved == resolvedBase && source == baseFamily) continue
        val last = runs.lastOrNull()
        if (last != null && last.end == start && last.family == resolved) last.end = end
        else runs += Run(start, end, resolved)
    }
    // Resolve adjacent equivalent font requests together, retaining the original color/link spans.
    fileRuns.forEach { fileRun ->
        fileFontTextRuns(fileRun.family, fileRun.size, fileRun.weight, fileRun.italic,
            text.text, fileRun.start, fileRun.end)?.forEach { run ->
            fallbackRuns += AnnotatedString.Range(SpanStyle(fontFamily = run.family,
                fontWeight = run.fallback?.weight?.let(::FontWeight),
                fontStyle = run.fallback?.let { if (it.italic) FontStyle.Italic else FontStyle.Normal }),
                run.start, run.end)
        }
    }
    if (runs.isEmpty() && fallbackRuns.isEmpty()) return ReaderTypographyPlan(text, resolvedStyle)
    val result = AnnotatedString.Builder(text).apply {
        runs.forEach { addStyle(SpanStyle(fontFamily = it.family), it.start, it.end) }
        fallbackRuns.forEach { addStyle(it.item, it.start, it.end) }
    }.toAnnotatedString()
    return ReaderTypographyPlan(result, resolvedStyle)
}
