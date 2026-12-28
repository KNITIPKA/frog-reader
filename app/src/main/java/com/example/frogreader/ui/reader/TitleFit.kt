package com.example.frogreader.ui.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.example.frogreader.data.model.ContentElement

/** A title does not get smaller than this, even for a word that then has to be divided. */
private const val MIN_TITLE_SCALE = .5f

/** Larger than the text around it by this much, a paragraph is a title too. */
private const val TITLE_PARAGRAPH_SCALE = 1.3f
private const val MAX_TITLE_CHARS = 400
private const val MAX_FIT_STEPS = 4
private const val FIT_MARGIN = .99f

/** No letter with its spacing is wider, in the size of the font. */
private const val MAX_LETTER_EM = 1.5f

/**
 * A title in letters so large that its longest word is wider than the column would have the word
 * broken at any letter ("Metamorphosi-s"). It becomes smaller instead, all of it.
 */
internal fun TextStyle.fittingTitle(
    element: ContentElement,
    widthPx: Int,
    measurer: TextMeasurer,
    density: Density,
    bookFonts: Map<String, FontFamily>,
    publisherStyles: Boolean,
): TextStyle {
    val text: AnnotatedString = when (element) {
        is ContentElement.Heading -> element.styledText
        is ContentElement.Paragraph -> element.text.takeIf { (element.block?.fontScale ?: 1f) >= TITLE_PARAGRAPH_SCALE }
        else -> null
    } ?: return this
    if (text.isEmpty() || text.length > MAX_TITLE_CHARS || widthPx <= 0 || !fontSize.isSp) return this
    val fontPx = with(density) { fontSize.toPx() }
    if (text.spanStyles.isEmpty() && text.text.longestWord() * fontPx * MAX_LETTER_EM <= widthPx) return this
    var scale = 1f
    var fitted = this
    // Letters are drawn in whole steps of size, so a little smaller may still be the same.
    repeat(MAX_FIT_STEPS) {
        val longest = measurer.measureReader(
            text, fitted, density = density, bookFonts = bookFonts, publisherStyles = publisherStyles,
        ).multiParagraph.minIntrinsicWidth
        if (longest <= widthPx || scale <= MIN_TITLE_SCALE) return fitted
        scale = (scale * widthPx / longest * FIT_MARGIN).coerceAtLeast(MIN_TITLE_SCALE)
        fitted = copy(
            fontSize = fontSize * scale,
            lineHeight = if (lineHeight.isSpecified && lineHeight.isSp) (lineHeight.value * scale).sp else lineHeight,
        )
    }
    return fitted
}

private fun String.longestWord(): Int {
    var longest = 0
    var start = 0
    for (index in 0..length) {
        if (index < length && !this[index].isWhitespace()) continue
        longest = maxOf(longest, index - start)
        start = index + 1
    }
    return longest
}
