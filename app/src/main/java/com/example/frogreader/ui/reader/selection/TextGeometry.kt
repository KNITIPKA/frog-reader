package com.example.frogreader.ui.reader.selection

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import java.lang.Character.UnicodeScript
import kotlin.math.abs

/**
 * The character a finger is on.
 *
 * Not a caret: a caret is the nearest GAP between characters, so the second half of a word's last
 * letter already belongs to the comma after it.
 *
 * @param past the finger is on the second half of the character, in reading order
 * @param place the gap nearest to the finger, on the finger's own line
 */
internal class CharacterHit(val index: Int, val past: Boolean, val place: Int)

/** One edge of a selection as it is drawn: a line at the side of the character it belongs to. */
class EdgeCaret(val rect: Rect, val isRtl: Boolean) {
    val center: Offset get() = rect.center
}

/**
 * Where the characters of a laid-out text really are.
 *
 * Android stretches the spaces of a justified line when it draws, but answers every question about
 * positions as if it had not: towards the end of a line the answers are off by a whole word. The
 * stretch is worked out here from the width the line is drawn with and put back into the boxes.
 * Lines are looked at only when asked about, and once.
 */
internal class TextGeometry(val layout: TextLayoutResult) {
    private val text = layout.layoutInput.text
    private val isJustified = layout.layoutInput.style.textAlign == TextAlign.Justify ||
        text.paragraphStyles.any { it.item.textAlign == TextAlign.Justify }
    private val lines = arrayOfNulls<Line>(layout.lineCount)
    private val measurer by lazy(LazyThreadSafetyMode.NONE) {
        layout.layoutInput.run { TextMeasurer(fontFamilyResolver, density, layoutDirection, cacheSize = 0) }
    }

    /** @param sides the left and the right side of every character from [start] on */
    private class Line(val start: Int, val end: Int, val sides: FloatArray, val isStretched: Boolean) {
        fun left(index: Int) = sides[(index - start) * 2]
        fun right(index: Int) = sides[(index - start) * 2 + 1]

        /** Without it, a combining mark, a direction control or a line break. */
        fun hasWidth(index: Int) = right(index) > left(index)
    }

    // -------------------------------------------------------------- questions

    /** The character under [point], or the nearest one of the same line. Null in a line with nothing drawn. */
    fun characterNear(point: Offset): CharacterHit? {
        if (text.isEmpty()) return null
        val number = layout.getLineForVerticalPosition(point.y)
        val line = line(number)
        // The space a line was wrapped at hangs past the margin and is nobody's target.
        val end = layout.getLineEnd(number, visibleEnd = true).takeIf { it > line.start } ?: line.end
        var index = -1
        var nearest = Float.MAX_VALUE
        for (i in line.start until end) {
            if (!line.hasWidth(i)) continue
            val gap = maxOf(line.left(i) - point.x, point.x - line.right(i), 0f)
            if (gap < nearest) { nearest = gap; index = i }
        }
        if (index < 0) return null
        val middle = (line.left(index) + line.right(index)) / 2
        val past = if (isRtlAt(index)) point.x < middle else point.x > middle
        var place = index
        if (past) do place++ while (place < end && !line.hasWidth(place))
        return CharacterHit(index, past, place)
    }

    /** All of the line of text at the height of [point]. */
    fun lineAt(point: Offset): Rect {
        val number = layout.getLineForVerticalPosition(point.y)
        return Rect(layout.getLineLeft(number), layout.getLineTop(number), layout.getLineRight(number), layout.getLineBottom(number))
    }

    /** The character drawn right under [point], or null beside the text. */
    fun characterAt(point: Offset): Int? = characterNear(point)?.index?.takeIf { box(it).contains(point) }

    fun box(index: Int): Rect {
        val number = layout.getLineForOffset(index)
        val line = line(number)
        return Rect(line.left(index), layout.getLineTop(number), line.right(index), layout.getLineBottom(number))
    }

    /**
     * The line at one edge of a selection. An end belongs to the character BEFORE it: where a line
     * wraps, the same offset is also the start of the next line, and a caret would jump down there.
     */
    fun edgeCaret(offset: Int, edge: SelectionEdge): EdgeCaret {
        val isEnd = edge == SelectionEdge.END
        var index = if (isEnd) offset - 1 else offset
        if (index in text.indices) {
            val number = layout.getLineForOffset(index)
            val line = line(number)
            while (index in line.start until line.end) {
                if (line.hasWidth(index)) {
                    val rtl = isRtlAt(index)
                    val x = if (isEnd == rtl) line.left(index) else line.right(index)
                    return EdgeCaret(Rect(x, layout.getLineTop(number), x, layout.getLineBottom(number)), rtl)
                }
                if (isEnd) index-- else index++
            }
        }
        return EdgeCaret(layout.getCursorRect(offset.coerceIn(0, text.length)), isRtl = false)
    }

