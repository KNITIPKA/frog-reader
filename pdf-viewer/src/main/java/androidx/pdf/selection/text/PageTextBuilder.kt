package androidx.pdf.selection.text

import kotlin.math.abs

/**
 * Rebuilds the text of a page from where its characters are drawn.
 *
 * A PDF has no words, lines or columns, and the order of its characters is the order a layout
 * program happened to write them in. In a textbook the end of the left column can follow the right
 * one and the letters of a list can be stored apart from their lines, so a selection that runs
 * through the file order picks up pieces from all over the page. Here characters are joined into
 * runs, runs into lines, lines into blocks, and blocks are put in the order a person reads them.
 */
internal class PageTextBuilder(private val source: PageGlyphs) {
    private val width = source.width
    private val height = source.height

    private class Glyph(val code: Int, var box: TextBox, val gapBefore: Boolean)

    private class Run(val glyphs: MutableList<Glyph>, var direction: Direction?, val spaceBefore: Boolean, val follows: Boolean, val order: Int) {
        lateinit var box: TextBox
           }

    private class Line(val runs: MutableList<Run>, val direction: Direction) {
        var box: TextBox = runs.first().box
        var rtl = false
    }

    private class Block(val lines: MutableList<Line>, val direction: Direction) {
        /** In page coordinates. */
        lateinit var box: TextBox
    }

    fun build(): PageText? {
        val runs = readRuns()
        if (runs.isEmpty()) return null
        val main = mainDirection(runs)
        val blocks = Direction.entries.flatMap { direction ->
            val own = runs.filter { (it.direction ?: main) == direction }
            own.forEach { run ->
                run.glyphs.forEach { it.box = direction.upright(it.box, width, height) }
                run.box = run.glyphs.map { it.box }.reduce(TextBox::union)
            }
            blocksOf(linesOf(own, direction), direction)
        }
        if (blocks.isEmpty()) return null
        return flatten(inReadingOrder(blocks, main), main)
    }

    // ------------------------------------------------------------------ runs

    /** Characters that were written one after another and stand one after another. */
    private fun readRuns(): List<Run> {
        val runs = ArrayList<Run>()
        val drawn = DrawnLetters()
        var run: Run? = null
        var last: TextBox? = null // the previous character, a space included
        var letter: TextBox? = null // the previous visible character
        var space = false
        var newLine = false
        for (i in 0 until source.size) {
            val code = source.codes[i]
            if (source.flags[i] == PageGlyphs.GENERATED) {
                if (code == '\n'.code || code == '\r'.code) newLine = true else space = true
                continue
            }
            val at = i * 4
            val box = TextBox(source.boxes[at], source.boxes[at + 1], source.boxes[at + 2], source.boxes[at + 3])
            if (isSpace(code)) {
                // "fi" stored as one drawn letter is often written "f", "i", " ": the space lies
                // on top of the letter and there is no gap on the page at all.
                val before = letter
                val covered = before != null && box.width > 0f && overlap(box.left, box.right, before.left, before.right) >= box.width * .6f &&
                    overlap(box.top, box.bottom, before.top, before.bottom) > 0f
                if (!covered) {
                    space = true
                    if (box.width > 0f && box.height > 0f) last = box
                }
                continue
            }
            if (!visible(box)) continue
            if (drawn.repeats(code, box)) {
                newLine = true // What follows a copy does not follow the text before it.
                space = false
                continue
            }
            val open = run
            val direction = if (open == null || newLine) null else follow(open, last ?: box, box)
            if (open != null && direction != null) {
                open.direction = direction
                open.glyphs += Glyph(code, box, space)
            } else {
                run = Run(mutableListOf(Glyph(code, box, false)), null, space, open != null && !newLine, runs.size).also { runs += it }
            }
            last = box
            letter = box
            space = false
            newLine = false
        }
        runs.forEach { splitSharedBoxes(it) }
        return runs
    }

    /** Shadows, outlines and forgotten layers draw the same words again in the same place. */
    private class DrawnLetters {
        private val cells = HashMap<Long, MutableList<TextBox>>()

        fun repeats(code: Int, box: TextBox): Boolean {
            val near = minOf(box.height * .15f, box.width * .5f)
            val column = (box.centerX / CELL).toInt()
            val row = (box.centerY / CELL).toInt()
            for (x in column - 1..column + 1) for (y in row - 1..row + 1) {
                if (cells[key(code, x, y)]?.any { abs(it.centerX - box.centerX) <= near && abs(it.centerY - box.centerY) <= near } == true) return true
            }
            cells.getOrPut(key(code, column, row)) { ArrayList(1) } += box
            return false
        }

