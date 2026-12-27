package com.example.frogreader.ui.reader

import com.example.frogreader.data.model.Bookmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderBookmarksTest {
    /** Pages begin at item 0, at item 4, in the middle of item 6 and at item 7. */
    private val pages = ReaderPageIndex(intArrayOf(0, 0, 4, 0, 6, 120, 7, 0))

    @Test fun `a page holds its own items and the paragraph that goes on overleaf`() {
        assertEquals(0..3, pages.itemsOn(0))
        assertEquals(4..6, pages.itemsOn(1))
        assertEquals(6..6, pages.itemsOn(2))
        assertEquals(7..Int.MAX_VALUE, pages.itemsOn(3))
    }

    @Test fun `the bookmark of a page is its first one that still has a place`() {
        val lost = Bookmark("lost", 4, 0, "", 1, orphaned = true)
        val later = Bookmark("later", 6, 0, "", 2)
        val first = Bookmark("first", 5, 0, "", 3)
        assertEquals("first", bookmarkOn(listOf(lost, later, first), pages.itemsOn(1))?.id)
        assertNull(bookmarkOn(listOf(lost, later, first), pages.itemsOn(0)))
    }

    @Test fun `a jump goes to the side where its place lies`() {
        val here = ReaderReturnLocation.Main(10, charOffset = 5)
        val ahead = readerJumpSide(here, ReaderReturnLocation.Main(40), reversed = false)
        val behind = readerJumpSide(here, ReaderReturnLocation.Main(2), reversed = false)
        assertEquals(-ahead, behind)
        assertEquals(-ahead, readerJumpSide(here, ReaderReturnLocation.Main(40), reversed = true))
        assertEquals(ahead, readerJumpSide(here, ReaderReturnLocation.Main(10, charOffset = 90), reversed = false))
    }
}
