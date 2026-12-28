package com.example.frogreader.ui.reader

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import com.example.frogreader.data.model.INLINE_IMAGE_ALT_TAG
import com.example.frogreader.data.model.INLINE_IMAGE_TAG
import com.example.frogreader.data.model.INLINE_IMAGE_WIDTH_TAG
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Images that live inside the text flow. One in the middle of a line stands in for a letter and is
 * as high as one. One that has a line to itself (the picture above "CHAPTER XI." inside the same
 * heading) is an illustration and gets the size it has. Both are placeholders in the text, and
 * measurement and rendering build them here.
 */

/** The space an illustration may take: the width of the text and most of the height of the page. */
internal class InlineImageRoom private constructor(val widthPx: Int, val heightPx: Int) {
    companion object {
        fun of(maxWidthPx: Int?, viewportHeightPx: Int?, density: Density): InlineImageRoom? {
            if (maxWidthPx == null || viewportHeightPx == null || maxWidthPx <= 0 || viewportHeightPx <= 0) return null
            val limit = with(density) { ReaderMetrics.maxImageHeight.roundToPx() }
            return InlineImageRoom(maxWidthPx, min(limit, (viewportHeightPx * MAX_PAGE_SHARE).roundToInt()).coerceAtLeast(1))
        }

        private const val MAX_PAGE_SHARE = .8f
    }
}

/** Width and height of the image [mark] of [text], in pixels. */
internal fun inlineImageSizePx(
    text: AnnotatedString,
    mark: AnnotatedString.Range<String>,
    fontSizePx: Float,
    room: InlineImageRoom?,
    publisherStyles: Boolean,
): Pair<Int, Int> {
    val aspect = (imageAspectRatio(mark.item) ?: 1f).coerceAtLeast(0.05f)
    val declaredPx = text.declaredImageWidthEm(mark).takeIf { publisherStyles }?.times(fontSizePx)
    if (room == null || declaredPx == null && !text.hasLineToItself(mark)) {
        val height = fontSizePx.coerceAtLeast(1f) * INLINE_IMAGE_HEIGHT_EM
        return (height / aspect).roundToInt().coerceAtLeast(1) to height.roundToInt().coerceAtLeast(1)
    }
    val wanted = declaredPx ?: naturalImageWidthPx(mark.item, fontSizePx) ?: room.widthPx.toFloat()
    val width = min(min(wanted, room.widthPx.toFloat()), room.heightPx / aspect)
    return width.roundToInt().coerceAtLeast(1) to (width * aspect).roundToInt().coerceAtLeast(1)
}

/** A picture grows with the letters around it: 16 of its pixels are one em, as in a browser. */
internal fun naturalImageWidthPx(path: String, fontSizePx: Float): Float? =
    imageWidthPixels(path)?.let { it / CSS_PIXELS_PER_EM * fontSizePx }

private const val CSS_PIXELS_PER_EM = 16f

internal fun AnnotatedString.declaredImageWidthEm(mark: AnnotatedString.Range<String>): Float? =
    getStringAnnotations(INLINE_IMAGE_WIDTH_TAG, mark.start, mark.end).firstOrNull()?.item?.toFloatOrNull()

private fun AnnotatedString.hasLineToItself(mark: AnnotatedString.Range<String>): Boolean {
    var before = mark.start - 1
    while (before >= 0 && this[before] != '\n' && this[before].isWhitespace()) before--
    var after = mark.end
    while (after < length && this[after] != '\n' && this[after].isWhitespace()) after++
    return (before < 0 || this[before] == '\n') && (after >= length || this[after] == '\n')
}

/** An image of the text and what draws it, in the order of the text. */
internal class InlineImage(val mark: AnnotatedString.Range<String>, val content: InlineTextContent)

internal fun inlineImages(
    text: AnnotatedString,
    fontSizePx: Float,
    invert: Boolean = false,
    room: InlineImageRoom? = null,
    publisherStyles: Boolean = true,
): List<InlineImage> = text.getStringAnnotations(INLINE_IMAGE_TAG, 0, text.length).map { mark ->
    val description = text.getStringAnnotations(INLINE_IMAGE_ALT_TAG, mark.start, mark.end)
        .firstOrNull { it.start == mark.start && it.end == mark.end }?.item
    val (widthPx, heightPx) = inlineImageSizePx(text, mark, fontSizePx, room, publisherStyles)
    val font = fontSizePx.coerceAtLeast(1f)
    // On the baseline, like the capital letter it stands in for.
    val placeholder = Placeholder((widthPx / font).em, (heightPx / font).em, PlaceholderVerticalAlign.AboveBaseline)
    InlineImage(mark, InlineTextContent(placeholder) {
        AsyncImage(
            model = rememberReaderImageRequest(mark.item, widthPx, heightPx),
            contentDescription = description,
            modifier = Modifier
                .fillMaxSize()
                .imageInvertFilter(invert),
            contentScale = ContentScale.Fit,
        )
    })
}