        private fun key(code: Int, x: Int, y: Int) = (code.toLong() shl 32) or ((x and 0xffff).toLong() shl 16) or (y and 0xffff).toLong()

        private companion object {
            const val CELL = 16f
        }
    }

    private fun visible(box: TextBox): Boolean = box.width > 0f && box.height > 0f &&
        box.centerX in 0f..width && box.centerY in 0f..height && box.height < height && box.width < width

    /** The direction [next] continues [run] in, or null when it stands somewhere else. */
    private fun follow(run: Run, last: TextBox, next: TextBox): Direction? {
        if (run.direction == null || run.direction == Direction.ACROSS) {
            val h = maxOf(last.height, next.height)
            val sameLine = overlap(last.top, last.bottom, next.top, next.bottom) >= minOf(last.height, next.height) * .4f
            // Either side: right to left writing steps leftwards.
            val gap = maxOf(next.left - last.right, last.left - next.right)
            if (sameLine && gap <= h * MAX_RUN_GAP) return Direction.ACROSS
        }
        if (run.direction != Direction.ACROSS) {
            val sameColumn = overlap(last.left, last.right, next.left, next.right) >= minOf(last.width, next.width) * .6f
            val h = maxOf(last.width, next.width)
            if (!sameColumn) return null
            if (run.direction != Direction.UP && next.centerY > last.centerY && next.top - last.bottom <= h * 1.2f) return Direction.DOWN
            if (run.direction != Direction.DOWN && next.centerY < last.centerY && last.top - next.bottom <= h * 1.2f) return Direction.UP
        }
        return null
    }

    /** Several characters drawn as one shape get equal shares of it, so that each can be reached. */
    private fun splitSharedBoxes(run: Run) {
        val glyphs = run.glyphs
        var from = 0
        while (from < glyphs.size) {
            var until = from + 1
            while (until < glyphs.size && sameBox(glyphs[from].box, glyphs[until].box)) until++
            val count = until - from
            if (count > 1) {
                val box = glyphs[from].box
                val rtl = isRtl(glyphs[from].code)
                for (i in 0 until count) {
                    val share = if (rtl) count - 1 - i else i
                    glyphs[from + i].box = TextBox(box.left + box.width * share / count, box.top, box.left + box.width * (share + 1) / count, box.bottom)
                }
            }
            from = until
        }
    }

    private fun sameBox(a: TextBox, b: TextBox) = abs(a.left - b.left) < .05f && abs(a.right - b.right) < .05f &&
        abs(a.top - b.top) < .05f && abs(a.bottom - b.bottom) < .05f

    private fun mainDirection(runs: List<Run>): Direction {
        val counts = Direction.entries.associateWith { direction -> runs.sumOf { if (it.direction == direction) it.glyphs.size else 0 } }
        return counts.entries.filter { it.value > 0 }.maxByOrNull { it.value }?.key ?: Direction.ACROSS
    }

    // ----------------------------------------------------------------- lines

    private fun linesOf(runs: List<Run>, direction: Direction): List<Line> {
        val lines = ArrayList<Line>()
        for (run in runs.sortedBy { it.box.left }) {
            val best = lines.filter { sameRow(it.box, run.box) && touches(it, run) }.minByOrNull { abs(run.box.left - it.box.right) }
            if (best == null) lines += Line(mutableListOf(run), direction) else best.append(listOf(run))
        }
        joinAcrossGaps(lines)
        lines.forEach(::arrange)
        return lines
    }

    private fun Line.append(more: List<Run>) {
        runs += more
        box = more.fold(box) { all, run -> all.union(run.box) }
    }

    private fun sameRow(a: TextBox, b: TextBox): Boolean =
        overlap(a.top, a.bottom, b.top, b.bottom) >= minOf(a.height, b.height) * .55f

    private fun touches(line: Line, run: Run): Boolean {
        val h = maxOf(line.box.height, run.box.height)
        val gap = run.box.left - line.box.right
        return gap >= -h * .35f && gap <= h * if (consecutive(line.runs, run)) MAX_WRITTEN_GAP else MAX_TOUCHING_GAP
    }

    private fun consecutive(runs: List<Run>, next: Run) = runs.any { abs(it.order - next.order) == 1 }

