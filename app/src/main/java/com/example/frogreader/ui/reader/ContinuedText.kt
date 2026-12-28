package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density

/** A wider gap than this between two words, in font sizes, looks worse than a ragged edge. */
private const val MAX_GAP_EM = 1.2f

/** Kept free at the edge: separate runs around a space can round up. */
private const val EDGE_PX = 0.75f
private const val CLOSE_ENOUGH_PX = 0.5f
private const val MAX_TRIES = 3

/** How much of a paragraph is broken into lines at once, and what of it has to stay behind the page. */
private const val WINDOW_CHARS = 8000
private const val WINDOW_TAIL_CHARS = 1000

/**
 * Up to where the text is laid out for a piece of a paragraph from [start] to [end].
 *
 * Android chooses the line breaks of a paragraph all together: a piece laid out alone gets other
 * breaks, with a loose line or a lone word at its end. So pages are cut from the lines of the text
 * as it goes on, and are drawn from the same lines. Only a very long paragraph is not taken whole.
 */
internal fun continuedEnd(start: Int, end: Int, length: Int): Int {
    var window = WINDOW_CHARS
    while (start + window < length && end - start > window - WINDOW_TAIL_CHARS) window *= 2
    return minOf(start + window, length)
}

/** What follows the piece from [start] to [end] on its page. Null for the end of a paragraph. */
internal fun AnnotatedString.continuation(start: Int, end: Int): AnnotatedString? =
    if (end >= length) null else BidiLayoutText.of(subSequence(end, continuedEnd(start, end, length))).display

/** The number of lines that hold the text up to [end]. Null when no line ends there. */
internal fun TextLayoutResult.linesUpTo(end: Int): Int? {
    if (end !in 1 until layoutInput.text.length) return null
    val line = getLineForOffset(end - 1)
    return (line + 1).takeIf { getLineEnd(line) == end }
}

/**
 * Justified text that goes on elsewhere is full to its last line. When its end is not the end of a
 * line (a divided word goes to the next page as a whole), Android sees the end of a text there and
 * leaves the line ragged, so its spaces are widened by hand. The text itself does not change, and
 * neither does a single line break.
 */
internal fun justifyLastLine(
    text: AnnotatedString,
    density: Density,
    measure: (AnnotatedString) -> TextLayoutResult,
): AnnotatedString {
    if (text.isEmpty() || text.text.last() == '\n') return text
    val plain = measure(text)
    val style = plain.layoutInput.style
    if (style.textAlign != TextAlign.Justify) return text
    val line = plain.lineCount - 1
    val end = text.text.trimEnd(' ').length
    val spaces = (plain.getLineStart(line) until end).filter { text[it] == ' ' }
    if (spaces.isEmpty()) return text
    val direction = plain.getParagraphDirection(end - 1)
    if (plain.getBidiRunDirection(end - 1) != direction) return text
    // By the last letter: some versions of Android count the space behind it into the line, some do not.
    fun free(layout: TextLayoutResult) = layout.getHorizontalPosition(end, usePrimaryDirection = true)
        .let { if (direction == ResolvedTextDirection.Rtl) it else layout.size.width - it } - EDGE_PX

    val widest = with(density) { style.fontSize.toPx() } * MAX_GAP_EM
    val usual = style.letterSpacing.takeIf { it.isSp }?.let { with(density) { it.toPx() } } ?: 0f
    var gap = 0f
    var layout = plain
    var filled = text
    // Letters next to a widened space lose their kerning with it, so the first try may fall short.
    repeat(MAX_TRIES) {
        val left = free(layout)
        gap += left / spaces.size
        if (left < CLOSE_ENOUGH_PX || gap > widest) return filled
        val wide = SpanStyle(letterSpacing = with(density) { (usual + gap).toSp() })
        val next = with(AnnotatedString.Builder(text)) {
            spaces.forEach { addStyle(wide, it, it + 1) }
            toAnnotatedString()
        }
        layout = measure(next)
        val sameLines = layout.lineCount == plain.lineCount && layout.size.height == plain.size.height &&
            (0..line).all { layout.getLineStart(it) == plain.getLineStart(it) }
        if (!sameLines) return filled
        filled = next
    }
    return filled
}
