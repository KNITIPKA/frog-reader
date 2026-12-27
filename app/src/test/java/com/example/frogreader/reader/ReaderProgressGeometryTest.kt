package com.example.frogreader.reader

import com.example.frogreader.ui.reader.ReaderBookChapters
import com.example.frogreader.ui.reader.ReaderLinePlace
import com.example.frogreader.ui.reader.ReaderProgressRail
import com.example.frogreader.ui.reader.readerLineJumps
import com.example.frogreader.ui.reader.ReaderPageTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderProgressGeometryTest {
    /** One item on every page. */
    private fun pages(count: Int, vararg starts: Int) = ReaderBookChapters.ofPages(starts.toList(), count) { it }

    @Test
    fun `the line of a chapter is empty on its first page and full on its last`() {
        val chapters = pages(202, 0, 100, 111)
        for ((index, first, last) in listOf(Triple(0, 0, 99), Triple(1, 100, 110), Triple(2, 111, 201))) {
            for (page in first..last) {
                val fraction = page / 201f
                assertEquals(index, chapters.indexAt(fraction))
                assertEquals((page - first).toFloat() / (last - first), chapters.within(index, fraction), 0.0001f)
                assertEquals(last - page, chapters.pagesLeft(index, fraction))
            }
        }
    }

    @Test
    fun `every place on the line of a chapter stays in that chapter`() {
        for (chapters in listOf(pages(900, 0, 7, 8, 300, 899), ReaderBookChapters.ofFractions(listOf(0, 3, 4, 90)) { it / 100f })) {
            for (index in 0 until chapters.size) for (step in 0..100) {
                val place = chapters.inBook(index, step / 100f)
                assertEquals(index, chapters.indexAt(place))
                if (chapters.end(index) > chapters.start(index)) assertEquals(step / 100f, chapters.within(index, place), 0.002f)
            }
        }
    }

    @Test
    fun `a chapter of one page has been seen whole`() {
        val chapters = pages(10, 0, 4, 5)
        assertEquals(1f, chapters.within(1, 4 / 9f), 0f)
        assertEquals(0, chapters.pagesLeft(1, 4 / 9f))
        assertEquals(1f, pages(1, 0).within(0, 0f), 0f)
    }

    @Test
    fun `half a turn into the next chapter the line changes together with the name`() {
        val chapters = pages(101, 0, 50)
        assertEquals(0, chapters.indexAt(49.49f / 100))
        assertEquals(1f, chapters.within(0, 49.49f / 100), 0f)
        assertEquals(1, chapters.indexAt(49.51f / 100))
        assertEquals(0f, chapters.within(1, 49.51f / 100), 0f)
    }

    @Test
    fun `chapters sharing a page give it to the last of them`() {
        val chapters = ReaderBookChapters.ofPages(listOf(0, 10, 11, 12, 40), 5) { item -> listOf(0, 9, 12, 20, 30).indexOfFirst { it >= item } }
        assertEquals(2, chapters.size)
        assertEquals(12, chapters.item(1))
        assertEquals(12, chapters.item(chapters.indexOfItem(35)))
        assertEquals(1, chapters.pagesLeft(0, 0f))
    }

    @Test
    fun `broken anchors and a book without chapters are one line`() {
        val broken = ReaderBookChapters.ofFractions(listOf(0, 1, 2, 3, 4)) { listOf(Float.NaN, .7f, .3f, .3f, 2f)[it] }
        assertEquals(2, broken.size)
        assertEquals(0f, broken.start(0), 0f)
        assertEquals(1f, broken.end(1), 0f)
        assertEquals(0, broken.indexAt(Float.NaN))
        val none = ReaderBookChapters.ofFractions(emptyList()) { 0f }
        assertEquals(1, none.size)
        assertEquals(.4f, none.within(0, .4f), 0f)
        assertNull(none.pagesLeft(0, .4f))
    }

    @Test
    fun `the knob stays on the line and nothing sticks out beside it at the ends`() {
        val start = ReaderProgressRail.of(300f, 0f)
        assertEquals(2f, start.knob, 0f)
        assertEquals(start.knob, start.lineStart, 0f)
        assertEquals(300f, start.lineEnd, 0f)
        val end = ReaderProgressRail.of(300f, 1f)
        assertEquals(298f, end.knob, 0f)
        assertEquals(end.knob, end.lineEnd, 0f)
        assertEquals(0f, end.lineStart, 0f)
    }

    @Test
    fun `the knob never moves backwards`() {
        var previous = -1f
        for (step in 0..10_000) {
            val knob = ReaderProgressRail.of(379f, step / 10_000f).knob
            assertTrue(knob > previous)
            previous = knob
        }
    }

    @Test
    fun `the line goes along with every page of a chapter and gives way to the line of the next one`() {
        val chapters = pages(21, 0, 10, 15, 16)
        fun line(place: Float) = chapters.alongTurn(chapters.turnAt(place / 20f)!!)
        fun assertLine(part: Float, place: Float) = line(place).let {
            assertEquals(part, it.part, .001f)
            assertEquals(0f, it.change, 0f)
        }
        assertLine(0f, 0f)
        assertLine(.5f, 4.5f)
        assertLine(1f, 9f)
        assertLine(0f, 10f)
        val between = line(9.25f)
        assertEquals(1f, between.part, .001f)
        assertEquals(0f, between.next, .001f)
        assertEquals(.25f, between.change, .001f)
        assertEquals(1f, between.shown, .001f)
        assertEquals(0f, line(9.75f).shown, .001f)
        // A chapter of one page is full like the end of the one before it: nothing changes.
        assertLine(1f, 14.5f)
        assertLine(1f, 20f)
        for (page in 0..20) assertEquals("page $page", 0f, line(page.toFloat()).change, 0f)
    }

    @Test
    fun `a page is never taken for a turn in a very long book`() {
        val chapters = pages(20_000, 0, 9_000)
        for (page in 0 until 20_000) assertEquals("page $page", 0f, chapters.turnAt(page / 19_999f)!!.turned, 0f)
    }

    @Test
    fun `before pages are counted the line follows the places of the text`() {
        val chapters = ReaderBookChapters.ofFractions(listOf(0, 50)) { it / 100f }
        assertNull(chapters.turnAt(.3f))
        assertEquals(.4f, chapters.alongTurn(ReaderPageTurn(.1f, .3f, .5f)).part, .01f)
        val between = chapters.alongTurn(ReaderPageTurn(.4f, .5f, .5f))
        assertEquals(0f, between.next, .001f)
        assertEquals(.5f, between.change, 0f)
    }

    @Test
    fun `turning a page is not a jump, however short the chapter`() {
        val chapters = pages(30, 0, 5, 10)
        fun at(place: Float, seeking: Boolean = false, wholeBook: Boolean = false, held: Boolean = false) = ReaderLinePlace(
            chapters, wholeBook, chapters.indexAt(place / 29f), place / 29f, chapters.alongTurn(chapters.turnAt(place / 29f)!!).shown, true, held, seeking,
        )
        assertFalse(readerLineJumps(at(2f), at(2.3f)))
        assertFalse(readerLineJumps(at(4.4f), at(4.7f)))
        assertTrue(readerLineJumps(at(2f), at(3f)))
        assertTrue(readerLineJumps(at(2f), at(5f, seeking = true)))
        assertTrue(readerLineJumps(at(5f, seeking = true), at(4.8f)))
        assertTrue(readerLineJumps(at(2f), at(2f, wholeBook = true)))
        assertTrue(readerLineJumps(at(2.3f, held = true), at(2f)))
    }
}
