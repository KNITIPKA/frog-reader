package com.example.frogreader.data

import com.example.frogreader.data.model.BOOKMARK_PREVIEW_CHARS
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.Quote
import com.example.frogreader.data.model.anchorText
import com.example.frogreader.data.model.previewText
import kotlin.math.abs
import kotlin.math.roundToInt

/** How many of a book's quotes and bookmarks have a place in another file. */
data class PassagesFound(val quotes: Int, val bookmarks: Int)

/**
 * Finds saved passages in another file of the same book by their own words.
 *
 * Paragraph numbers mean nothing in another edition, and quote marks, dashes, spacing,
 * accents and hyphenation differ between publishers, so only letters, digits and word
 * boundaries are compared. Of several identical passages the one nearest to the old place wins.
 * What is not found gets no place at all: opening someone else's paragraph is worse than opening none.
 */
internal class PassageFinder(content: BookContent) {

    /** Element numbers here do not count a cover; the caller adds it. */
    data class Place(val startItem: Int, val startChar: Int, val endItem: Int, val endChar: Int)

    private val texts = ArrayList<String?>()
    private val chapterStarts = IntArray(content.chapters.size)
    private val previews = HashMap<String, MutableList<Int>>()

    /** Words of the whole book, one space before, between and after them. */
    private val words: String
    /** Elements that have words, and where each one begins in [words]. */
    private val owners: IntArray
    private val offsets: IntArray

    init {
        val folded = StringBuilder(" ")
        val owners = ArrayList<Int>()
        val offsets = ArrayList<Int>()
        content.chapters.forEachIndexed { number, chapter ->
            chapterStarts[number] = texts.size
            for (element in chapter.elements) {
                val text = element.anchorText()
                val item = texts.size
                texts += text
                if (text == null) continue
                element.previewText()?.takeIf(String::isNotBlank)?.let { previews.getOrPut(it, ::ArrayList) += item }
                val begin = folded.length
                eachWordChar(text) { char, _ -> folded.append(char); true }
                if (folded.length > begin) {
                    owners += item
                    offsets += begin
                    folded.append(' ')
                }
            }
        }
        words = folded.toString()
        this.owners = owners.toIntArray()
        this.offsets = offsets.toIntArray()
    }

    val itemCount: Int get() = texts.size

    fun chapterOf(item: Int): Int = chapterStarts.indexOfLast { it <= item }.coerceAtLeast(0)

    /** Where [text] is, preferring the occurrence nearest to element [near]. */
    fun findText(text: String, near: Int): Place? {
        val wanted = fold(text)
        if (wanted.isEmpty()) return null
        val range = nearest(" $wanted ", near, trim = 1)
            // Taken from the middle of a word, or next to a letter that was a picture.
            ?: wanted.takeIf { it.length >= LOOSE_CHARS }?.let { nearest(it, near, trim = 0) }
            ?: byItsEnds(wanted, near)
            ?: return null
        val (startItem, startChar) = sourceOf(range.first)
        val (endItem, lastChar) = sourceOf(range.last)
        return Place(startItem, withOpening(startItem, startChar, text), endItem, withClosing(endItem, lastChar + 1, text))
    }

    /** The element a bookmark with this [preview] was on. */
    fun findPreview(preview: String, near: Int): Int? {
        if (preview.isBlank()) return null
        previews[preview]?.minByOrNull { abs(it - near) }?.let { return it }
        var wanted = fold(preview)
        // A cut preview may end in half a word.
        if (preview.length >= BOOKMARK_PREVIEW_CHARS) wanted = wanted.substringBeforeLast(' ')
        if (wanted.count { it == ' ' } < 2) return null
        return nearest(" $wanted ", near, trim = 1)?.let { sourceOf(it.first).first }
    }

    /** A footnote mark or a corrected word inside a long passage leaves its first and last words as they were. */
    private fun byItsEnds(wanted: String, near: Int): IntRange? {
        val parts = wanted.split(' ')
        if (parts.size < END_WORDS * 2 + 2) return null
        val head = parts.take(END_WORDS).joinToString(" ", " ", " ")
        val tail = parts.takeLast(END_WORDS).joinToString(" ", " ", " ")
        val expected = wanted.length
        return occurrences(head).mapNotNull { at ->
            val from = at + 1
            val end = words.indexOf(tail, from + (expected * .8f).toInt() - tail.length + 1)
            if (end < 0) return@mapNotNull null
            val last = end + tail.length - 2
            (from..last).takeIf { last - from + 1 <= expected * 1.25f }
        }.minByOrNull { abs(itemAt(it.first) - near) }
    }

    private fun nearest(pattern: String, near: Int, trim: Int): IntRange? =
        occurrences(pattern).minByOrNull { abs(itemAt(it) - near) }
            ?.let { it + trim..it + pattern.length - 1 - trim }

    private fun occurrences(pattern: String): Sequence<Int> =
        generateSequence(words.indexOf(pattern)) { words.indexOf(pattern, it + 1) }.takeWhile { it >= 0 }

    private fun slotAt(position: Int): Int =
        offsets.binarySearch(position).let { if (it >= 0) it else (-it - 2).coerceAtLeast(0) }

    private fun itemAt(position: Int): Int = owners[slotAt(position)]

