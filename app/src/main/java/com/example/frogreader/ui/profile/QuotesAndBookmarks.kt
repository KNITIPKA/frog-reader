package com.example.frogreader.ui.profile

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.Bookmark
import com.example.frogreader.data.model.BOOKMARK_PREVIEW_CHARS
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.Quote

internal data class SavedBookmark(val book: Book, val bookmark: Bookmark)

private val COLLAPSE_WHITESPACE = Regex("\\s+")

/** Counts belong to the selected book, independent of search filtering. */
internal data class BookQuotesAndBookmarks(val book: Book, val quotes: List<Quote>, val bookmarks: List<SavedBookmark>) {
    val quoteCount: Int get() = book.quotes.size
    val bookmarkCount: Int get() = book.bookmarks.size
}

/** Display-only: the raw preview also anchors file replacement and must remain untouched. */
internal fun bookmarkExcerpt(preview: String): String {
    val text = preview.trim().replace(COLLAPSE_WHITESPACE, " ")
    if (preview.length < BOOKMARK_PREVIEW_CHARS || text.isEmpty() || text.last() in ".!?…。！？\"”»") return text
    val safeText = text.trimEnd { it.isHighSurrogate() }
    val lastSpace = safeText.lastIndexOf(' ')
    // Stored previews stop at 90 characters, possibly halfway through a word.
    val wholeWords = if (lastSpace > 0 && !preview.last().isWhitespace()) safeText.substring(0, lastSpace) else safeText
    return wholeWords.trimEnd(',', ';', ':', ' ') + "…"
}

private fun Book.matchesIdentity(query: String) =
    title.contains(query, ignoreCase = true) || author.orEmpty().contains(query, ignoreCase = true)

/** Only books with saved content; bookmark-only books must be reachable too. */
internal fun booksWithQuotesAndBookmarks(books: List<Book>, search: String): List<Book> {
    val query = search.trim()
    return books.filter { book ->
        (book.quotes.isNotEmpty() || book.bookmarks.isNotEmpty()) &&
            (query.isEmpty() || book.matchesIdentity(query) ||
                book.quotes.any { it.matches(query) } ||
                book.bookmarks.any { it.preview.contains(query, ignoreCase = true) })
    }.sortedWith(compareByDescending<Book> { book ->
        maxOf(book.quotes.maxOfOrNull { it.createdAtMillis } ?: Long.MIN_VALUE,
            book.bookmarks.maxOfOrNull { it.createdAtMillis } ?: Long.MIN_VALUE)
    }.thenBy { it.title }.thenBy { it.id })
}

private fun Quote.matches(query: String) =
    text.contains(query, ignoreCase = true) || note.orEmpty().contains(query, ignoreCase = true)

/** No selected book means no detail content, never a fallback to the whole library. */
internal fun bookQuotesAndBookmarks(books: List<Book>, bookId: String?, search: String, newestFirst: Boolean,
    bookmarksNewestFirst: Boolean = true): BookQuotesAndBookmarks? {
    val book = books.firstOrNull { it.id == bookId } ?: return null
    val query = search.trim()
    val identityMatches = query.isEmpty() || book.matchesIdentity(query)
    return BookQuotesAndBookmarks(
        book = book,
        quotes = sortedQuotes(book.quotes.filter { identityMatches || it.matches(query) }, newestFirst),
        bookmarks = sortedBookmarks(book.bookmarks.filter { identityMatches || it.preview.contains(query, ignoreCase = true) },
            bookmarksNewestFirst)
            .map { SavedBookmark(book, it) },
    )
}

internal fun sortedQuotes(quotes: List<Quote>, newestFirst: Boolean): List<Quote> =
    if (newestFirst) quotes.sortedWith(compareByDescending<Quote> { it.createdAtMillis }.thenBy { it.id })
    else quotes.sortedWith(compareBy<Quote> {
        when (val location = it.documentLocation) {
            is DocumentLocation.Pdf -> location.pageIndex
            is DocumentLocation.Reflowable -> location.chapterIndex
            null -> it.chapterIndex
        }.takeIf { index -> index >= 0 } ?: Int.MAX_VALUE
    }.thenBy {
        when (val location = it.documentLocation) {
            is DocumentLocation.Pdf -> location.y.toDouble().takeIf { value -> value.isFinite() } ?: Double.MAX_VALUE
            is DocumentLocation.Reflowable -> location.elementIndex.toDouble().takeIf { index -> index >= 0 } ?: Double.MAX_VALUE
            null -> it.startItem.toDouble().takeIf { index -> index >= 0 } ?: Double.MAX_VALUE
        }
    }.thenBy {
        when (val location = it.documentLocation) {
            is DocumentLocation.Pdf -> location.x.toDouble().takeIf { value -> value.isFinite() } ?: Double.MAX_VALUE
            is DocumentLocation.Reflowable -> location.charOffset.toDouble()
            null -> it.startChar.toDouble()
        }
    }.thenBy { it.createdAtMillis }.thenBy { it.id })

internal fun sortedBookmarks(bookmarks: List<Bookmark>, newestFirst: Boolean): List<Bookmark> =
    if (newestFirst) bookmarks.sortedWith(compareByDescending<Bookmark> { it.createdAtMillis }.thenBy { it.id })
    else bookmarks.sortedWith(compareBy<Bookmark> {
        // A place lost with a replaced file has no order in the book any more.
        if (it.orphaned) Int.MAX_VALUE else when (val location = it.documentLocation) {
            is DocumentLocation.Pdf -> location.pageIndex
            is DocumentLocation.Reflowable -> location.chapterIndex
            null -> it.chapterIndex
        }.takeIf { index -> index >= 0 } ?: Int.MAX_VALUE
    }.thenBy {
        when (val location = it.documentLocation) {
            is DocumentLocation.Pdf -> location.y.toDouble().takeIf { value -> value.isFinite() } ?: Double.MAX_VALUE
            is DocumentLocation.Reflowable -> location.elementIndex.toDouble()
            null -> it.flatIndex.toDouble().takeIf { index -> index >= 0 } ?: Double.MAX_VALUE
        }
    }.thenBy { it.createdAtMillis }.thenBy { it.id })

internal fun formatQuoteForCopy(quoteText: String, bookTitle: String, bookAuthor: String?): String {
    val cleanQuote = quoteText.trimEnd()
    val cleanTitle = bookTitle.trim()
    val cleanAuthor = bookAuthor?.trim()?.takeIf { it.isNotEmpty() }
    val attribution = listOfNotNull(cleanTitle.takeIf { it.isNotEmpty() }, cleanAuthor).joinToString(" · ")
    return if (attribution.isEmpty()) cleanQuote else "$cleanQuote\n\n— $attribution"
}

