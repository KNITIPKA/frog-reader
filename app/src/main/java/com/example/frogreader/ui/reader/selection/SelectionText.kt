package com.example.frogreader.ui.reader.selection

import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.INLINE_IMAGE_CHAR
import com.example.frogreader.data.model.anchorText
import java.text.BreakIterator

/**
 * The text side of selection: what an element's character space *is*, where
 * words begin and end in it, and how a selection turns back into text.
 *
 * Deliberately free of Compose and of anything on screen. What the reader
 * copies or quotes must come from the book, not from the fragments that
 * happened to be composed — a selection spanning three pages is only ever
 * partly visible, and stitching visible pieces together is how the old
 * implementation ended up producing text with the middle missing.
 */
object SelectionText {

    /** Row/cell joiners of `ContentElement.Table.flatText()`, which defines
     *  a table's character space (see [tableCellSpans]). */
    private const val ROW_SEPARATOR = "\n"
    private const val CELL_SEPARATOR = "  "

    /** Paragraphs are joined by a blank line when copied. */
    private const val PARAGRAPH_SEPARATOR = "\n\n"

    /**
     * The element's own character space — the same string pagination measures
     * and anchors index into, or null for elements that hold no text (an
     * image or a divider is not somewhere a selection edge can land).
     */
    fun elementText(element: ContentElement): String? = element.anchorText()

    /** The character an inline image occupies inside the text flow. */
    private val IMAGE_PLACEHOLDER = INLINE_IMAGE_CHAR.single()

    /** Neither a gap nor a picture standing in for a letter. */
    private fun Char.isWordish() = !isWhitespace() && this != IMAGE_PLACEHOLDER

    /**
     * The word a long press on the character [offset] means. [past] tells that the finger is on
     * the second half of that character.
     *
     * Runs over the element's WHOLE text rather than the fragment on screen,
     * so long-pressing the visible half of a word split across a page break
     * still selects the whole word — the other half simply paints on the next
     * page.
     *
     * Nobody aims at a space or a comma: a gap gives the word on the finger's side of it, a
     * punctuation mark the word it is written against. A picture standing in for the first letter
     * of a chapter gives the word it opens.
     */
    fun wordAt(text: String, offset: Int, past: Boolean = false): CharSpan {
        if (text.isEmpty()) return CharSpan(0, 0)
        val at = offset.coerceIn(0, text.length - 1)
        val probe = if (text[at].isWordish()) at else {
            nearestWordish(text, at, forwards = past || text[at] == IMAGE_PLACEHOLDER) ?: return CharSpan(at, at + 1)
        }
        val token = tokenAt(text, probe)
        return if (isPunctuation(text, token)) wordBeside(text, token) ?: token else token
    }

    /** Exactly the word or the mark that the character [offset] belongs to; empty on a space. */
    fun tokenAt(text: String, offset: Int): CharSpan {
        if (offset !in text.indices || text[offset].isWhitespace()) return CharSpan(offset, offset)
        val iterator = BreakIterator.getWordInstance()
        iterator.setText(text)
        val start = if (iterator.isBoundary(offset)) offset else iterator.preceding(offset)
        val end = iterator.following(offset)
        return CharSpan(
            start = if (start == BreakIterator.DONE) 0 else start,
            end = if (end == BreakIterator.DONE) text.length else end,
        )
    }

    /** The word that a mark is written against, with no space between them. */
    private fun wordBeside(text: String, mark: CharSpan): CharSpan? {
        fun reach(from: Int, step: Int): CharSpan? {
            var i = from
            while (i in text.indices && text[i].isWordish()) {
                val token = tokenAt(text, i)
                if (!isPunctuation(text, token)) return token
                i = if (step < 0) token.start - 1 else token.end
            }
            return null
        }
        val opens = Character.getType(text.codePointAt(mark.start)).toByte().let {
            it == Character.START_PUNCTUATION || it == Character.INITIAL_QUOTE_PUNCTUATION
        }
        val before = { reach(mark.start - 1, -1) }
        val after = { reach(mark.end, 1) }
        return if (opens) after() ?: before() else before() ?: after()
    }

    private fun isPunctuation(text: String, span: CharSpan): Boolean {
        var i = span.start
        while (i < span.end) {
            val point = text.codePointAt(i)
            if (Character.getType(point).toByte() !in PUNCTUATION) return false
            i += Character.charCount(point)
        }
        return !span.isEmpty
    }

    private val PUNCTUATION = setOf(
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION, Character.END_PUNCTUATION,
        Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION, Character.OTHER_PUNCTUATION,
    )

    /** Index of the closest real character on one side of [from], or else on the other. */
    private fun nearestWordish(text: String, from: Int, forwards: Boolean): Int? {
        val after = (from + 1 until text.length).asSequence()
        val before = (from - 1 downTo 0).asSequence()
        return (if (forwards) after + before else before + after).firstOrNull { text[it].isWordish() }
    }

    /**
     * The selected text itself, read out of the book.
     *
     * [elementAt] rather than a list: `ReaderState.Ready.items` can hold tens
     * of thousands of elements and this walks only the handful a selection
     * actually covers.
     *
     * Elements with no text of their own contribute nothing AND no separator
     * — a spacer between two paragraphs must not turn into a third blank line.
     */
    fun extract(
        selection: BookSelection,
        count: Int,
        elementAt: (Int) -> ContentElement,
    ): String {
        if (selection.isEmpty) return ""
        val builder = StringBuilder()
        val from = selection.start.itemIndex.coerceAtLeast(0)
        val to = selection.end.itemIndex.coerceAtMost(count - 1)
        for (index in from..to) {
            val text = elementText(elementAt(index)) ?: continue
            val start = if (index == selection.start.itemIndex) selection.start.charOffset else 0
            val end = if (index == selection.end.itemIndex) selection.end.charOffset else text.length
            val low = start.coerceIn(0, text.length)
            val high = end.coerceIn(low, text.length)
            if (high <= low) continue
            val piece = text.substring(low, high)
                .replace(INLINE_IMAGE_CHAR, "")
                .trim()
            if (piece.isEmpty()) continue
            if (builder.isNotEmpty()) builder.append(PARAGRAPH_SEPARATOR)
            builder.append(piece)
        }
        return builder.toString()
    }

    /**
     * Character span of every cell inside the table's flattened text, so
     * table cells can carry anchors like any other text.
     *
     * Must stay in step with `ContentElement.Table.flatText()` — that method
     * defines the table's character space, and `SelectionTextTest` pins the
     * two together.
     */
    fun tableCellSpans(table: ContentElement.Table): List<List<CharSpan>> {
        var offset = 0
        return table.rows.mapIndexed { rowIndex, row ->
            if (rowIndex > 0) offset += ROW_SEPARATOR.length
            row.cells.mapIndexed { cellIndex, cell ->
                if (cellIndex > 0) offset += CELL_SEPARATOR.length
                val length = cell.text.text.length
                CharSpan(offset, offset + length).also { offset += length }
            }
        }
    }
}