    /**
     * A blank to fill in and the stretched spaces of justified text can be wider than the gutter
     * between two columns. The lines around tell them apart: text runs across a blank, never
     * across a gutter.
     */
    private fun joinAcrossGaps(lines: MutableList<Line>) {
        do {
            var joined = false
            lines.sortBy { it.box.left }
            var i = 0
            while (i < lines.size) {
                val left = lines[i]
                val right = lines.filter { it !== left && sameRow(left.box, it.box) && it.box.left > left.box.right }.minByOrNull { it.box.left }
                if (right != null && belongTogether(left, right, lines)) {
                    left.append(right.runs)
                    lines.remove(right)
                    joined = true
                } else i++
            }
        } while (joined)
    }

    private fun belongTogether(left: Line, right: Line, lines: List<Line>): Boolean {
        val h = maxOf(left.box.height, right.box.height)
        val gap = right.box.left - left.box.right
        val written = right.runs.any { consecutive(left.runs, it) }
        if (isMarker(left) && gap <= right.box.height * MAX_MARKER_GAP && left.box.height < right.box.height * 1.5f) return true
        if (gap > h * if (written) MAX_BLANK else MAX_LINE_GAP) return false
        val around = lines.filter { line ->
            line !== left && line !== right && abs(line.box.centerY - left.box.centerY) in h * .6f..h * 2.2f &&
                minOf(line.box.height, h) >= maxOf(line.box.height, h) * .66f &&
                overlap(line.box.left, line.box.right, left.box.left, right.box.right) > 0f
        }
        val inLeft = minOf(h, left.box.width) * .5f
        val inRight = minOf(h, right.box.width) * .5f
        if (around.any { it.box.left <= left.box.right - inLeft && it.box.right >= right.box.left + inRight }) return true
        // Lines that start where this piece does are a column of their own.
        val column = around.any { abs(it.box.left - right.box.left) < h * .5f }
        if (!written) return around.isEmpty()
        // Otherwise the paragraph has to reach this far somewhere near.
        return !column && lines.any {
            it !== left && it !== right && abs(it.box.centerY - left.box.centerY) in h * .6f..h * 4.5f &&
                abs(it.box.left - left.box.left) < h * 3 && it.box.right > right.box.left
        }
    }

    /** The "3", "b)" or bullet in front of a list item, often written long before or after it. */
    private fun isMarker(line: Line): Boolean {
        val glyphs = line.runs.singleOrNull()?.glyphs ?: return false
        return glyphs.size <= 3 && line.box.width <= line.box.height * 2 && glyphs.none { it.gapBefore } &&
            (glyphs.all { Character.isDigit(it.code) || it.code == '.'.code || it.code == ')'.code } || glyphs.size == 1)
    }

    private fun arrange(line: Line) {
        val letters = line.runs.flatMap { it.glyphs }
        line.rtl = letters.count { isRtl(it.code) } * 2 > letters.count { Character.isLetter(it.code) }
        if (line.rtl) line.runs.sortByDescending { it.box.right } else line.runs.sortBy { it.box.left }
        // Raised numbers and tall first letters must not make the whole line taller.
        val byTop = letters.map { it.box.top }.sorted()
        val byBottom = letters.map { it.box.bottom }.sorted()
        line.box = TextBox(letters.minOf { it.box.left }, byTop[byTop.size / 2], letters.maxOf { it.box.right }, byBottom[byBottom.size / 2])
    }

    // ---------------------------------------------------------------- blocks

    private fun blocksOf(lines: List<Line>, direction: Direction): List<Block> {
        val sorted = lines.sortedBy { it.box.top }
        val below = HashMap<Line, MutableList<Line>>()
        val above = HashMap<Line, MutableList<Line>>()
        for (i in sorted.indices) for (j in i + 1 until sorted.size) {
            if (sorted[j].box.top > sorted[i].box.bottom + sorted[i].box.height * 2) break
            // Tall fonts reach past the next line: only direct neighbours count.
            if (stacked(sorted[i].box, sorted[j].box) && below[sorted[i]].orEmpty().none { stacked(it.box, sorted[j].box) }) {
                below.getOrPut(sorted[i]) { ArrayList(2) } += sorted[j]
                above.getOrPut(sorted[j]) { ArrayList(2) } += sorted[i]
            }
        }
        val blocks = ArrayList<Block>()
        val blockOf = HashMap<Line, Block>()
        for (line in sorted) {
            // Two lines under one, or one under two, is where columns begin and end.
            val parent = above[line]?.singleOrNull()?.takeIf { below[it]?.size == 1 }
            val block = parent?.let(blockOf::get) ?: Block(ArrayList(), direction).also { blocks += it }
            block.lines += line
            blockOf[line] = block
        }
        for (block in blocks) {
            separateBands(block.lines)
            block.box = direction.page(block.lines.map { it.box }.reduce(TextBox::union), width, height)
        }
        return blocks
    }

