package com.example.frogreader.ui.stats

import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.ui.stats.insights.Phrase
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingStyleTest {
    /** A Sunday. */
    private val last = LocalDate.of(2026, 3, 29)

    private fun read(ago: Int, hour: Int, minutes: Int, book: String = "a"): ReadingInterval {
        val day = last.minusDays(ago.toLong())
        val start = day.atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        return ReadingInterval("$book$ago$hour", "$book$ago$hour", book, "log", start, start + minutes * 60_000L, day.toString(), minutes * 60L, .1f, .2f)
    }

    private fun known(rows: List<ReadingInterval>, daysRead: Int = 0) = styleOf(rows, daysRead, ZoneOffset.UTC) { "Title of $it" }
    private fun style(rows: List<ReadingInterval>) = known(rows).style
    /** Every other day, on two books, so that nothing else about them stands out. */
    private fun habit(hour: Int, minutes: Int) = (0..26 step 2).map { read(it, hour, minutes, if (it % 4 == 0) "a" else "b") }

    @Test fun `the hour names a reader`() {
        assertEquals(ReadingStyle.NIGHT_OWL, style(habit(0, 30)))
        assertEquals(ReadingStyle.EARLY_BIRD, style(habit(6, 30)))
        assertEquals(ReadingStyle.ONE_MORE_CHAPTER, style(habit(20, 30)))
        assertEquals(ReadingStyle.ANYTIME_READER, style(habit(14, 30)))
    }

    @Test fun `the length of a sitting names a reader`() {
        assertEquals(ReadingStyle.DEEP_DIVER, style(habit(14, 80)))
        assertEquals(ReadingStyle.SPRINT_READER, style(habit(14, 9)))
    }

    @Test fun `weekends need two weeks to be a habit`() {
        assertEquals(ReadingStyle.WEEKEND_VOYAGER, style((0..3).flatMap { listOf(read(it * 7, 14, 30), read(it * 7 + 1, 14, 30, "b")) }))
        assertEquals(ReadingStyle.ANYTIME_READER, style(listOf(read(0, 10, 30), read(0, 14, 30, "b"), read(1, 14, 30), read(2, 14, 20))))
    }

    @Test fun `reading nearly every day is steadier than anything about one day`() {
        val known = known((0..25).map { read(it, 14, 30) })
        assertEquals(ReadingStyle.STEADY_FLAME, known.style)
        assertEquals(listOf<Any>(26, StyleDays), known.note.args)
    }

    @Test fun `books name a reader`() {
        assertEquals(ReadingStyle.MANY_WORLDS, style((0..20).map { read(it, 14, 30, "abc"[it % 3].toString()) }))
        val one = known((0..18 step 2).map { read(it, 14, 30) })
        assertEquals(ReadingStyle.ONE_AT_A_TIME, one.style)
        assertEquals(listOf<Any>(100, "Title of a"), one.note.args)
    }

    @Test fun `little reading gets no big name`() {
        assertEquals(ReadingStyle.FIRST_PAGES, known(emptyList()).style)
        assertEquals(ReadingStyle.FIRST_PAGES, style(listOf(read(0, 0, 90))))
        assertEquals("days from before sessions were kept", ReadingStyle.ANYTIME_READER, known(emptyList(), daysRead = 40).style)
    }

    @Test fun `the number under the name is the one that earned it`() {
        val rows = habit(0, 30) + read(1, 14, 60)
        assertEquals(Phrase(com.example.frogreader.R.string.style_night_note, 88), known(rows).note)
    }
}
