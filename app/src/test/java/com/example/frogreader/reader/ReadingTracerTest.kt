package com.example.frogreader.reader

import com.example.frogreader.data.db.ReadingTrace
import com.example.frogreader.data.db.TraceKind
import com.example.frogreader.ui.reader.ReaderPlace
import com.example.frogreader.ui.reader.ReadingTracer
import com.example.frogreader.ui.reader.TextMix
import com.example.frogreader.ui.reader.TracedText
import com.example.frogreader.ui.reader.countWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReadingTracerTest {
    /** Items of 100 words, ten to a chapter; a place inside an item is counted in words. */
    private object Text : TracedText {
        override fun words(from: ReaderPlace, to: ReaderPlace) = (to.item - from.item) * 100 + to.char - from.char
        override fun mix(from: ReaderPlace, to: ReaderPlace): () -> TextMix = { looked++; TextMix(to.item, 7) }
        var looked = 0
        override fun chapterAt(place: ReaderPlace) = place.item / 10
        override fun chapterTitle(chapter: Int) = "Part $chapter"
        override fun chapterAround(place: ReaderPlace) =
            (place.item % 10) * 100 + place.char to (10 - place.item % 10) * 100 - place.char
    }

    private var now = 0L
    @Before fun start() { Text.looked = 0 }
    private var reading = true
    private val written = mutableListOf<ReadingTrace>()
    private var writes = 0
    private val tracer = ReadingTracer("book", Text, { now }, { now }, { reading }) { written += it(); writes++ }

    private fun open(item: Int = 0) {
        tracer.moved(ReaderPlace(item), item / 100f)
        tracer.running(true)
    }

    private fun turnTo(item: Int, after: Long = 30_000, char: Int = 0) {
        now += after
        tracer.moved(ReaderPlace(item, char), item / 100f)
    }

    private fun of(kind: TraceKind) = written.filter { it.kind == kind.name }

    @Test fun `every page keeps its words and the time it was in front of the reader`() {
        open()
        turnTo(2, after = 40_000)
        turnTo(4, after = 50_000)
        assertEquals("nothing is written while pages are turned", 0, writes)
        assertEquals("and their text is not looked through", 0, Text.looked)
        tracer.running(false)
        assertEquals(listOf(200 to 40_000L, 200 to 50_000L), of(TraceKind.PAGE).map { it.words to it.millis })
        assertEquals(1, writes)
        assertEquals(listOf(2 to 7, 4 to 7), of(TraceKind.PAGE).map { it.spoken to it.sentences })
    }

    @Test fun `time under a panel does not count`() {
        open()
        now += 10_000
        tracer.running(false)
        now += 90_000
        tracer.running(true)
        turnTo(2, after = 5_000)
        tracer.running(false)
        assertEquals(listOf(15_000L), of(TraceKind.PAGE).map { it.millis })
    }

    @Test fun `a scroll adds up to stretches instead of a trace for every line`() {
        open()
        for (word in 1..300) turnTo(0, after = 200, char = word)
        tracer.running(false)
        assertEquals(listOf(60, 60, 60, 60, 60), of(TraceKind.PAGE).map { it.words })
        assertEquals(60_000L, of(TraceKind.PAGE).sumOf { it.millis })
    }

    @Test fun `turning back and leaping are told apart from reading`() {
        open(20)
        turnTo(22)
        turnTo(20)
        turnTo(22)
        tracer.leap()
        turnTo(24, after = 100)
        turnTo(80, after = 100)
        tracer.leap(back = true)
        tracer.running(false)
        assertEquals(2, of(TraceKind.PAGE).size)
        assertEquals(listOf(200), of(TraceKind.BACK).map { it.words })
        assertEquals(2, of(TraceKind.JUMP).size)
        assertEquals(1, of(TraceKind.RETURN).size)
    }

    @Test fun `opening a book at its saved place is not a leap`() {
        tracer.moved(ReaderPlace(0), 0f)
        open(70)
        turnTo(72)
        tracer.left()
        assertEquals(emptyList<ReadingTrace>(), of(TraceKind.JUMP))
        assertEquals(1, of(TraceKind.PAGE).size)
    }

    @Test fun `a chapter counts when it was read to its end`() {
        open(8)
        turnTo(10)
        turnTo(19, after = 500)
        turnTo(21, after = 500)
        tracer.running(false)
        assertEquals("the second one flew by", listOf("Part 0"), of(TraceKind.CHAPTER).map { it.detail })
    }

    @Test fun `it knows whether the book was put down at a chapter break`() {
        open(5)
        tracer.left()
        tracer.came()
        tracer.running(true)
        turnTo(10)
        tracer.left()
        assertEquals(listOf(TraceKind.LEFT_MIDWAY, TraceKind.LEFT_AT_EDGE), of(TraceKind.LEFT).map { it.detail })
    }

    @Test fun `a word sent to a dictionary is not leaving the book, and being away is measured once`() {
        open(5)
        tracer.used(TraceKind.DEFINE)
        now += 500
        tracer.left()
        tracer.left()
        now += 20_000
        tracer.came()
        tracer.came()
        tracer.running(false)
        assertEquals(listOf(TraceKind.LEFT_FOR_WORD), of(TraceKind.LEFT).map { it.detail })
        assertEquals(listOf(20_000L), of(TraceKind.CAME).map { it.millis })
    }

    @Test fun `looking around in a finished book leaves nothing behind`() {
        reading = false
        open()
        turnTo(2)
        tracer.leap()
        tracer.used(TraceKind.NOTE)
        tracer.left()
        assertEquals(emptyList<ReadingTrace>(), written)
    }

    @Test fun `little is lost when the phone closes the app`() {
        open()
        repeat(45) { turnTo((it + 1) * 2) }
        assertTrue(written.size >= 40)
    }

    @Test fun `words are counted in any script`() {
        assertEquals(4, countWords("Don’t panic, it's fine"))
        assertEquals(3, countWords("Їжа й мрії"))
        assertEquals(3, countWords("吾輩は猫である。"))
        assertEquals(3, countWords("책을 읽는 사람"))
        assertEquals(1, countWords("one two three", 4, 7))
        assertEquals(0, countWords(" — … "))
    }
}
