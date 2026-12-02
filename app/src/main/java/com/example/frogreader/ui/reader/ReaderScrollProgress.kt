package com.example.frogreader.ui.reader

/** Completion/last-item visibility derived from the scroll reader's viewport. */
internal data class ReaderScrollCompletionState(
    val lastPage: Boolean,
    val completion: Boolean,
)

/**
 * Computes continuous scroll progress in `0f..(contentItemCount - 1)` at the
 * content-start reference line (`offset == 0`, matching `firstVisibleItemIndex`
 * and `LazyListState.scrollToItem`).
 *
 * `LazyListLayoutInfo.visibleItemsInfo` also includes items that have already
 * scrolled above `offset == 0` into `beforeContentPadding`. Skipping those
 * prevents the progress slider from freezing across the top padding, jumping
 * over short items, delaying on direction reversal, or snapping back after a
 * scrubber seek.
 */
internal fun scrollProgressItemPosition(
    visibleCount: Int,
    indexAt: (Int) -> Int,
    offsetAt: (Int) -> Int,
    sizeAt: (Int) -> Int,
    contentItemCount: Int,
    itemSpacing: Int = 0,
): Float? {
    if (visibleCount <= 0 || contentItemCount <= 0) return null
    val lastContentIndex = contentItemCount - 1
    val spacing = itemSpacing.coerceAtLeast(0)
    var sawFooterPastTop = false
    var lastScrolledBookIndex: Int? = null
    for (i in 0 until visibleCount) {
        val index = indexAt(i)
        val size = sizeAt(i)
        if (size <= 0) continue
        val offset = offsetAt(i)
        val step = (size + spacing).coerceAtLeast(1)
        if (index >= contentItemCount) {
            if (offset + step > 0) sawFooterPastTop = true
            continue
        }
        if (offset + step > 0) {
            val fraction = ((-offset).toFloat() / step).coerceIn(0f, 1f)
            return (index + fraction).coerceIn(0f, lastContentIndex.toFloat())
        }
        lastScrolledBookIndex = index
    }
    if (sawFooterPastTop) return lastContentIndex.toFloat()
    val fallbackIndex = lastScrolledBookIndex ?: return null
    return (fallbackIndex + 1).coerceIn(0, lastContentIndex).toFloat()
}

/**
 * Derives whether the scroll reader is currently viewing the last book item or
 * the trailing completion screen. Leaving the completion item by scrolling back
 * up clears [ReaderScrollCompletionState.completion] immediately so the reader
 * is never trapped on the review screen.
 */
internal fun scrollCompletionState(
    firstVisibleItemIndex: Int,
    contentItemCount: Int,
    globalCoordinatesReady: Boolean,
): ReaderScrollCompletionState {
    if (!globalCoordinatesReady || contentItemCount <= 0) {
        return ReaderScrollCompletionState(lastPage = false, completion = false)
    }
    val completion = firstVisibleItemIndex >= contentItemCount
    val lastPage = !completion && firstVisibleItemIndex == contentItemCount - 1
    return ReaderScrollCompletionState(lastPage = lastPage, completion = completion)
}
