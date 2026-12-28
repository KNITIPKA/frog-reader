package com.example.frogreader.data.parser

import androidx.compose.ui.text.AnnotatedString
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.NoteDocument
import com.example.frogreader.data.model.PublisherBoxSpan
import com.example.frogreader.data.model.slicePublisherBoxSpans

/** What a link is for the reader, judged by the place it leads to. Codes match `note_links.rs`. */
enum class NoteUse {
    /** An ordinary link: follow it. */
    PLAIN,

    /** Ordinary words that lead to a note: keep the look of the text, open the card. */
    LINKED,

    /** A note mark such as `[3]` or `*`. */
    REFERENCE,
}

/** Text of a note: [skip] and [chars] count the characters that [countsInNote] accepts. */
internal data class NoteSpan(val skip: Int, val chars: Int)

/**
 * Footnotes of an EPUB, found by `rust/frogreader-core/src/note_links.rs` before its documents are
 * mapped. Every parsing path asks the same index, so the opening page, a window of chapters and the
 * finished book give a link the same tag and the text the same layout.
 */
internal class EpubNoteIndex(
    private val uses: Map<String, Map<String, NoteUse>>,
    private val spans: Map<String, Map<String, NoteSpan>>,
) {
    /** `null` when the book has no such target; the markup of the link has to decide then. */
    fun noteUse(document: String, key: String, text: String): NoteUse? = uses[document]?.get(useKey(key, text))

    /** Notes that stand in [document], by id. */
    fun notesIn(document: String): Map<String, NoteSpan> = spans[document].orEmpty()

    companion object {
        val EMPTY = EpubNoteIndex(emptyMap(), emptyMap())

        fun useKey(key: String, text: String): String = "$key\u0000$text"
    }
}

/** True for characters that survive mapping unchanged; the same set as `note_links::counts`. */
private fun countsInNote(codePoint: Int): Boolean = !Character.isWhitespace(codePoint) && when (codePoint) {
    0xA0, 0xAD, 0x85, 0x2007, 0x202F, 0xFEFF, 0xFFFC -> false
    in 0x200B..0x200F, in 0x202A..0x202E, in 0x2060..0x2069 -> false
    else -> true
}

private inline fun forEachCounted(text: String, visit: (start: Int, end: Int) -> Unit) {
    var at = 0
    while (at < text.length) {
        val codePoint = text.codePointAt(at)
        val next = at + Character.charCount(codePoint)
        if (countsInNote(codePoint)) visit(at, next)
        at = next
    }
}

private fun countedChars(text: String): Int {
    var count = 0
    forEachCounted(text) { _, _ -> count++ }
    return count
}

private fun countedChars(element: ContentElement): Int = when (element) {
    is ContentElement.Paragraph -> countedChars(element.text.text)
    is ContentElement.Heading -> countedChars(element.styledText.text)
    is ContentElement.Table -> element.rows.sumOf { row -> row.cells.sumOf { countedChars(it.text.text) } }
    else -> 0
}

internal fun countedChars(note: NoteDocument): Int = note.elements.sumOf(::countedChars)

/** Generated text, such as the number of a list item, may add a few characters to a note. */
internal const val GENERATED_NOTE_CHARS = 8

/**
 * Cuts one note out of [elements]: [span] counts its text from the start of element [start].
 * Paragraphs and table rows that the note shares with its neighbours are cut as well.
 * The same as `slice_note` in `html_mapper.rs`.
 */
internal fun sliceNote(
    elements: List<ContentElement>,
    publisherBoxes: List<PublisherBoxSpan>,
    start: Int,
    span: NoteSpan,
): NoteDocument? {
    var skip = span.skip
    var left = span.chars
    var first = -1
    var end = start
    val taken = mutableListOf<ContentElement>()
    for (index in start.coerceAtLeast(0) until elements.size) {
        val element = elements[index]
        val chars = countedChars(element)
        if (chars in 1..skip) {
            skip -= chars
            continue
        }
        if (first < 0) first = index
        end = index + 1
        taken += if (skip > 0 || chars > left + GENERATED_NOTE_CHARS) element.cut(skip, left) else element
        left -= (chars - skip).coerceAtLeast(0)
        skip = 0
        if (left <= 0) break
    }
    if (first < 0) return null
    return NoteDocument(
        elements = taken,
        publisherBoxes = slicePublisherBoxSpans(publisherBoxes, first, end),
    )
}

private fun ContentElement.cut(skip: Int, chars: Int): ContentElement = when (this) {
    is ContentElement.Paragraph -> copy(text = text.cut(skip, chars))
    is ContentElement.Table -> {
        var at = 0
        copy(
            rows = rows.filter { row ->
                val from = at
                at += row.cells.sumOf { countedChars(it.text.text) }
                at > skip && from < skip + chars
            },
        )
    }

    else -> this
}

private fun AnnotatedString.cut(skip: Int, chars: Int): AnnotatedString {
    var seen = 0
    var from = -1
    var to = 0
    forEachCounted(text) { start, end ->
        if (seen in skip until skip + chars) {
            if (from < 0) from = start
            to = end
        }
        seen++
    }
    return subSequence(from.coerceAtLeast(0), to)
}
