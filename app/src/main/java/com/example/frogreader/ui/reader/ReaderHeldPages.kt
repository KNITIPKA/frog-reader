package com.example.frogreader.ui.reader

/**
 * The last complete count of pages. Another font size, margin or spacing throws the count away for as long as the book
 * is laid out again; until the new one is whole, places are still numbered by this one. [items] is what was counted:
 * the whole book, or one note of a vault.
 */
internal class ReaderHeldPages(val index: ReaderPageIndex, val items: IntRange) {
    fun pageAt(place: ReaderReturnLocation.Main): Int = index.pageAt(place.flatItemIndex, place.charOffset ?: 0)

    fun counter(place: ReaderReturnLocation.Main, chapterStarts: List<Int>): PageCounterInfo? =
        if (place.flatItemIndex in items) index.counter(pageAt(place), chapterStarts) else null

    companion object {
        fun of(pages: List<BookPage>, items: IntRange) = ReaderHeldPages(
            ReaderPageIndex(IntArray(pages.size * 2) { pages[it / 2].run { if (it % 2 == 0) firstItemIndex else firstCharOffset } }), items,
        )
    }
}
