package com.example.frogreader.ui.reader

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Chapters of the book in the coordinates of its progress. Where pages are counted, a chapter runs from its first page
 * to its last one, so that its line is empty on the first and full on the last. Otherwise it runs up to the next chapter.
 */
internal class ReaderBookChapters private constructor(
    private val items: IntArray,
    private val starts: FloatArray,
    private val pages: IntArray?,
    private val levels: IntArray,
    val pageCount: Int?,
) {
    val size: Int get() = starts.size

    fun item(index: Int): Int = items[index]

    fun start(index: Int): Float = starts[index]

    /** How deep in the contents it is: a part has a smaller number than its chapters. */
    fun level(index: Int): Int = levels[index]

    fun end(index: Int): Float = when {
        pages != null -> fraction(if (index >= size - 1) requireNotNull(pageCount) - 1 else pages[index + 1] - 1)
        index >= size - 1 -> 1f
        // Just short of the next chapter: the end of a line must not lead out of its chapter.
        else -> starts[index] + (starts[index + 1] - starts[index]) * .998f
    }

    /** A page turned halfway already belongs to the chapter whose name is shown. */
    fun indexAt(fraction: Float): Int {
        val value = readerProgressVisualFraction(fraction)
        return if (pages != null) pages.lastAtOrBefore(page(value)) else {
            var last = 0
            var beyond = size
            while (beyond - last > 1) {
                val middle = (last + beyond) / 2
                if (starts[middle] <= value) last = middle else beyond = middle
            }
            last
        }
    }

    fun indexOfItem(item: Int): Int = items.lastAtOrBefore(item)

    /** The place in the book as a part of the chapter. A chapter of one page has been seen whole. */
    fun within(index: Int, fraction: Float): Float {
        val start = start(index)
        val length = end(index) - start
        return if (length <= 0f) 1f else ((readerProgressVisualFraction(fraction) - start) / length).coerceIn(0f, 1f)
    }

    /**
     * The line of the chapter while pages turn. Inside a chapter it moves with the page all the way. Between chapters
     * there is no way to go: the line of one gives way to the line of the other, in step with the turn.
     */
    fun alongTurn(turn: ReaderPageTurn): ReaderChapterLine {
        val from = indexAt(turn.from)
        val to = indexAt(turn.to)
        val here = within(from, turn.from)
        val there = within(to, turn.to)
        return when {
            turn.turned <= 0f || here == there -> ReaderChapterLine(here)
            from == to -> ReaderChapterLine(here + (there - here) * turn.turned)
            else -> ReaderChapterLine(here, there, turn.turned)
        }
    }

    /** The two pages around a place between them. Known only where pages are counted. */
    fun turnAt(fraction: Float): ReaderPageTurn? {
        val last = (pageCount ?: return null) - 1
        val place = readerProgressVisualFraction(fraction) * last
        // What a division left over is not a turn.
        val page = place.roundToInt().takeIf { abs(place - it) < .004f } ?: place.toInt()
        return ReaderPageTurn(fraction(page), fraction((page + 1).coerceAtMost(last)), (place - page).coerceAtLeast(0f).takeIf { it >= .004f } ?: 0f)
    }

    /** The other way round: a place on the line of the chapter as a place in the book. */
    fun inBook(index: Int, part: Float): Float = start(index) + readerProgressVisualFraction(part) * (end(index) - start(index)).coerceAtLeast(0f)

    fun pagesLeft(index: Int, fraction: Float): Int? =
        if (pageCount == null) null else (page(end(index)) - page(fraction)).coerceAtLeast(0)

    private fun page(fraction: Float) = ReaderNavigationPolicy.progressTargetIndex(fraction, 0, requireNotNull(pageCount) - 1)

    private fun fraction(page: Int) = page.toFloat() / (requireNotNull(pageCount) - 1).coerceAtLeast(1)

    private fun IntArray.lastAtOrBefore(value: Int): Int {
        val found = binarySearch(value)
        return (if (found >= 0) found else -found - 2).coerceAtLeast(0)
    }

    companion object {
        /** [firstPageOf] finds the first page that begins with this item or a later one. */
        fun ofPages(items: List<Int>, pageCount: Int, levelOf: (Int) -> Int = { 0 }, firstPageOf: (Int) -> Int): ReaderBookChapters {
            val last = (pageCount - 1).coerceAtLeast(1)
            // A chapter that begins and ends inside one page has no page of its own.
            val placed = items.map { it to firstPageOf(it) }.filter { it.second in 0 until pageCount }
            val kept = placed.keepLast { it.second }
            val pages = IntArray(kept.size.coerceAtLeast(1)) { if (it == 0) 0 else kept[it].second }
            return ReaderBookChapters(
                IntArray(pages.size) { kept.getOrNull(it)?.first ?: 0 }, FloatArray(pages.size) { pages[it].toFloat() / last }, pages,
                placed.levels(pages.size, levelOf), pageCount,
            )
        }

        fun ofFractions(items: List<Int>, levelOf: (Int) -> Int = { 0 }, fractionOf: (Int) -> Float): ReaderBookChapters {
            val placed = items.map { it to fractionOf(it) }.filter { it.second.isFinite() && it.second in 0f..1f }.sortedBy { it.second }
            val kept = placed.keepLast { it.second }
            val size = kept.size.coerceAtLeast(1)
            return ReaderBookChapters(
                IntArray(size) { kept.getOrNull(it)?.first ?: 0 }, FloatArray(size) { if (it == 0) 0f else kept[it].second }, null,
                placed.levels(size, levelOf), null,
            )
        }

        /** A part and its first chapter often begin in one place, and that place is where the part begins. */
        private fun <K> List<Pair<Int, K>>.levels(size: Int, levelOf: (Int) -> Int): IntArray {
            val levels = groupBy({ it.second }, { levelOf(it.first) }).values.map { it.min() }
            return IntArray(size) { levels.getOrElse(it) { 0 } }
        }

        private fun <T, K> List<T>.keepLast(key: (T) -> K): List<T> =
            filterIndexed { index, value -> index == lastIndex || key(this[index + 1]) != key(value) }
    }
}

