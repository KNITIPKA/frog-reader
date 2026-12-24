package com.example.frogreader.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownBundleNoteScopeTest {

    @Test
    fun returnsNullForNonBundleBooks() {
        assertNull(
            resolveMarkdownNoteSlice(
                isMarkdownBundle = false,
                chapterStarts = listOf(0, 10, 25),
                itemCount = 40,
                anchorGlobalIndex = 12,
            ),
        )
    }

    @Test
    fun isolatesExactSliceForEachNoteInVault() {
        val starts = listOf(0, 10, 25)
        val total = 40

        val note0 = resolveMarkdownNoteSlice(true, starts, total, anchorGlobalIndex = 4)!!
        assertEquals(0, note0.chapterIndex)
        assertEquals(0, note0.startIndex)
        assertEquals(10, note0.endIndexExclusive)
        assertEquals(10, note0.itemCount)
        assertEquals(9, note0.lastIndex)

        val note1 = resolveMarkdownNoteSlice(true, starts, total, anchorGlobalIndex = 15)!!
        assertEquals(1, note1.chapterIndex)
        assertEquals(10, note1.startIndex)
        assertEquals(25, note1.endIndexExclusive)
        assertEquals(15, note1.itemCount)
        assertEquals(24, note1.lastIndex)

        val note2 = resolveMarkdownNoteSlice(true, starts, total, anchorGlobalIndex = 39)!!
        assertEquals(2, note2.chapterIndex)
        assertEquals(25, note2.startIndex)
        assertEquals(40, note2.endIndexExclusive)
        assertEquals(15, note2.itemCount)
        assertEquals(39, note2.lastIndex)
    }

    @Test
    fun mapsLocalAndGlobalIndicesAndFractionsWithinNoteOnly() {
        val slice = resolveMarkdownNoteSlice(
            isMarkdownBundle = true,
            chapterStarts = listOf(0, 20, 31),
            itemCount = 50,
            anchorGlobalIndex = 24,
        )!!
        // Note 1 spans [20, 31) -> 11 items (global 20..30)
        assertEquals(0, slice.toLocalIndex(20))
        assertEquals(4, slice.toLocalIndex(24))
        assertEquals(10, slice.toLocalIndex(99))
        assertEquals(20, slice.toGlobalIndex(0))
        assertEquals(25, slice.toGlobalIndex(5))
        assertEquals(30, slice.toGlobalIndex(99))

        assertEquals(0f, slice.fractionForPosition(20f), 0.0001f)
        assertEquals(0.5f, slice.fractionForPosition(25f), 0.0001f)
        assertEquals(1f, slice.fractionForPosition(30f), 0.0001f)

        assertEquals(20, slice.globalIndexForFraction(0f))
        assertEquals(25, slice.globalIndexForFraction(0.5f))
        assertEquals(30, slice.globalIndexForFraction(1f))
    }

    @Test
    fun pagerWindowWithoutAfterPageCapsStrictlyAtRealPageCount() {
        val window = ReaderPagerWindow(
            realPageCount = 4,
            loadingBefore = false,
            completionAfter = false,
            hasAfterPage = false,
        )
        assertEquals(4, window.pageCount)
        assertEquals(0, window.firstContentPage)
        assertEquals(3, window.clampPagerPage(99))
        assertEquals(3, window.contentPage(3))
        assertNull(window.contentPage(4))
    }
}
