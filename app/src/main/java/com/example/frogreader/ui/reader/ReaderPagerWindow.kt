package com.example.frogreader.ui.reader

/** Maps real pages to a pager with optional loading before and one destination after. */
internal class ReaderPagerWindow(
    val realPageCount: Int,
    val loadingBefore: Boolean,
    val completionAfter: Boolean,
    val hasAfterPage: Boolean = true,
) {
    init { require(realPageCount > 0) }

    val firstContentPage: Int = if (loadingBefore) 1 else 0
    val afterPage: Int = firstContentPage + realPageCount
    val pageCount: Int = if (hasAfterPage) afterPage + 1 else firstContentPage + realPageCount

    fun contentPage(pagerPage: Int): Int? = (pagerPage - firstContentPage)
        .takeIf { it in 0 until realPageCount }

    fun pagerPage(contentPage: Int): Int {
        require(contentPage in 0 until realPageCount)
        return contentPage + firstContentPage
    }

    fun clampPagerPage(page: Int): Int = page.coerceIn(0, pageCount - 1)
}

/**
 * The window of one layout on screen. When the book changes its source underneath, the same pages stay in view
 * until the new layout arrives. They must keep the numbering they were shown with: without the page in front of
 * them, the very same pager position would suddenly mean the next page of text.
 */
internal class HeldPagerWindow {
    private var shown: ReaderPagerWindow? = null

    fun current(latest: ReaderPagerWindow, sourceMatches: Boolean): ReaderPagerWindow =
        shown?.takeUnless { sourceMatches } ?: latest.also { shown = it }
}

/**
 * The pages on screen. A new layout waits for the finger and the turn it started: replacing the pager under them
 * would cut the turn short. It also waits when the reader has already left the part it covers ([leftBehind]):
 * it would open at its own edge, the beginning or the end of a chapter.
 */
internal class PaginationOnScreen {
    private var shown: ReaderViewModel.PaginationHolder? = null

    fun current(
        latest: ReaderViewModel.PaginationHolder?,
        turning: Boolean,
        leftBehind: (before: ReaderViewModel.PaginationHolder, latest: ReaderViewModel.PaginationHolder) -> Boolean = { _, _ -> false },
    ): ReaderViewModel.PaginationHolder? {
        val before = shown
        if (before != null && latest != null && before !== latest && (turning || leftBehind(before, latest))) return before
        shown = latest
        return latest
    }
}

/** A locally complete range can address whitespace leaves that do not draw a page part. */
internal fun preparedPagesContainLocation(
    pages: List<BookPage>,
    location: ReaderReturnLocation.Main,
    sourceRange: IntRange?,
    rangeComplete: Boolean,
): Boolean = paginationContainsLocation(pages, location) ||
    rangeComplete && sourceRange?.contains(location.flatItemIndex) == true

/** Whether [place] is on this very page, which may begin before it. */
internal fun pageHoldsPlace(
    pages: List<BookPage>, page: Int, place: ReaderReturnLocation.Main, sourceRange: IntRange?, rangeComplete: Boolean,
): Boolean = preparedPagesContainLocation(pages, place, sourceRange, rangeComplete) &&
    ReaderNavigationPolicy.pageIndexForLocation(pages, place) == page

internal fun ReaderPageIndex.seekPage(
    lastItem: Int,
    target: Int?,
    fraction: Float?,
    position: ReaderReturnLocation.Main?,
    completion: Boolean,
): Int? = when {
    completion -> size - 1
    position != null -> pageAt(position.flatItemIndex, position.charOffset ?: 0)
    target != null -> pageAt(target, Int.MAX_VALUE)
    fraction != null -> pageAt(ReaderNavigationPolicy.progressTargetIndex(fraction, 0, lastItem))
    else -> null
}