    /** Turns a position in [words] back into an element and a character of its own text. */
    private fun sourceOf(position: Int): Pair<Int, Int> {
        val slot = slotAt(position)
        var left = position - offsets[slot]
        var source = 0
        eachWordChar(texts[owners[slot]].orEmpty()) { _, index -> source = index; left-- > 0 }
        return owners[slot] to source
    }

    /** Quote marks and brackets the user selected with the words belong to the highlight too. */
    private fun withOpening(item: Int, start: Int, wanted: String): Int {
        val signs = wanted.indexOfFirst(Char::isLetterOrDigit).coerceAtLeast(0)
        val text = texts[item].orEmpty()
        var at = start
        repeat(signs) { if (at > 0 && text[at - 1].isSign()) at-- }
        return at
    }

    private fun withClosing(item: Int, end: Int, wanted: String): Int {
        val signs = wanted.length - 1 - wanted.indexOfLast(Char::isLetterOrDigit)
        val text = texts[item].orEmpty()
        var at = end
        while (at < text.length && text[at].isIgnored()) at++
        repeat(signs) { if (at < text.length && text[at].isSign()) at++ }
        return at
    }

    private companion object {
        const val LOOSE_CHARS = 12
        const val END_WORDS = 6

        fun Char.isSign() = !isLetterOrDigit() && !isWhitespace()

        /** Invisible inside a word: soft hyphens, joiners, separate accents, a picture standing for a letter. */
        fun Char.isIgnored() = this == '\u00AD' || this in '\u200B'..'\u200D' || this == '\u2060' ||
            this == '\uFEFF' || this == '\uFFFC' || category == CharCategory.NON_SPACING_MARK

        fun fold(text: String): String = buildString(text.length) { eachWordChar(text) { char, _ -> append(char); true } }

        /** Emits lower-case letters and digits with one space between words, until [emit] says stop. */
        inline fun eachWordChar(text: String, emit: (char: Char, source: Int) -> Boolean) {
            var started = false
            var gap = false
            for (index in text.indices) {
                val char = text[index]
                if (char.isIgnored()) continue
                if (!char.isLetterOrDigit()) {
                    gap = started
                    continue
                }
                if (gap && !emit(' ', index)) return
                gap = false
                started = true
                val lower = char.lowercaseChar()
                if (!emit(if (lower == 'ё') 'е' else lower, index)) return
            }
        }
    }
}

/**
 * This record moved to another file: passages are found again in [finder], the reading place keeps its share of the book.
 * PDF places never carry over, because they are points on a page. Without a readable [finder] text places stay as they are.
 */
internal fun Book.movedTo(finder: PassageFinder?, pdf: Boolean, coverItems: Int = 0): Book {
    val book = if (pdf) withoutPlaces() else this
    if (finder == null) return book
    val fraction = book.progress.fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val itemCount = finder.itemCount + coverItems
    // The old file may be gone, so its length is judged by how far reading had got in it.
    val scale = if (fraction >= .05f && progress.elementIndex > 0) itemCount * fraction / progress.elementIndex else 1f
    fun near(item: Int) = (item * scale).roundToInt() - coverItems
    val reading = ((itemCount - 1).coerceAtLeast(0) * fraction).roundToInt()
    return book.copy(
        bookmarks = book.bookmarks.map { bookmark ->
            val found = finder.findPreview(bookmark.preview, near(bookmark.flatIndex))
            if (found == null) bookmark.copy(orphaned = true, documentLocation = null)
            else bookmark.copy(flatIndex = found + coverItems, chapterIndex = finder.chapterOf(found),
                orphaned = false, documentLocation = null)
        },
        quotes = book.quotes.map { quote ->
            val found = finder.findText(quote.text, near(quote.startItem))
            if (found == null) quote.withoutPlace()
            else quote.copy(
                chapterIndex = finder.chapterOf(found.startItem),
                startItem = found.startItem + coverItems, startChar = found.startChar,
                endItem = found.endItem + coverItems, endChar = found.endChar,
                documentLocation = null, pdfSelection = emptyList(),
            )
        },
        progress = book.progress.copy(
            chapterIndex = finder.chapterOf(reading - coverItems),
            elementIndex = reading,
            scrollOffset = 0,
            fraction = fraction,
            pagesLeftInChapter = -1,
            totalPages = 0,
            documentLocation = null,
        ),
    )
}

internal val Book.passagesWithPlace: PassagesFound
    get() = PassagesFound(quotes.count { it.startItem >= 0 }, bookmarks.count { !it.orphaned })

internal fun Quote.withoutPlace() = copy(
    documentLocation = null, pdfSelection = emptyList(),
    startItem = -1, startChar = -1, endItem = -1, endChar = -1,
)

/** Keeps the texts and the share of the book that was read, but no exact place. */
internal fun Book.withoutPlaces(): Book = copy(
    // The other file may be a copy once shared from here, with old highlights on any page.
    pdfAnnotationFingerprint = "",
    bookmarks = bookmarks.map { it.copy(orphaned = true, documentLocation = null) },
    quotes = quotes.map { it.withoutPlace() },
    progress = progress.copy(
        chapterIndex = 0, elementIndex = 0, scrollOffset = 0,
        fraction = progress.fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f,
        pagesLeftInChapter = -1, totalPages = 0, documentLocation = null,
    ),
)
