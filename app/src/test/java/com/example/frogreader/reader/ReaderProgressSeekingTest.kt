package com.example.frogreader.reader

import com.example.frogreader.ui.reader.BookPage
import com.example.frogreader.ui.reader.ReaderBookChapters
import com.example.frogreader.ui.reader.ReaderChapterContexts
import com.example.frogreader.ui.reader.ReaderNavigationPolicy
import com.example.frogreader.ui.reader.readerProgressSeekReached
import com.example.frogreader.ui.reader.readerProgressVisualFraction
import com.example.frogreader.ui.reader.resolveReaderChapterPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderProgressSeekingTest {
    @Test
    fun `captions address the nearest page while the cursor keeps fractional page motion`() {
        val starts = listOf(0, 10, 11, 85, 100)
        val titles = listOf("First", "One page", "Long middle", "Last", "Final page")
        val pages = List(101) { BookPage(emptyList(), firstItemIndex = it) }
        val contexts = ReaderChapterContexts(emptyList(), starts, titles, List(starts.size) { 0 }, 101)
        val chapters = ReaderBookChapters.ofPages(starts, 101) { it }
        for ((livePage, expected) in listOf(9.49f to 9, 9.51f to 10, 10.51f to 11, 10.49f to 10,
            9.49f to 9, 84.51f to 85, 85.49f to 85, 99.51f to 100)) {
            val shown = readerProgressVisualFraction(livePage / 100f)
            val chapter = starts.indexOfLast { it <= expected }
            assertEquals(livePage / 100f, shown, 0f)
            assertEquals(expected, ReaderNavigationPolicy.progressTargetIndex(shown, 0, 100))
            assertEquals(chapter, chapters.indexAt(shown))
            val preview = resolveReaderChapterPreview(shown, true, 101, pages, starts, starts, 101,
                { item -> starts.indexOfLast { it <= item } }, contexts, "Test book", { titles[it] })
            assertEquals(titles[chapter], preview.label)
            val end = (starts.getOrNull(chapter + 1)?.minus(1) ?: 100)
            assertEquals(end - expected, chapters.pagesLeft(chapter, shown))
        }
    }

    @Test
    fun `visual progress clamps invalid input without snapping valid positions`() {
        assertEquals(0.34567f, readerProgressVisualFraction(0.34567f), 0f)
        assertEquals(0f, readerProgressVisualFraction(-1f), 0f)
        assertEquals(1f, readerProgressVisualFraction(2f), 0f)
        assertEquals(0f, readerProgressVisualFraction(Float.NaN), 0f)
        assertEquals(0f, readerProgressVisualFraction(Float.POSITIVE_INFINITY), 0f)
    }

    @Test
    fun `nearby short chapter seek holds its preview until the exact destination is reached`() {
        assertFalse(readerProgressSeekReached(100f / 201f, 101f / 201f, 202))
        assertTrue(readerProgressSeekReached(101f / 201f, 101f / 201f, 202))
        assertFalse(readerProgressSeekReached(100f / 9999f, 101f / 9999f, 10000))
        assertTrue(readerProgressSeekReached(101.1f / 9999f, 101f / 9999f, 10000))
    }
}