    /** The outline of the characters from [start] to [end], as one shape: translucent paint must not double. */
    fun path(start: Int, end: Int): Path {
        val path = Path()
        if (start >= end) return path
        for (number in layout.getLineForOffset(start)..layout.getLineForOffset(end - 1)) {
            val line = line(number)
            val from = maxOf(start, line.start)
            val to = minOf(end, line.end)
            if (to <= from) continue
            // Android's own shape is right for a line it did not stretch, and also covers the rest
            // of a line that the selection runs through. It stops short of an inserted hyphen.
            if (!line.isStretched) path.addPath(layout.getPathForRange(from, to))
            if (line.isStretched || to >= layout.getLineEnd(number, visibleEnd = true)) addBoxes(path, number, line, from, to)
        }
        return path
    }

    /** Drawn the way round Android draws its shapes: overlapping ones of opposite ways cancel each other. */
    private fun addBoxes(path: Path, number: Int, line: Line, from: Int, to: Int) {
        val top = layout.getLineTop(number)
        val bottom = layout.getLineBottom(number)
        val visibleEnd = layout.getLineEnd(number, visibleEnd = true)
        val boxes = (from until minOf(to, visibleEnd)).filter(line::hasWidth).sortedBy(line::left)
        var left = 0f
        var right = Float.NEGATIVE_INFINITY
        for (index in boxes) {
            if (line.left(index) > right + 1f) {
                if (right > left) path.addRect(Rect(left, top, right, bottom), Path.Direction.Clockwise)
                left = line.left(index)
                right = line.right(index)
            } else {
                right = maxOf(right, line.right(index))
            }
        }
        if (right > left) path.addRect(Rect(left, top, right, bottom), Path.Direction.Clockwise)
    }

    private fun isRtlAt(index: Int) = layout.getBidiRunDirection(index) == ResolvedTextDirection.Rtl

    // -------------------------------------------------------------- the lines

    private fun line(number: Int): Line = lines[number] ?: read(number).also { lines[number] = it }

    private fun read(number: Int): Line {
        val start = layout.getLineStart(number)
        val end = layout.getLineEnd(number)
        val sides = FloatArray((end - start) * 2)
        if (end == start) return Line(start, end, sides, isStretched = false)
        val boxes = FloatArray((end - start) * 4)
        layout.multiParagraph.fillBoundingBoxes(TextRange(start, end), boxes, 0)
        for (i in 0 until end - start) {
            sides[i * 2] = minOf(boxes[i * 4], boxes[i * 4 + 2])
            sides[i * 2 + 1] = maxOf(boxes[i * 4], boxes[i * 4 + 2])
        }
        val line = Line(start, end, sides, isStretched = false)
        val last = (end - 1 downTo start).firstOrNull { !isLineEndSpace(text[it]) } ?: return line
        val rtl = layout.getParagraphDirection(start) == ResolvedTextDirection.Rtl
        val stretched = isJustified && end < text.length && text[end - 1] != '\n' && stretch(line, last, rtl)
        // The last box ends where the line does, with the hyphen that was put there.
        // In the last line Android may count the space behind it too.
        val spaceCounts = end == text.length && last < end - 1
        if (isRtlAt(last) == rtl && line.hasWidth(last) && !spaceCounts) {
            val side = (last - start) * 2
            if (rtl) sides[side] = layout.getLineLeft(number) else sides[side + 1] = layout.getLineRight(number)
        }
        return if (stretched) Line(start, end, sides, isStretched = true) else line
    }

    /** Moves the characters of [line] to where a justified line shows them. False when it is not stretched. */
    private fun stretch(line: Line, last: Int, rtl: Boolean): Boolean {
        val spaces = (line.start..last).filter { text[it] == ' ' }
        if (spaces.isEmpty()) return false
        val number = layout.getLineForOffset(line.start)
        val drawnEnd = if (rtl) layout.getLineLeft(number) else layout.getLineRight(number)
        val storedEnd = storedEnd(line, last, rtl)
        val perSpace = (if (rtl) storedEnd - drawnEnd else drawnEnd - storedEnd) / spaces.size
        if (abs(perSpace) < MIN_STRETCH_PX) return false
        // By sight, not by order: in a mixed line a run can lie before a space that it follows.
        val gaps = spaces.map { if (rtl) line.right(it) else line.left(it) }
        val sides = line.sides.copyOf()
        val shift = if (rtl) -perSpace else perSpace
        for (index in line.start until line.end) {
            val left = line.left(index)
            val right = line.right(index)
            val before = if (rtl) gaps.count { it >= right + HALF_PIXEL } else gaps.count { it <= left - HALF_PIXEL }
            var newLeft = left + before * shift
            var newRight = right + before * shift
            if (text[index] == ' ' && index < last) if (rtl) newLeft += shift else newRight += shift
            sides[(index - line.start) * 2] = newLeft
            sides[(index - line.start) * 2 + 1] = newRight
        }
        sides.copyInto(line.sides)
        return true
    }

