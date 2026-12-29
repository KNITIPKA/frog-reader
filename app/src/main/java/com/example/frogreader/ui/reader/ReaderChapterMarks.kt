package com.example.frogreader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.math.abs

/** The beginning of a chapter on the line of the book. The [id] stays the same when the pages are counted anew. */
internal data class ReaderChapterMark(val id: Int, val place: Float)

/** Closer together than this on average, every chapter can no longer be told from the next one. */
private const val ChapterRoom = 5f
/** Marks of a ruler are not there to be counted, so they stand wider. */
private const val MarkRoom = 7f
/** Two short chapters in a row: one mark is enough. At an end of the line a mark would leave a crumb of it. */
private const val MarkGap = 4f
private val MarkSteps = intArrayOf(5, 10, 20, 25, 50, 100, 200, 250, 500, 1000)

/**
 * What is marked on a line [width] dp long. All the chapters while there is room for them; then the parts they are in;
 * and in a book of hundreds of chapters without parts every fifth, tenth and so on, like on a ruler.
 */
internal fun readerChapterMarks(chapters: ReaderBookChapters, width: Float): List<ReaderChapterMark> {
    val all = (1 until chapters.size).filter { chapters.start(it) > 0f && chapters.start(it) < 1f }
    fun fits(count: Int) = count * MarkRoom <= width
    val chosen = if (all.size * ChapterRoom <= width) all else {
        val levels = all.map(chapters::level).distinct().sortedDescending().drop(1)
        levels.firstNotNullOfOrNull { level -> all.filter { chapters.level(it) <= level }.takeIf { it.size >= 3 && fits(it.size) } }
            ?: MarkSteps.firstOrNull { fits(all.size / it) }?.let { step -> all.filter { it % step == 0 } }.orEmpty()
    }
    var last = 0f
    return chosen.mapNotNull { index ->
        val place = chapters.start(index)
        if ((place - last) * width < MarkGap || (1f - place) * width < MarkGap) null else {
            last = place
            ReaderChapterMark(chapters.item(index), place)
        }
    }
}

/** The marks on their way: known ones go to their new places, new ones open, and those that are gone close. */
internal class ReaderMarksTravel(marks: List<ReaderChapterMark>) {
    private class Way(val id: Int, val from: Float, val to: Float, val sizeFrom: Float, val sizeTo: Float)

    private var target = marks
    private var ways = marks.map { Way(it.id, it.place, it.place, 1f, 1f) }
    var done = Animatable(1f, .002f)
        private set

    /** [seen] is false while the line is that of a chapter: nobody sees where the marks go. */
    fun moveTo(marks: List<ReaderChapterMark>, seen: Boolean) = Snapshot.withoutReadObservation {
        if (marks == target) return@withoutReadObservation
        if (seen) {
            val now = buildMap { forEach(done.value) { id, place, size -> if (size > .01f) put(id, place to size) } }
            val wanted = marks.mapTo(hashSetOf()) { it.id }
            ways = marks.map { mark ->
                val was = now[mark.id]
                Way(mark.id, was?.first ?: mark.place, mark.place, was?.second ?: 0f, 1f)
            } + now.filterKeys { it !in wanted }.map { (id, was) -> Way(id, was.first, was.first, was.second, 0f) }
        } else ways = marks.map { Way(it.id, it.place, it.place, 1f, 1f) }
        done = Animatable(if (seen) 0f else 1f, .002f)
        target = marks
    }

    fun forEach(done: Float, mark: (id: Int, place: Float, size: Float) -> Unit) = ways.forEach { way ->
        mark(way.id, way.from + (way.to - way.from) * done, way.sizeFrom + (way.sizeTo - way.sizeFrom) * done)
    }
}

/** They open one after another from the knob to both ends, and close the same way back. */
internal fun readerMarkRise(presence: Float, place: Float, knob: Float): Float {
    val farthest = maxOf(knob, 1f - knob).coerceAtLeast(.01f)
    return (presence * (1f + RiseSpread) - RiseSpread * abs(place - knob) / farthest).coerceIn(0f, 1f)
}

private const val RiseSpread = 1.2f
