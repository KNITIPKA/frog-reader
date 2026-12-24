package com.example.frogreader.data

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.Chapter
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.anchorText
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Another edition of the same book: what was saved must open at the same words, or nowhere. */
class PassageFinderTest {
    private fun content(vararg chapters: List<String>) = BookContent(chapters.map { texts ->
        Chapter(null, texts.map { ContentElement.Paragraph(AnnotatedString(it)) })
    })

    /** The words a found place covers, element by element. */
    private fun BookContent.at(place: PassageFinder.Place): String {
        val texts = chapters.flatMap { it.elements }.map { it.anchorText().orEmpty() }
        return (place.startItem..place.endItem).joinToString("|") { item ->
            texts[item].substring(if (item == place.startItem) place.startChar else 0,
                if (item == place.endItem) place.endChar else texts[item].length)
        }
    }

    private fun find(content: BookContent, text: String, near: Int = 0) =
        PassageFinder(content).findText(text, near)?.let { content.at(it) }

    @Test fun `typography of another publisher does not matter`() {
        val book = content(listOf("Вступление.", "Он сказал: «Всё   сме\u00ADша\u00ADлось — в до\u0301ме».  И ушёл."))
        assertEquals("«Всё   сме\u00ADша\u00ADлось — в до\u0301ме»", find(book, "\"Все смешалось - в доме\""))
    }

    @Test fun `only the signs that were selected are highlighted`() {
        val book = content(listOf("Fear is the mind-killer, he said."))
        assertEquals("Fear is the mind-killer", find(book, "Fear is the mind-killer"))
        assertEquals("he said.", find(book, "he said."))
    }

    @Test fun `a quote over two paragraphs is found, even split at another place`() {
        val old = "I must not fear.\n\nFear is the mind-killer."
        assertEquals("I must not fear.|Fear is the mind-killer.", find(content(listOf("x"), listOf("I must not fear.", "Fear is the mind-killer.")), old))
        assertEquals("I must not fear. Fear is the mind-killer.", find(content(listOf("I must not fear. Fear is the mind-killer.")), old))
    }

    @Test fun `the nearest of equal passages wins`() {
        val book = content(List(9) { if (it % 4 == 0) "So it goes." else "Paragraph $it" })
        val finder = PassageFinder(book)
        assertEquals(0, finder.findText("So it goes.", 1)?.startItem)
        assertEquals(4, finder.findText("So it goes.", 5)?.startItem)
        assertEquals(8, finder.findText("So it goes.", 900)?.startItem)
    }

    @Test fun `a short word is not found inside another one`() {
        assertNull(find(content(listOf("The start of the party.")), "art"))
        assertEquals("art", find(content(listOf("The start of art.")), "art"))
    }

    @Test fun `a corrected word and a footnote mark inside a long passage are forgiven`() {
        val old = "It is a truth universally acknowledged that a single man in posession of a good fortune must be in want of a wife"
        val new = "It is a truth universally acknowledged that a single man in possession [12] of a good fortune must be in want of a wife"
        assertEquals(new, find(content(listOf("One.", "$new. However little known.")), old))
    }

    @Test fun `another translation is not guessed`() {
        assertNull(find(content(listOf("All families that are happy resemble each other, in their happiness and their quiet evenings at home.")),
            "Happy families are all alike; every unhappy family is unhappy in its own way, and nothing can be done about it by anyone."))
        assertNull(find(content(emptyList()), "anything"))
        assertNull(find(content(listOf("text")), "***"))
    }

    @Test fun `a book moves with its cover and says honestly what was lost`() {
        val finder = PassageFinder(content(listOf("One", "New preface."), listOf("Two", "Beta paragraph has “several” words.", "Alpha.")))
        val book = Book("a", "A", format = BookFormat.EPUB, addedAtMillis = 1, progress = ReadingProgress(elementIndex = 3, fraction = .5f, totalPages = 9),
            quotes = listOf(
                Quote("found", "Beta paragraph", 0, 1, startItem = 1, startChar = 0, endItem = 1, endChar = 14, note = "mine"),
                Quote("lost", "Cut from this edition", 0, 1, startItem = 2, startChar = 0, endItem = 2, endChar = 9, note = "kept"),
            ),
            bookmarks = listOf(Bookmark("found", 1, 0, "Beta paragraph has \"several\" words.", 1), Bookmark("empty", 1, 0, "", 1)))
        val moved = book.movedTo(finder, pdf = false, coverItems = 1)
        val (found, lost) = moved.quotes
        assertEquals(listOf(4, 0, 4, 14), listOf(found.startItem, found.startChar, found.endItem, found.endChar))
        assertEquals(1, found.chapterIndex)
        assertEquals("mine", found.note)
        assertEquals(-1, lost.startItem)
        assertEquals("Cut from this edition" to "kept", lost.text to lost.note)
        assertEquals(4, moved.bookmarks[0].flatIndex)
        assertFalse(moved.bookmarks[0].orphaned)
        assertTrue(moved.bookmarks[1].orphaned)
        assertEquals(.5f, moved.progress.fraction)
        assertEquals(PassagesFound(1, 1), moved.passagesWithPlace)
    }

    @Test fun `a place found again after a PDF loses its rectangles`() {
        val finder = PassageFinder(content(listOf("Some text of the book.")))
        val book = Book("a", "A", format = BookFormat.PDF, addedAtMillis = 1, progress = ReadingProgress(fraction = .4f),
            quotes = listOf(Quote("q", "text of the", 0, 1, documentLocation = com.example.frogreader.data.model.DocumentLocation.Pdf(3))))
        val quote = book.movedTo(finder, pdf = true).quotes.single()
        assertEquals(0, quote.startItem)
        assertNull(quote.documentLocation)
        assertTrue(quote.pdfSelection.isEmpty())
        assertEquals(-1, book.movedTo(null, pdf = true).quotes.single().startItem)
    }
}