    private fun stacked(upper: TextBox, lower: TextBox): Boolean {
        val small = minOf(upper.height, lower.height)
        val big = maxOf(upper.height, lower.height)
        if (small < big * .66f) return false
        val gap = lower.top - upper.bottom
        if (gap > small * .75f || lower.centerY - upper.centerY < small * .5f) return false
        val shared = overlap(upper.left, upper.right, lower.left, lower.right)
        return shared > 0f && (shared >= minOf(upper.width, lower.width) * .3f || abs(upper.left - lower.left) < big * 2)
    }

    /** Font boxes of tightly set lines overlap; highlights drawn over them would show dark stripes. */
    private fun separateBands(lines: List<Line>) {
        for (i in 1 until lines.size) {
            val upper = lines[i - 1]
            val lower = lines[i]
            if (lower.box.top < upper.box.bottom) {
                val middle = (lower.box.top + upper.box.bottom) / 2f
                if (middle > upper.box.top && middle < lower.box.bottom) {
                    upper.box = upper.box.copy(bottom = middle)
                    lower.box = lower.box.copy(top = middle)
                }
            }
        }
    }

    // --------------------------------------------------------- reading order

    /**
     * Thomas Breuel's two rules: a block comes before one below it in the same column, and before
     * one to its right unless something between them stretches across both.
     */
    private fun inReadingOrder(blocks: List<Block>, main: Direction): List<Block> {
        if (blocks.size < 2) return blocks
        val rtl = blocks.sumOf { block -> block.lines.sumOf { if (it.rtl) it.runs.size else -it.runs.size } } > 0
        val boxes = blocks.map { block ->
            val box = main.upright(block.box, width, height)
            if (rtl) TextBox(-box.right, box.top, -box.left, box.bottom) else box
        }
        val n = blocks.size
        fun column(a: TextBox, b: TextBox) = overlap(a.left, a.right, b.left, b.right) > minOf(a.width, b.width) * .1f
        fun before(i: Int, j: Int): Boolean {
            val a = boxes[i]
            val b = boxes[j]
            if (column(a, b)) return a.centerY < b.centerY
            if (a.centerX > b.centerX) return false
            if (n > MAX_ORDERED_BLOCKS) return true
            val top = minOf(a.centerY, b.centerY)
            val bottom = maxOf(a.centerY, b.centerY)
            return boxes.indices.none { k ->
                k != i && k != j && boxes[k].centerY > top && boxes[k].centerY < bottom && column(boxes[k], a) && column(boxes[k], b)
            }
        }
        // Labels of a map or a drawing: there is no reading order to find, only rows.
        if (n > MAX_COMPARED_BLOCKS) {
            val step = boxes.map { it.height }.sorted()[n / 2].coerceAtLeast(1f)
            return blocks.indices.sortedWith(compareBy({ (boxes[it].centerY / step).toInt() }, { boxes[it].left })).map(blocks::get)
        }
        val waiting = IntArray(n)
        val after = Array(n) { ArrayList<Int>() }
        for (i in 0 until n) for (j in 0 until n) if (i != j && before(i, j)) {
            after[i] += j
            waiting[j]++
        }
        val left = (0 until n).toMutableSet()
        val result = ArrayList<Block>(n)
        while (left.isNotEmpty()) {
            // Rules can contradict each other on a collage; then the least blocked piece goes first.
            val next = left.minWith(compareBy({ waiting[it] }, { boxes[it].top }, { boxes[it].left }))
            left -= next
            result += blocks[next]
            after[next].forEach { waiting[it]-- }
        }
        return result
    }

    // --------------------------------------------------------------- flatten