    /** Where the last visible character would end without the stretch, in the same terms as the boxes. */
    private fun storedEnd(line: Line, last: Int, rtl: Boolean): Float {
        val visible = line.start..last
        if (last + 1 < line.end) {
            // The space the line was wrapped at begins there. Positions stop at the margin, though,
            // and a line whose spaces were narrowed goes past it.
            val after = if (rtl) line.right(last + 1) else line.left(last + 1)
            if (if (rtl) after >= 1f else after <= layout.size.width - 1f) return after
        }
        // A run of the other direction ends inside the line, so no box is cut short.
        if (isRtlAt(last) != rtl) return if (rtl) visible.minOf(line::left) else visible.maxOf(line::right)
        // Otherwise the last box is cut at the margin, and there may be a hyphen in it. The same
        // text without justification tells, unless it is wrapped differently.
        val number = layout.getLineForOffset(line.start)
        val plain = unjustified
        if (number < plain.lineCount && plain.getLineStart(number) == line.start && plain.getLineEnd(number) == line.end) {
            return if (rtl) plain.getLineLeft(number) else plain.getLineRight(number)
        }
        val wordStart = (last downTo line.start).firstOrNull { text[it] == ' ' }?.plus(1) ?: line.start
        val word = text.subSequence(wordStart, last + 1)
        val hyphen = if (isHyphenated(last)) "-" else ""
        val input = layout.layoutInput
        val width = measurer.measure(
            text = AnnotatedString(word.text + hyphen, word.spanStyles.map { if (it.end == word.length) it.copy(end = it.end + hyphen.length) else it }),
            style = input.style.copy(textAlign = TextAlign.Start, textIndent = null, hyphens = Hyphens.None),
            softWrap = false,
            maxLines = 1,
            placeholders = input.placeholders.filter { it.start >= wordStart && it.end <= last + 1 }
                .map { it.copy(start = it.start - wordStart, end = it.end - wordStart) },
        ).multiParagraph.maxIntrinsicWidth
        return if (rtl) line.right(wordStart) - width else line.left(wordStart) + width
    }

    private val unjustified by lazy(LazyThreadSafetyMode.NONE) {
        val input = layout.layoutInput
        fun start(align: TextAlign) = if (align == TextAlign.Justify) TextAlign.Start else align
        measurer.measure(
            text = AnnotatedString(text.text, text.spanStyles,
                text.paragraphStyles.map { it.copy(item = it.item.copy(textAlign = start(it.item.textAlign))) }),
            style = input.style.copy(textAlign = start(input.style.textAlign)),
            overflow = input.overflow,
            softWrap = input.softWrap,
            maxLines = input.maxLines,
            placeholders = input.placeholders,
            constraints = input.constraints,
        )
    }

    /** Between two letters a line is broken by hyphenation, except in scripts that have none. */
    private fun isHyphenated(last: Int): Boolean {
        val next = text.getOrNull(last + 1) ?: return false
        return text[last] == SOFT_HYPHEN || (text[last].isLetter() && next.isLetter() &&
            UnicodeScript.of(text[last].code) !in WITHOUT_HYPHENS)
    }

    /** The same characters Android leaves out of a justified line. */
    private fun isLineEndSpace(ch: Char) = ch == ' ' || ch == '\t' || ch == '\u1680' || ch == '\u205F' || ch == '\u3000' ||
        (ch in '\u2000'..'\u200A' && ch != '\u2007')

    private companion object {
        const val SOFT_HYPHEN = '\u00AD'
        val WITHOUT_HYPHENS = setOf(
            UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.BOPOMOFO, UnicodeScript.HANGUL,
            UnicodeScript.THAI, UnicodeScript.LAO, UnicodeScript.KHMER, UnicodeScript.MYANMAR, UnicodeScript.TIBETAN,
        )
        const val HALF_PIXEL = .5f
        const val MIN_STRETCH_PX = .05f
    }
}