/** The knob is a thin upright bar, and the line keeps clear of it on both sides. */
internal const val ProgressKnobWidth = 4f
internal const val ProgressKnobGap = 4f
private const val ProgressEndClearance = ProgressKnobWidth / 2 + ProgressKnobGap + 6f

/** The line and the middle of its knob, measured in dp. At its very ends the line stops at the knob instead of leaving a crumb. */
internal data class ReaderProgressRail(val knob: Float, val lineStart: Float, val lineEnd: Float) {
    companion object {
        fun of(width: Float, fraction: Float): ReaderProgressRail {
            val knob = ProgressKnobWidth / 2 + readerProgressVisualFraction(fraction) * (width - ProgressKnobWidth).coerceAtLeast(0f)
            return ReaderProgressRail(
                knob = knob,
                lineStart = if (knob < ProgressEndClearance) knob else 0f,
                lineEnd = if (width - knob < ProgressEndClearance) knob else width,
            )
        }
    }
}

/** A turn between two places of the book, [turned] of the way from 0 to 1. */
internal data class ReaderPageTurn(val from: Float, val to: Float, val turned: Float)

/** What is drawn: one line, or on the way to another chapter two of them, the [next] one already seen for [change]. */
internal data class ReaderChapterLine(val part: Float, val next: Float = part, val change: Float = 0f) {
    val shown: Float get() = if (change < .5f) part else next
}

/** What the line shows, to tell a page turn it goes along with from a jump it has to travel. */
internal data class ReaderLinePlace(
    val chapters: ReaderBookChapters,
    val wholeBook: Boolean,
    val chapter: Int,
    val bookFraction: Float,
    val line: Float,
    val paged: Boolean,
    /** Chosen on the line and not reached yet. */
    val held: Boolean,
    /** On the way to a place chosen elsewhere: with the arrows, in the contents. */
    val seeking: Boolean,
)

internal fun readerLineJumps(before: ReaderLinePlace, now: ReaderLinePlace): Boolean = when {
    before.chapters !== now.chapters || before.wholeBook != now.wholeBook || before.held != now.held -> true
    before.seeking || now.seeking -> true
    !now.paged -> abs(now.line - before.line) >= .01f
    now.chapters.pageCount != null -> abs(now.bookFraction - before.bookFraction) * (now.chapters.pageCount - 1) >= .9f
    else -> !now.wholeBook && abs(before.chapter - now.chapter) > 1
}

/** Keep the pager's fractional position throughout a drag, settle or cancelled turn. */
internal fun readerProgressVisualFraction(fraction: Float): Float =
    if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f

/** A short chapter jump still waits for navigation to reach the selected page/item. */
internal fun readerProgressSeekReached(actual: Float, target: Float, positionCount: Int?): Boolean {
    if (!actual.isFinite() || !target.isFinite()) return false
    return if (positionCount != null && positionCount > 0) {
        ReaderNavigationPolicy.progressTargetIndex(actual, 0, positionCount - 1) ==
            ReaderNavigationPolicy.progressTargetIndex(target, 0, positionCount - 1)
    } else abs(actual - target) <= 0.003f
}
