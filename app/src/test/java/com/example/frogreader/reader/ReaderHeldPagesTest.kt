package com.example.frogreader.reader

import com.example.frogreader.ui.reader.BookPage
import com.example.frogreader.ui.reader.ReaderHeldPages
import com.example.frogreader.ui.reader.ReaderReturnLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderHeldPagesTest {
    /** Chapters begin at items 0 and 4; the paragraph 2 runs over three pages. */
    private val pages = listOf(0 to 0, 2 to 0, 2 to 300, 2 to 600, 4 to 0, 6 to 0)
        .map { (item, char) -> BookPage(emptyList(), item, char) }
    private val held = ReaderHeldPages.of(pages, 0..7)

    private fun page(item: Int, char: Int = 0) = held.pageAt(ReaderReturnLocation.Main(item, charOffset = char))

    @Test
    fun `a place keeps its number while the book is counted again`() {
        assertEquals(1, page(2))
        assertEquals(2, page(2, 300))
        // The new layout may begin its page a little before or after the old one.
        assertEquals(2, page(2, 450))
        assertEquals(3, page(3))
        assertEquals(5, page(7))
    }

    @Test
    fun `pages left in the chapter are counted too`() {
        val counter = requireNotNull(held.counter(ReaderReturnLocation.Main(2, charOffset = 320), listOf(0, 4)))
        assertEquals(3, counter.currentPage)
        assertEquals(6, counter.totalPages)
        assertEquals(1, counter.pagesLeftInChapter)
    }

    @Test
    fun `the count of one note says nothing about another`() {
        assertNull(ReaderHeldPages.of(pages, 0..7).counter(ReaderReturnLocation.Main(8), listOf(0, 8)))
    }
}
