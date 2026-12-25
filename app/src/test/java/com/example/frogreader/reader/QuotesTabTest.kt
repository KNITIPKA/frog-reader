package com.example.frogreader.reader

import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.QuoteColor
import com.example.frogreader.ui.profile.quoteForDisplay
import com.example.frogreader.ui.profile.sortedQuotes
import com.example.frogreader.ui.reader.activeQuoteFilter
import com.example.frogreader.ui.reader.quoteFilterColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotesTabTest {
    private fun quote(id: String, item: Int, created: Long, color: QuoteColor = QuoteColor.DEFAULT) =
        Quote(id, "words", 0, created, startItem = item, startChar = 0, endItem = item, endChar = 5, color = color)

    private val quotes = listOf(
        quote("late", 40, 1, QuoteColor.VIOLET), quote("early", 3, 2), quote("middle", 12, 3, QuoteColor.BLUE), quote("middle-end", 12, 4).copy(startChar = 3),
    )

    @Test fun `quotes stand in book order or newest first, and lost ones come last in the book`() {
        val lost = quote("lost", -1, 9).copy(chapterIndex = 0)
        assertEquals(listOf("early", "middle", "middle-end", "late", "lost"), sortedQuotes(quotes + lost, false).map { it.id })
        assertEquals(listOf("lost", "middle-end", "middle", "early", "late"), sortedQuotes(quotes + lost, true).map { it.id })
    }

    @Test fun `the filter offers the colors in use, and nothing while there is one`() {
        assertEquals(listOf(QuoteColor.DEFAULT, QuoteColor.BLUE, QuoteColor.VIOLET), quoteFilterColors(quotes))
        assertTrue(quoteFilterColors(quotes.filter { it.color == QuoteColor.DEFAULT }).isEmpty())
        assertTrue(quoteFilterColors(emptyList()).isEmpty())
    }

    @Test fun `the filter falls back to all when its last quote leaves or changes color`() {
        assertEquals(QuoteColor.BLUE, activeQuoteFilter(QuoteColor.BLUE, quotes))
        assertNull(activeQuoteFilter(QuoteColor.BLUE, quotes.filter { it.id != "middle" }))
        assertNull(activeQuoteFilter(QuoteColor.BLUE, quotes.map { if (it.id == "middle") it.copy(color = QuoteColor.ROSE) else it }))
        // One color is left: its dots are gone, so a filter could not be taken off any more.
        assertNull(activeQuoteFilter(QuoteColor.BLUE, quotes.filter { it.color == QuoteColor.BLUE }))
        assertNull(activeQuoteFilter(null, quotes))
    }

    @Test fun `verse shows its lines one under another with a small gap`() {
        val saved = "Meantime was Neptune moved\n\nwith grief to see\n\nthe Greeks so overmatched"
        val shown = quoteForDisplay(saved)
        assertTrue("No blank line is left", '\n' !in shown.text)
        val lines = shown.paragraphStyles.map { shown.text.substring(it.start, it.end) }
        assertEquals(listOf("Meantime was Neptune moved", " ", "with grief to see", " ", "the Greeks so overmatched"), lines)
        assertEquals("One\nline break stays", quoteForDisplay("One\nline break stays").text)
    }
}
