package com.example.frogreader.reader

import com.example.frogreader.ui.reader.ReaderBookChapters
import com.example.frogreader.ui.reader.ReaderChapterMark
import com.example.frogreader.ui.reader.ReaderMarksTravel
import com.example.frogreader.ui.reader.ReaderNavigationEntry
import com.example.frogreader.ui.reader.ReaderNavigationTarget
import com.example.frogreader.ui.reader.readerChapterLevels
import com.example.frogreader.ui.reader.readerChapterMarks
import com.example.frogreader.ui.reader.readerMarkRise
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderChapterMarksTest {
    private fun even(count: Int, levelOf: (Int) -> Int = { 0 }) =
        ReaderBookChapters.ofPages((0 until count).toList(), count * 10, levelOf) { it * 10 }

    @Test fun `every chapter but the first has a mark while there is room`() {
        assertEquals((1 until 38).toList(), readerChapterMarks(even(38), 280f).map { it.id })
        assertTrue(readerChapterMarks(even(1), 280f).isEmpty())
        // Little Women with its 47 chapters and the pages around them, on an ordinary phone.
        assertEquals((1 until 53).toList(), readerChapterMarks(even(53), 299f).map { it.id })
    }

    @Test fun `a crowded book shows its parts`() {
        val marks = readerChapterMarks(even(300) { if (it % 60 == 0) 0 else 1 }, 280f)
        assertEquals(listOf(60, 120, 180, 240), marks.map { it.id })
    }

    @Test fun `hundreds of chapters without parts are marked like a ruler`() {
        assertEquals((5 until 60 step 5).toList(), readerChapterMarks(even(60), 280f).map { it.id })
        val many = readerChapterMarks(even(2_334), 280f)
        assertTrue(many.size in 3..40)
        assertTrue(many.zipWithNext().all { (a, b) -> (b.place - a.place) * 280 >= 4f })
        assertTrue(many.all { it.id % many.first().id == 0 })
    }

    @Test fun `short chapters side by side share a mark`() {
        val chapters = ReaderBookChapters.ofPages(listOf(0, 400, 401, 402, 500), 1_000) { it }
        assertEquals(listOf(400, 500), readerChapterMarks(chapters, 280f).map { it.id })
    }

    @Test fun `a mark at the very end of the line leaves no crumb`() {
        val chapters = ReaderBookChapters.ofPages(listOf(0, 3, 500, 995), 1_000) { it }
        assertEquals(listOf(500), readerChapterMarks(chapters, 280f).map { it.id })
    }

    @Test fun `a part that begins together with its chapter keeps its level`() {
        val chapters = ReaderBookChapters.ofPages(listOf(0, 1, 2, 3), 100, { if (it == 1) 0 else 1 }) { listOf(0, 10, 10, 50)[it] }
        assertEquals(listOf(1, 0, 1), List(chapters.size, chapters::level))
        val navigation = listOf(0 to 0, 5 to 1, 41 to 0, 41 to 1, 90 to 1).map { (item, depth) ->
            ReaderNavigationEntry("Entry $item", depth, ReaderNavigationTarget.ReadingOrder(item, 0))
        }
        assertEquals(mapOf(0 to 0, 5 to 1, 40 to 0, 90 to 1), readerChapterLevels(navigation, listOf(0, 5, 40, 90)))
    }

    @Test fun `marks go from where they are seen to their new places`() = runBlocking {
        val travel = ReaderMarksTravel(listOf(ReaderChapterMark(1, .2f), ReaderChapterMark(2, .6f)))
        fun at(done: Float) = buildMap { travel.forEach(done) { id, place, size -> put(id, place to size) } }
        travel.moveTo(listOf(ReaderChapterMark(1, .4f), ReaderChapterMark(3, .8f)), seen = true)
        assertEquals(mapOf(1 to (.2f to 1f), 2 to (.6f to 1f), 3 to (.8f to 0f)), at(0f))
        assertEquals(mapOf(1 to (.4f to 1f), 2 to (.6f to 0f), 3 to (.8f to 1f)), at(1f))
        // Counted once more on the way: nothing jumps.
        travel.done.snapTo(.5f)
        val halfway = at(.5f)
        travel.moveTo(listOf(ReaderChapterMark(1, .1f), ReaderChapterMark(2, .7f), ReaderChapterMark(3, .8f)), seen = true)
        assertEquals(halfway, at(travel.done.value))
        // Behind the line of a chapter they are simply there.
        travel.moveTo(listOf(ReaderChapterMark(1, .3f)), seen = false)
        assertEquals(1f, travel.done.value)
        assertEquals(mapOf(1 to (.3f to 1f)), at(1f))
    }

    @Test fun `marks rise from the knob outwards`() {
        assertEquals(0f, readerMarkRise(0f, .5f, .5f))
        assertEquals(1f, readerMarkRise(1f, 1f, .3f), .001f)
        assertTrue(readerMarkRise(.4f, .35f, .3f) > readerMarkRise(.4f, .8f, .3f))
    }
}