    private fun flatten(blocks: List<Block>, main: Direction): PageText {
        val count = blocks.sumOf { block -> block.lines.sumOf { line -> line.runs.sumOf { it.glyphs.size } } }
        val codes = IntArray(count)
        val starts = FloatArray(count)
        val ends = FloatArray(count)
        val heights = FloatArray(count)
        val joints = ByteArray(count)
        val lineOf = IntArray(count)
        val lines = ArrayList<PageText.Line>()
        val pageBlocks = ArrayList<PageText.Block>()
        var at = 0
        for (block in blocks) {
            val firstLine = lines.size
            val right = block.lines.maxOf { it.box.right }
            val left = block.lines.minOf { it.box.left }
            for ((lineIndex, line) in block.lines.withIndex()) {
                val lineStart = at
                var previous: TextBox? = null
                for (run in line.runs) {
                    for ((index, glyph) in run.glyphs.withIndex()) {
                        codes[at] = glyph.code
                        starts[at] = glyph.box.left
                        ends[at] = glyph.box.right
                        heights[at] = glyph.box.height
                        lineOf[at] = lines.size
                        val before = previous
                        joints[at] = when {
                            before == null -> when {
                                at == 0 -> PageText.NONE
                                lineIndex == 0 -> PageText.PARAGRAPH
                                else -> lineJoint(block.lines[lineIndex - 1], line, left, right)
                            }
                            index > 0 -> if (glyph.gapBefore) PageText.SPACE else PageText.NONE
                            else -> {
                                val gap = maxOf(glyph.box.left - before.right, before.left - glyph.box.right)
                                if (run.spaceBefore && run.follows || gap > line.box.height * .12f) PageText.SPACE else PageText.NONE
                            }
                        }
                        previous = glyph.box
                        at++
                    }
                }
                lines += PageText.Line(lineStart, at, line.box, block.direction, line.rtl, pageBlocks.size)
            }
            pageBlocks += PageText.Block(firstLine, lines.size, block.lines.map { it.box }.reduce(TextBox::union), block.direction)
        }
        return PageText(width, height, codes, starts, ends, heights, joints, lineOf, lines, pageBlocks, main)
    }

    /** Whether the next line goes on with the sentence or starts something new. */
    private fun lineJoint(upper: Line, lower: Line, left: Float, right: Float): Byte {
        val first = lower.runs.first().glyphs
        if (first.first().code in BULLETS || startsListItem(upper, first)) return PageText.LINE
        val heights = maxOf(upper.box.height, lower.box.height) / minOf(upper.box.height, lower.box.height)
        if (heights > 1.12f) return PageText.LINE // A heading and the text under it.
        // The next word would still have fitted here, so the break is the author's own.
        val word = first.takeWhile { it === first.first() || !it.gapBefore }
        val wordWidth = word.maxOf { it.box.right } - word.minOf { it.box.left }
        val room = if (upper.rtl) upper.box.left - left else right - upper.box.right
        return if (room > wordWidth + upper.box.height * .5f) PageText.LINE else PageText.WRAP
    }

    /** "3 Where …" after a finished sentence. */
    private fun startsListItem(upper: Line, first: List<Glyph>): Boolean {
        val digits = first.takeWhile { Character.isDigit(it.code) }.size
        if (digits !in 1..3 || digits == first.size) return false
        val mark = first[digits].code == '.'.code || first[digits].code == ')'.code
        val next = first.getOrNull(if (mark) digits + 1 else digits) ?: return false
        return next.gapBefore && upper.runs.last().glyphs.last().code in SENTENCE_ENDS
    }

    internal companion object {
        /** Gaps are in heights of the line. Inside one run of characters: */
        private const val MAX_RUN_GAP = 1.5f

        /** Between pieces the document wrote one after another: an icon, a row of words. */
        private const val MAX_WRITTEN_GAP = 3f

        /** Between pieces written at different times that visibly touch. */
        private const val MAX_TOUCHING_GAP = .3f

        /** The same, unless the lines around show a gutter here. */
        private const val MAX_LINE_GAP = .85f

        /** From the number of a list item to its words. */
        private const val MAX_MARKER_GAP = 2f

        /** A blank to fill in. */
        private const val MAX_BLANK = 14f
        private const val MAX_ORDERED_BLOCKS = 250
        /** Every pair of these is compared and most are remembered. */
        private const val MAX_COMPARED_BLOCKS = 1_000
        private val SENTENCE_ENDS = ".!?:;)…".map { it.code }.toSet()
        private val BULLETS = "•‣▪▫●○◦■□✓✔➤►".map { it.code }.toSet()

        fun isSpace(code: Int): Boolean = Character.isWhitespace(code) || Character.isSpaceChar(code) ||
            code == 0x200B || code == 0xFEFF || code == 0

        fun isRtl(code: Int): Boolean = when (Character.getDirectionality(code)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
            else -> false
        }
    }
}
