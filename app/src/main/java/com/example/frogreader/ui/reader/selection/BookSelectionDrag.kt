package com.example.frogreader.ui.reader.selection

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.pdf.selection.text.SelectionDrag
import androidx.pdf.selection.text.TextPlace
import androidx.pdf.selection.text.TextRange

/**
 * One finger changing the selection of a book. How far an edge goes is decided by [SelectionDrag],
 * the same for books and PDF: a long press goes by words, a handle by letters. This finds the text under it.
 *
 * [anchor] stays selected whatever the finger does: the word of a long press, or the empty place
 * at the other end while a handle is held.
 */
internal class BookSelectionDrag(
    private val controller: SelectionController,
    anchor: BookSelection,
    current: BookSelection,
) {
    private val drag = SelectionDrag(anchor.toRange(), current.toRange())

    val edge: SelectionEdge get() = if (drag.movesEnd) SelectionEdge.END else SelectionEdge.START

    /** The selection with the finger at [point], or null with no text on screen. */
    fun move(point: Offset): BookSelection? {
        val hit = controller.hitAt(onItsLine(point)) ?: return null
        line = hit.line
        val at = TextPlace(hit.itemIndex, hit.place)
        val text = controller.textAt(hit.itemIndex) ?: return null
        val token = SelectionText.tokenAt(text, hit.charOffset)
        val word = if (token.isEmpty) TextRange(at, at) else TextRange(at.copy(position = token.start), at.copy(position = token.end))
        val moved = drag.move(at, word)
        val start = moved.start.toAnchor()
        val end = moved.end.toAnchor()
        val next = if (drag.movesEnd) BookSelection.of(start, trimEnd(end, start)) else BookSelection.of(trimStart(start, end), end)
        return next.takeUnless { it.isEmpty }
    }

    /** The line the finger was on, in the coordinates of the controller. */
    private var line: Rect? = null

    /** That line at the finger, for the loupe. */
    fun loupeAt(point: Offset): LoupeTarget? = line?.let { LoupeTarget(point.x.coerceIn(it.left, it.right), it) }

    /** The page under the finger is another one now. */
    fun forgetLine() { line = null }

    /** A finger that trembles between two lines stays on the one it was on. */
    private fun onItsLine(point: Offset): Offset {
        val line = line ?: return point
        val slack = line.height * LINE_SLACK
        val inside = point.y in line.top - slack..line.bottom + slack && point.x in line.left - line.height..line.right + line.height
        return if (inside) Offset(point.x, point.y.coerceIn(line.top + 1f, line.bottom - 1f)) else point
    }

    /** Spaces at a moved edge are not worth marking, and an edge before the first letter of a paragraph has no line to stand on. */
    private fun trimEnd(end: BookAnchor, limit: BookAnchor): BookAnchor {
        var at = end
        while (at > limit) {
            val text = controller.textAt(at.itemIndex).orEmpty()
            val kept = text.take(at.charOffset).trimEnd().length
            if (kept > 0) return maxOf(BookAnchor(at.itemIndex, kept), limit)
            if (at.itemIndex == limit.itemIndex) return end
            at = BookAnchor(at.itemIndex - 1, controller.textAt(at.itemIndex - 1).orEmpty().length)
        }
        return end
    }

    private fun trimStart(start: BookAnchor, limit: BookAnchor): BookAnchor {
        var at = start
        while (at < limit) {
            val text = controller.textAt(at.itemIndex).orEmpty()
            val next = (at.charOffset until text.length).firstOrNull { !text[it].isWhitespace() }
            if (next != null) return minOf(BookAnchor(at.itemIndex, next), limit)
            at = BookAnchor(at.itemIndex + 1, 0)
        }
        return start
    }

    private companion object {
        const val LINE_SLACK = .15f
    }
}

private fun BookAnchor.toPlace() = TextPlace(itemIndex, charOffset)
private fun TextPlace.toAnchor() = BookAnchor(page, position)
private fun BookSelection.toRange() = TextRange(start.toPlace(), end.toPlace())
