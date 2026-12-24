package com.example.frogreader.data

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookContent
import com.example.frogreader.data.model.ContentElement
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.previewText

/** Remaps saved positions when adding a note changes the collection's sorted chapter order. */
internal class MarkdownBundlePositions(
    private val oldNotes: List<String>,
    private val oldContent: BookContent,
    private val newNotes: List<String>,
    private val newContent: BookContent,
    private val coverOffset: Int,
) {
    private val oldStarts = chapterStarts(oldContent)
    private val newStarts = chapterStarts(newContent)

    private data class Position(val chapter: Int, val element: Int)

    private fun chapterStarts(content: BookContent): List<Int> {
        var start = coverOffset
        return content.chapters.map { chapter -> start.also { start += chapter.elements.size } }
    }

    private fun locate(flatIndex: Int): Position? {
        if (flatIndex in 0 until coverOffset) return Position(0, flatIndex)
        val chapter = oldStarts.indexOfLast { it <= flatIndex }
        val path = oldNotes.getOrNull(chapter) ?: return null
        val nextChapter = newNotes.indexOf(path).takeIf { it >= 0 } ?: return null
        val offset = flatIndex - oldStarts[chapter]
        val previous = oldContent.chapters[chapter].elements.getOrNull(offset) ?: return null
        val candidates = newContent.chapters[nextChapter].elements
        val signature = signature(previous)
        val current = candidates.getOrNull(offset)
        val identified = if (current != null && signature(current) == signature) offset else {
            val matches = candidates.indices.filter { signature(candidates[it]) == signature }
            matches.singleOrNull() ?: return null
        }
        return Position(nextChapter, newStarts[nextChapter] + identified)
    }

    private fun signature(element: ContentElement): Pair<Any, String?> = element::class to when (element) {
        is ContentElement.Image -> element.mermaidSource ?: element.altText
        else -> element.previewText()
    }

    fun remap(book: Book): Book {
        val progress = book.progress
        val saved = locate(progress.elementIndex)
        val nextChapter = newNotes.indexOf(oldNotes.getOrNull(progress.chapterIndex)).coerceAtLeast(0)
        val reading = saved ?: Position(nextChapter, newStarts.getOrElse(nextChapter) { 0 })
        return book.copy(
            progress = progress.copy(
                chapterIndex = reading.chapter,
                elementIndex = reading.element,
                scrollOffset = if (saved != null) progress.scrollOffset else 0,
                pagesLeftInChapter = -1,
                totalPages = 0,
                documentLocation = if (saved != null) progress.documentLocation.remap(saved) else null,
            ),
            bookmarks = book.bookmarks.map {
                val at = if (it.orphaned) null else locate(it.flatIndex)
                if (at == null) it.copy(orphaned = true, documentLocation = null)
                else it.copy(flatIndex = at.element, chapterIndex = at.chapter, documentLocation = it.documentLocation.remap(at))
            },
            quotes = book.quotes.map {
                val start = locate(it.startItem)
                val end = locate(it.endItem)
                if (start == null || end == null || end.element < start.element) {
                    it.copy(startItem = -1, startChar = -1, endItem = -1, endChar = -1, documentLocation = null)
                } else it.copy(startItem = start.element, endItem = end.element, documentLocation = it.documentLocation.remap(start))
            },
        )
    }

    private fun DocumentLocation?.remap(position: Position): DocumentLocation? =
        (this as? DocumentLocation.Reflowable)?.copy(chapterIndex = position.chapter, elementIndex = position.element)
}
