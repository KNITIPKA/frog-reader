package androidx.pdf.selection.text

import java.text.BreakIterator
import java.util.Locale

/**
 * The text of one page, characters numbered in the order they are read.
 *
 * A position is a place between two characters, 0 to [length]. All points and boxes are in page
 * points. Nothing here touches the document, so following a finger costs no request to it.
 */
public class PageText internal constructor(
    internal val pageWidth: Float,
    internal val pageHeight: Float,
    private val codes: IntArray,
    /** Along the line, in the upright coordinates of the line's [Direction]. */
    private val starts: FloatArray,
    private val ends: FloatArray,
    private val heights: FloatArray,
    private val joints: ByteArray,
    private val lineOf: IntArray,
    internal val lines: List<Line>,
    internal val blocks: List<Block>,
    private val main: Direction,
) {
    internal class Line(val start: Int, val end: Int, val box: TextBox, val direction: Direction, val rtl: Boolean, val block: Int)

    internal class Block(val firstLine: Int, val endLine: Int, val box: TextBox, val direction: Direction)

    /** A position and the line it was found on: the end of one line is also the start of the next. */
    public class Caret internal constructor(public val position: Int, internal val line: Int)

    public val length: Int get() = codes.size

    /** Word borders of every character, by line. */
    private val wordStart = IntArray(codes.size)
    private val wordEnd = IntArray(codes.size)

    init { lines.forEach(::findWords) }

    // ----------------------------------------------------------------- words

    private fun findWords(line: Line) {
        val text = StringBuilder()
        val offsets = IntArray(line.end - line.start + 1)
        for (i in line.start until line.end) {
            if (i > line.start && (joints[i] == SPACE || changesSize(i))) text.append(' ')
            offsets[i - line.start] = text.length
            // A letter the font does not name still belongs to its word.
            if (isNamed(codes[i])) text.appendCodePoint(codes[i]) else text.append('x')
        }
        offsets[line.end - line.start] = text.length
        val words = BreakIterator.getWordInstance(Locale.ROOT).apply { setText(text.toString()) }
        var first = line.start
        for (i in line.start until line.end) {
            val next = i + 1
            val apart = next == line.end || joints[next] == SPACE || changesSize(next) || words.isBoundary(offsets[next - line.start])
            if (apart) {
                for (k in first until next) { wordStart[k] = first; wordEnd[k] = next }
                first = next
            }
        }
    }

    /** A raised footnote number is not part of the word it stands at. */
    private fun changesSize(i: Int): Boolean = Character.isDigit(codes[i]) != Character.isDigit(codes[i - 1]) &&
        minOf(heights[i], heights[i - 1]) < maxOf(heights[i], heights[i - 1]) * .8f

    private fun isNamed(code: Int) = code >= ' '.code && code != 0xFFFD && code != 0xFFFE && code != 0xFFFF

    private fun isWord(position: Int): Boolean =
        (wordStart[position] until wordEnd[position]).any { Character.isLetterOrDigit(codes[it]) || !isNamed(codes[it]) }

    /** The word [position] stands in or touches; between two words, the one that starts there. */
    public fun wordAround(position: Int): TextSpan {
        val at = position.coerceIn(0, length - 1)
        return TextSpan(wordStart[at], wordEnd[at])
    }

    /**
     * The word a finger is on, or null when there is none within [reach].
     *
     * A finger covers several small characters, so a comma or a dash gives way to the word it
     * stands beside: nobody holds a page to select a comma.
     */
    public fun wordAt(x: Float, y: Float, reach: Float): TextSpan? {
        val line = lines.withIndex().minByOrNull { (_, line) -> distance(line, x, y) } ?: return null
        if (distance(line.value, x, y) > reach) return null
        val along = line.value.direction.uprightX(x, y, pageHeight)
        val nearest = nearestCharacter(line.value, along)
        if (outside(along, starts[nearest], ends[nearest]) > reach) return null
        if (isWord(nearest)) return wordAround(nearest)
        val word = (line.value.start until line.value.end).filter(::isWord).minByOrNull { outside(along, starts[it], ends[it]) }
        return wordAround(word?.takeIf { outside(along, starts[it], ends[it]) <= reach } ?: nearest)
    }

    // ------------------------------------------------------------- positions

    private fun distance(line: Line, x: Float, y: Float): Float {
        val dx = outside(line.direction.uprightX(x, y, pageHeight), line.box.left, line.box.right)
        val dy = outside(line.direction.uprightY(x, y, pageWidth), line.box.top, line.box.bottom)
        return kotlin.math.hypot(dx, dy)
    }

    private fun nearestCharacter(line: Line, along: Float): Int =
        (line.start until line.end).minByOrNull { outside(along, starts[it], ends[it]) } ?: line.start

    /**
     * Where a moving edge lands. Never null on a page with text: a finger in a margin still points
     * at the line beside it.
     *
     * [home] is the position the selection is held at. Its column is preferred, so running past
     * the end of a line does not grab a word from the next column. [previous] keeps a finger that
     * trembles between two lines on the one it was on.
     */
    public fun caretAt(x: Float, y: Float, home: Int? = null, previous: Caret? = null): Caret {
        val homeBlock = home?.let { blocks[lines[lineOf[it.coerceIn(0, length - 1)]].block] }
        var best = 0
        var bestCost = Float.MAX_VALUE
        for ((index, line) in lines.withIndex()) {
            val block = blocks[line.block]
            val along = line.direction.uprightX(x, y, pageHeight)
            val h = line.box.height
            // Measured to the whole paragraph: the short last line reaches as far as the others.
            var aside = outside(along, block.box.left, block.box.right)
            if (homeBlock != null && sameColumn(block, homeBlock)) aside = (aside - h * 1.5f).coerceAtLeast(0f)
            var away = outside(line.direction.uprightY(x, y, pageWidth), line.box.top, line.box.bottom)
            if (previous != null && index == previous.line) away = (away - h * .15f).coerceAtLeast(0f)
            // Lines of one block that stand side by side are told apart by the smaller last term.
            val cost = away * 3f + aside + outside(along, line.box.left, line.box.right) * .01f
            if (cost < bestCost) { bestCost = cost; best = index }
        }
        return Caret(positionOn(lines[best], lines[best].direction.uprightX(x, y, pageHeight)), best)
    }

    private fun positionOn(line: Line, along: Float): Int {
        val near = nearestCharacter(line, along)
        val pastMiddle = along > (starts[near] + ends[near]) / 2f
        var position = if (pastMiddle != isRtlAt(near, line)) near + 1 else near
        // An accent stored on its own cannot be parted from its letter.
        while (position < line.end && position > line.start && isMark(codes[position])) position++
        return position
    }

    private fun isRtlAt(index: Int, line: Line): Boolean = when {
        PageTextBuilder.isRtl(codes[index]) -> true
        Character.isLetterOrDigit(codes[index]) -> false
        else -> line.rtl
    }

    private fun isMark(code: Int) = when (Character.getType(code)) {
        Character.NON_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }

    private fun sameColumn(a: Block, b: Block): Boolean = a.direction == b.direction &&
        overlap(a.box.left, a.box.right, b.box.left, b.box.right) > minOf(a.box.width, b.box.width) * .1f

    internal fun lineAt(position: Int, end: Boolean): Int = lineOf[(if (end) position - 1 else position).coerceIn(0, length - 1)]

    /** The line across the text at [caret], on the line of text the finger is on. */
    public fun caretBox(caret: Caret): TextBox = edge(caret.position, end = caret.position > lines[caret.line].start)

    // ------------------------------------------------------------- selection

    /**
     * The pieces a selection consists of. Between two blocks of one column only that column is
     * taken: a picture caption or the neighbouring column that is read in between stays out.
     */
    public fun pieces(span: TextSpan): List<TextSpan> {
        val from = span.start.coerceIn(0, length)
        val to = span.end.coerceIn(from, length)
        if (from == to) return emptyList()
        val firstBlock = lines[lineOf[from]].block
        val lastBlock = lines[lineOf[to - 1]].block
        if (firstBlock == lastBlock) return listOf(TextSpan(from, to))
        val a = blocks[firstBlock]
        val b = blocks[lastBlock]
        val oneColumn = sameColumn(a, b)
        val left = minOf(a.box.left, b.box.left)
        val right = maxOf(a.box.right, b.box.right)
        return (firstBlock..lastBlock).mapNotNull { index ->
            val block = blocks[index]
            val between = index != firstBlock && index != lastBlock
            if (between && oneColumn && (block.direction != a.direction ||
                    overlap(block.box.left, block.box.right, left, right) < block.box.width * .5f)) return@mapNotNull null
            TextSpan(maxOf(from, lines[block.firstLine].start), minOf(to, lines[block.endLine - 1].end)).takeUnless { it.isEmpty }
        }
    }

    /** One box for every selected part of a line, in reading order. */
    public fun boxes(span: TextSpan): List<TextBox> = pieces(span).flatMap { piece ->
        (lineOf[piece.start]..lineOf[piece.end - 1]).map { index ->
            val line = lines[index]
            val from = maxOf(piece.start, line.start)
            val to = minOf(piece.end, line.end)
            var left = Float.MAX_VALUE
            var right = -Float.MAX_VALUE
            for (i in from until to) { left = minOf(left, starts[i]); right = maxOf(right, ends[i]) }
            line.direction.page(TextBox(left, line.box.top, right, line.box.bottom), pageWidth, pageHeight)
        }
    }

    /** The upright line at one edge of a selection, where its handle hangs: a box without a width. */
    public fun edge(position: Int, end: Boolean): TextBox {
        val index = (if (end) position - 1 else position).coerceIn(0, length - 1)
        val line = lines[lineOf[index]]
        val x = if (end != isRtlAt(index, line)) ends[index] else starts[index]
        return line.direction.page(TextBox(x, line.box.top, x, line.box.bottom), pageWidth, pageHeight)
    }

    public fun isRtl(position: Int): Boolean {
        val index = position.coerceIn(0, length - 1)
        return isRtlAt(index, lines[lineOf[index]])
    }

    /** Lines of one paragraph are joined into one, a word broken by a hyphen is put together. */
    public fun text(span: TextSpan): String = buildString {
        for (piece in pieces(span)) {
            for (i in piece.start until piece.end) {
                if (isNotEmpty()) when (if (i == piece.start) PARAGRAPH else joints[i]) {
                    SPACE -> append(' ')
                    LINE, PARAGRAPH -> append('\n')
                    WRAP -> if (isBrokenWord(i)) setLength(length - 1) else append(' ')
                }
                val code = if (isHyphen(codes[i])) '-'.code else codes[i]
                if (isNamed(code)) appendCodePoint(code)
            }
        }
        // A soft hyphen left inside or at the end is invisible in the book.
    }.replace("\u00AD", "").trim()

    private fun isHyphen(code: Int) = code == 0x2010 || code == 0xFFFE || code == 2

    private fun isBrokenWord(lineStart: Int): Boolean {
        val hyphen = codes[lineStart - 1]
        return (hyphen == '-'.code || hyphen == 0xAD || isHyphen(hyphen)) && lineStart >= 2 &&
            Character.isLetter(codes[lineStart - 2]) && Character.isLowerCase(codes[lineStart])
    }

    public companion object {
        internal const val NONE: Byte = 0
        internal const val SPACE: Byte = 1

        /** The line ran out of room. */
        internal const val WRAP: Byte = 2

        /** The line was ended on purpose. */
        internal const val LINE: Byte = 3
        internal const val PARAGRAPH: Byte = 4

        /** Null for a page without a single visible character, such as a scan. */
        public fun of(glyphs: PageGlyphs): PageText? = PageTextBuilder(glyphs).build()
    }
}
