package com.example.frogreader.data

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.ReadingProgress
import com.example.frogreader.data.model.anchorText
import com.example.frogreader.data.parser.TextBookParser
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TxtPositionsTest {
    @get:Rule val folder = TemporaryFolder()

    private val sentence = "他站在窗前，望着远处的山峦，心中涌起一阵难以言说的惆怅。"
    private val novel = (1..3).joinToString("\n") { chapter ->
        "第${chapter}章 风起\n" + (1..40).joinToString("\n") { "　　“$chapter-$it”$sentence" }
    }

    private fun moved(text: String, book: Book, cover: Int = 0): Pair<Book, List<String?>> {
        val file = folder.newFile("${System.nanoTime()}.txt").apply { writeText(text) }
        val content = TextBookParser.parseContent(file, BookFormat.TXT)
        val texts = List<String?>(cover) { null } + content.chapters.flatMap { chapter -> chapter.elements.map { it.anchorText() } }
        return TxtPositions(TextBookParser.readText(file), content, cover).remap(book) to texts
    }

    private fun book(vararg quotes: Quote, bookmarks: List<Bookmark> = emptyList(), progress: ReadingProgress = ReadingProgress()) =
        Book(id = "b", title = "B", format = BookFormat.TXT, addedAtMillis = 1, quotes = quotes.toList(), bookmarks = bookmarks, progress = progress)

    private fun quoteOf(old: List<String>, item: Int, words: String, cover: Int = 0): Quote {
        val at = old[item].indexOf(words)
        check(at >= 0)
        return Quote("q", words, 0, 1, startItem = item + cover, startChar = at, endItem = item + cover, endChar = at + words.length)
    }

    private fun highlighted(quote: Quote, texts: List<String?>): String = (quote.startItem..quote.endItem).joinToString("\n") { item ->
        val text = texts[item].orEmpty()
        text.substring(if (item == quote.startItem) quote.startChar else 0, if (item == quote.endItem) quote.endChar else text.length)
    }

    @Test fun `a quote in a book that was one paragraph finds its own paragraph`() {
        val old = TxtPositions.legacyParagraphs(novel)
        assertEquals(1, old.size)
        for (cover in 0..1) {
            val (book, texts) = moved(novel, book(quoteOf(old, 0, "“2-17”$sentence", cover)), cover)
            val quote = book.quotes.single()
            assertEquals("“2-17”$sentence", highlighted(quote, texts))
            assertEquals(1, quote.chapterIndex)
        }
    }

    @Test fun `a quote over several lines keeps both ends`() {
        val words = "“1-3”$sentence\n　　“1-4”他站在"
        val (book, texts) = moved(novel, book(quoteOf(TxtPositions.legacyParagraphs(novel), 0, words)))
        assertEquals("“1-3”$sentence\n“1-4”他站在", highlighted(book.quotes.single(), texts))
    }

    @Test fun `the reading place survives with a character or only with a share`() {
        val old = TxtPositions.legacyParagraphs(novel).single()
        val at = old.indexOf("“3-5”")
        val exact = ReadingProgress(fraction = .1f, scrollOffset = 9_000, documentLocation = DocumentLocation.Reflowable(0, 0, at))
        val (book, texts) = moved(novel, book(progress = exact))
        assertEquals("“3-5”$sentence", texts[book.progress.elementIndex])
        assertEquals(2, book.progress.chapterIndex)
        assertEquals(0, book.progress.scrollOffset)
        assertEquals(book.progress.elementIndex, (book.progress.documentLocation as DocumentLocation.Reflowable).elementIndex)

        val (rough, _) = moved(novel, book(progress = ReadingProgress(fraction = .5f, scrollOffset = 9_000)))
        assertEquals(texts.size / 2f, rough.progress.elementIndex.toFloat(), 2f)
    }

    @Test fun `ordinary paragraphs keep every place exactly`() {
        val text = (1..9).joinToString("\n\n") { "Paragraph number $it says a few words." }
        val book = book(
            quoteOf(TxtPositions.legacyParagraphs(text), 6, "number 7 says"),
            bookmarks = listOf(Bookmark("m", 4, 0, "Paragraph number 5", 1)),
            progress = ReadingProgress(elementIndex = 5, scrollOffset = 31, fraction = .6f),
        )
        val (same, _) = moved(text, book)
        assertEquals(book.quotes, same.quotes)
        assertEquals(book.bookmarks, same.bookmarks)
        assertEquals(5 to 31, same.progress.elementIndex to same.progress.scrollOffset)
    }

    @Test fun `lines joined from wrapped prose keep the words of a quote`() {
        val wrapped = ("It was the best of times, it was the worst of times, it was the age\n" +
            "of wisdom, it was the age of foolishness, it was the epoch of belief,\n" +
            "it was the epoch of incredulity, it was the season of Light, it was\nthe season of Darkness.\n\n").repeat(3)
        val old = TxtPositions.legacyParagraphs(wrapped)
        val (book, texts) = moved(wrapped, book(quoteOf(old, 1, "it was the age\nof wisdom")))
        assertEquals("it was the age of wisdom", highlighted(book.quotes.single(), texts))
        assertEquals(1, book.quotes.single().startItem)
    }

    @Test fun `a quote saved from garbled text loses its place but not its words`() {
        val (book, _) = moved(novel, book(Quote("q", "ЛыХѕФЪґ°З°", 0, 1, startItem = 0, startChar = 3, endItem = 0, endChar = 12)))
        assertEquals("ЛыХѕФЪґ°З°", book.quotes.single().text)
        assertEquals(-1, book.quotes.single().startItem)
    }
}
