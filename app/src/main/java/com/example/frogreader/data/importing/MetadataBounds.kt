package com.example.frogreader.data.importing

import com.example.frogreader.data.db.withoutBrokenCharacters
import com.example.frogreader.data.model.BookMetadata

/**
 * A file can call itself anything, a title of five megabytes included. The library shows titles on every tile
 * and reads them all at start, so such a book would make the app slow for good. No real book comes near these.
 */
internal const val MAX_LINE_CHARS = 1_000
private const val MAX_ABOUT_CHARS = 100_000
private const val MAX_NAMES = 200
private const val MAX_EXTRAS = 200

internal fun BookMetadata.bounded(): BookMetadata = BookMetadata(
    title = title?.bounded(),
    author = author?.bounded(),
    coverBytes = coverBytes,
    authors = authors.bounded(),
    genres = genres.bounded(),
    series = series?.bounded(),
    seriesNumber = seriesNumber,
    publisher = publisher?.bounded(),
    year = year?.bounded(),
    isbn = isbn?.bounded(),
    translators = translators.bounded(),
    description = description?.bounded(MAX_ABOUT_CHARS),
    language = language?.bounded(),
    additionalMetadata = if (additionalMetadata.size <= MAX_EXTRAS && additionalMetadata.all { (key, value) ->
            key == key.bounded() && value == value.bounded(MAX_ABOUT_CHARS)
        }) additionalMetadata
    else additionalMetadata.entries.take(MAX_EXTRAS).associate { (key, value) -> key.bounded() to value.bounded(MAX_ABOUT_CHARS) },
).also {
    it.pdfOutline = pdfOutline
    it.pdfPages = pdfPages
}

/** The app keeps notes of its own next to what a book says about itself. A book must not be able to write them. */
internal fun Map<String, String>.withoutOwnKeys(): Map<String, String> = filterKeys { !it.startsWith("frogreader.", ignoreCase = true) }

/** Cut without leaving half of a character at the end, and without what the database would garble. */
internal fun String.bounded(max: Int = MAX_LINE_CHARS): String = (if (length <= max) this else substring(0, max)).withoutBrokenCharacters()

/** All of them together make one line, so together they have to fit. */
private fun List<String>.bounded(): List<String> {
    var left = MAX_LINE_CHARS * 4
    return take(MAX_NAMES).map { it.bounded() }.takeWhile { name -> (left >= name.length).also { left -= name.length } }
}
