package com.example.frogreader.data

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.TXT_LAYOUT
import com.example.frogreader.data.model.TXT_LAYOUT_KEY
import com.example.frogreader.data.model.anchorText

/**
 * Carries saved places of a TXT book from the first way of splitting it to the current one.
 *
 * Paragraphs used to be parted by blank lines only, so a novel without them was one paragraph.
 * Both ways keep every visible character in order and differ in white space and in hyphens at
 * line ends, so a place is the number of visible characters before it.
 */
internal class TxtPositions(text: String, content: BookContent, private val coverItems: Int) {
    private val old = Side(legacyParagraphs(text))
    private val new = Side(content.chapters.flatMap { chapter -> chapter.elements.map { it.anchorText().orEmpty() } })
    private val chapterStarts = content.chapters.runningFold(0) { start, chapter -> start + chapter.elements.size }.dropLast(1)
    private val finder by lazy { PassageFinder(content) }

    private data class Place(val item: Int, val char: Int)

    private class Side(val texts: List<String>) {
        /** Visible characters before each element, and in all of them. */
        val starts = IntArray(texts.size + 1).also { starts ->
            texts.forEachIndexed { index, text -> starts[index + 1] = starts[index] + text.count(::isVisible) }
        }
        val total: Int get() = starts.last()

        fun ordinal(item: Int, char: Int): Int {
            val text = texts[item]
            return starts[item] + (0 until char.coerceIn(0, text.length)).count { isVisible(text[it]) }
        }

        fun place(ordinal: Int): Place {
            val at = ordinal.coerceIn(0, (total - 1).coerceAtLeast(0))
            // The last element that starts here is the one holding text; gaps share its number.
            var low = 0
            var high = texts.lastIndex
            while (low < high) {
                val middle = (low + high + 1) ushr 1
                if (starts[middle] <= at) low = middle else high = middle - 1
            }
            var left = at - starts[low]
            val char = texts[low].indices.firstOrNull { isVisible(texts[low][it]) && left-- == 0 } ?: 0
            return Place(low, char)
        }
    }

    fun remap(book: Book): Book {
        if (old.texts.isEmpty() || new.texts.isEmpty()) return book
        return book.copy(
            progress = progress(book),
            bookmarks = book.bookmarks.map { bookmark ->
                val item = bookmark.flatIndex - coverItems
                if (bookmark.orphaned || item !in old.texts.indices) return@map bookmark
                val saved = bookmark.documentLocation as? DocumentLocation.Reflowable
                val place = new.place(old.ordinal(item, saved?.charOffset ?: 0))
                bookmark.copy(
                    flatIndex = place.item + coverItems, chapterIndex = chapterOf(place.item),
                    documentLocation = saved?.at(place, scrollOffset = 0),
                )
            },
            quotes = book.quotes.map(::quote),
        )
    }

    private fun progress(book: Book) = book.progress.let { progress ->
        val item = progress.elementIndex - coverItems
        if (item !in old.texts.indices) return@let progress
        val saved = progress.documentLocation as? DocumentLocation.Reflowable
        val char = saved?.takeIf { it.elementIndex == progress.elementIndex }?.charOffset ?: 0
        val start = old.starts[item]
        val end = old.starts[item + 1]
        val whole = new.place(start).let { it.char == firstVisible(it.item) && new.starts[it.item + 1] == end }
        // Pixels into a paragraph that no longer exists say nothing, but the share of the book does.
        val ordinal = if (whole || char > 0 || progress.scrollOffset <= 0) old.ordinal(item, char)
        else (old.total * progress.fraction.toDouble()).toInt().coerceIn(start, (end - 1).coerceAtLeast(start))
        val place = new.place(ordinal)
        val scroll = if (whole) progress.scrollOffset else 0
        progress.copy(
            chapterIndex = chapterOf(place.item), elementIndex = place.item + coverItems, scrollOffset = scroll,
            pagesLeftInChapter = -1, totalPages = 0, documentLocation = saved?.at(place, scroll),
        )
    }

    private fun quote(quote: Quote): Quote {
        val from = quote.startItem - coverItems
        val to = quote.endItem - coverItems
        if (from !in old.texts.indices || to !in old.texts.indices) return quote
        val start = new.place(old.ordinal(from, quote.startChar))
        val end = new.place(old.ordinal(to, quote.endChar) - 1)
        val words = quote.text.filter(::isVisible)
        if (textBetween(start, end) == words) return quote.at(start, end.copy(char = end.char + 1))
        // Saved while the file was read in a wrong encoding, or edited since.
        val found = finder.findText(quote.text, start.item) ?: return quote.withoutPlace()
        return quote.at(Place(found.startItem, found.startChar), Place(found.endItem, found.endChar))
    }

    private fun Quote.at(start: Place, end: Place) = copy(
        chapterIndex = chapterOf(start.item),
        startItem = start.item + coverItems, startChar = start.char,
        endItem = end.item + coverItems, endChar = end.char,
        documentLocation = (documentLocation as? DocumentLocation.Reflowable)?.at(start, scrollOffset = 0),
    )

    private fun DocumentLocation.Reflowable.at(place: Place, scrollOffset: Int) = copy(
        chapterIndex = chapterOf(place.item), elementIndex = place.item + coverItems,
        charOffset = place.char, scrollOffset = scrollOffset,
    )

    private fun textBetween(start: Place, end: Place): String = buildString {
        for (item in start.item..end.item) {
            val text = new.texts[item]
            val first = if (item == start.item) start.char else 0
            val last = if (item == end.item) end.char else text.lastIndex
            for (at in first..last) if (isVisible(text[at])) append(text[at])
        }
    }

    private fun firstVisible(item: Int) = new.texts[item].indexOfFirst(::isVisible).coerceAtLeast(0)

    private fun chapterOf(item: Int): Int = chapterStarts.indexOfLast { it <= item }.coerceAtLeast(0)

    companion object {
        private fun isVisible(char: Char) = !char.isWhitespace() && !char.isISOControl() &&
            char != '-' && char != '\uFEFF' && char != '\u200B' && char != '\u2060'

        internal fun legacyParagraphs(text: String): List<String> {
            val paragraphs = ArrayList<String>()
            val current = StringBuilder()
            fun close() {
                if (current.isNotEmpty()) paragraphs += current.toString()
                current.clear()
            }
            for (line in text.lineSequence()) {
                if (line.isBlank()) close() else {
                    if (current.isNotEmpty()) current.append('\n')
                    current.append(line)
                }
            }
            close()
            return paragraphs
        }
    }
}

internal val Book.needsTxtPositions: Boolean
    get() = format == BookFormat.TXT && additionalMetadata[TXT_LAYOUT_KEY] != TXT_LAYOUT

internal fun Book.withCurrentTxtLayout(): Book =
    if (needsTxtPositions) copy(additionalMetadata = additionalMetadata + (TXT_LAYOUT_KEY to TXT_LAYOUT)) else this
