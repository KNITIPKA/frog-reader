package com.example.frogreader.ui.reader

import com.example.frogreader.data.model.ContentElement
import kotlin.math.floor

internal data class ReaderPagedProgress(
    val ordinal: Float?,
    val itemPosition: Float,
    val itemIndex: Int,
    val pagesLeftInChapter: Int?,
    /** Where the reader is, to the character. */
    val place: ReaderReturnLocation.Main,
    /** The same by the last complete count, while the pages have no numbers of their own. */
    val heldOrdinal: Float? = null,
    /** The turn in progress, in positions of items. */
    val turn: ReaderPageTurn = ReaderPageTurn(itemPosition, itemPosition, 0f),
)

/** Between page starts, keep the progress marker in step with the rendered turn. */
internal inline fun interpolatePagePosition(page: Float, positionAt: (Int) -> Float): Float {
    val start = floor(page).toInt()
    val fraction = page - start
    val from = positionAt(start)
    return if (fraction == 0f) from else from + (positionAt(start + 1) - from) * fraction
}

/** Pages split inside the same paragraph or table still have distinct source positions. */
internal fun BookPage.progressItemPosition(): Float {
    val part = parts.firstOrNull()?.takeIf { it.itemIndex == firstItemIndex }
    val fraction = when (val element = part?.element) {
        is ContentElement.Paragraph -> firstCharOffset.toFloat() / element.text.length.coerceAtLeast(1)
        is ContentElement.Heading -> firstCharOffset.toFloat() / element.styledText.length.coerceAtLeast(1)
        is ContentElement.Table -> part.rowStart.toFloat() / element.rows.size.coerceAtLeast(1)
        else -> 0f
    }
    return firstItemIndex + fraction.coerceIn(0f, 1f)
}

/** A local window can report the count once it includes the end of this chapter. */
internal fun pagesLeftInPreparedChapter(
    page: Int,
    chapterLastPage: Int,
    windowLastPage: Int,
    preparedThroughItem: Int?,
    chapterEndExclusive: Int?,
): Int? = (chapterLastPage - page).takeIf {
    chapterLastPage < windowLastPage ||
        preparedThroughItem != null && chapterEndExclusive != null && preparedThroughItem >= chapterEndExclusive - 1
}
