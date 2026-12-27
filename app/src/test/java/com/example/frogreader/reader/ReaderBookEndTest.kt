package com.example.frogreader.reader

import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogDate
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.ui.reader.CompletionDates
import com.example.frogreader.ui.reader.ReaderBookEnd
import com.example.frogreader.ui.reader.bookEndShare
import com.example.frogreader.ui.reader.completionDateText
import com.example.frogreader.ui.reader.completionDates
import com.example.frogreader.ui.reader.completionRhythm
import com.example.frogreader.ui.reader.smoothPart
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookEndTest {
    private val today = LocalDate.of(2026, 12, 27)

    @Test fun `the menus step aside for a finger and not for a jump`() {
        val end = ReaderBookEnd()
        assertFalse(end.moved(.5f, byReader = false))
        assertTrue(end.seen)
        assertFalse(end.reached)
        assertTrue(end.moved(.5f, byReader = true))
        assertTrue("letting go keeps it reached", !end.moved(.5f, byReader = false) && end.reached)
        assertFalse(end.moved(.05f, byReader = true))
        assertTrue(end.seen && !end.reached)
        end.moved(0f, byReader = true)
        assertFalse(end.seen)
    }

    @Test fun `the share of the screen follows the top of the last page`() {
        // A list with 100 px above its text: at rest the page starts at the very top of the screen.
        assertEquals(0f, bookEndShare(top = 900, viewportEnd = 900, viewportHeight = 1000))
        assertEquals(.5f, bookEndShare(top = 400, viewportEnd = 900, viewportHeight = 1000))
        assertEquals(1f, bookEndShare(top = -100, viewportEnd = 900, viewportHeight = 1000))
        assertEquals(1f, bookEndShare(top = -700, viewportEnd = 900, viewportHeight = 1000))
        assertEquals(0f, bookEndShare(top = 0, viewportEnd = 0, viewportHeight = 0))
        assertEquals(0f, smoothPart(.1f, .2f, .8f))
        assertEquals(.5f, smoothPart(.5f, .2f, .8f), .001f)
        assertEquals(1f, smoothPart(.9f, .2f, .8f))
    }

    @Test fun `days are counted only between two exact days`() {
        assertEquals(22, CompletionDates(ReadingLogDate(2026, 12, 6), ReadingLogDate(2026, 12, 27)).days)
        assertEquals(1, CompletionDates(ReadingLogDate(2026, 12, 27), ReadingLogDate(2026, 12, 27)).days)
        assertNull(CompletionDates(ReadingLogDate(2026, 11), ReadingLogDate(2026, 12, 27)).days)
        assertNull(CompletionDates(null, ReadingLogDate(2026, 12, 27)).days)
    }

    @Test fun `a book being finished right now ends today and an unremembered end stays unknown`() {
        val book = Book(id = "b", title = "B", author = null, format = BookFormat.EPUB, fileName = "b.epub", addedAtMillis = 0)
        val entry = ReadingLogEntry("r", "B", status = ReadingLogStatus.IN_PROGRESS, startedOn = ReadingLogDate(2026, 12, 6))
        assertEquals(CompletionDates(ReadingLogDate(2026, 12, 6), ReadingLogDate(2026, 12, 27)), completionDates(book, entry, today, ZoneOffset.UTC))
        assertNull(completionDates(book, entry.copy(status = ReadingLogStatus.FINISHED), today, ZoneOffset.UTC).end)
        assertNull(completionDates(book.copy(status = ReadingStatus.ABANDONED), entry, today, ZoneOffset.UTC).end)
    }

    @Test fun `the picture of the days counts only this reading and keeps the pauses`() {
        val dates = CompletionDates(ReadingLogDate(2026, 12, 6), ReadingLogDate(2026, 12, 9))
        fun read(day: String, seconds: Long, reading: String? = "r") = ReadingInterval("$day$seconds$reading", "s", "b", reading, 0, 0, day, seconds, 0f, 0f)
        val intervals = listOf(read("2026-12-05", 900), read("2026-12-06", 60), read("2026-12-06", 30), read("2026-12-09", 300), read("2026-12-07", 500, "older"))
        assertEquals(listOf(90L, 0L, 0L, 300L), completionRhythm(intervals, dates, "r", 390))
        assertNull("most of the time was not counted by days", completionRhythm(intervals, dates, "r", 4_000))
        assertNull(completionRhythm(intervals, dates.copy(start = null), "r", 390))
        assertNull(completionRhythm(intervals, CompletionDates(ReadingLogDate(2026, 12, 8), ReadingLogDate(2026, 12, 9)), "r", 390))
    }

    @Test fun `a long reading puts neighbouring days together and loses nothing`() {
        val first = LocalDate.of(2026, 1, 1)
        val intervals = (0L until 200).map { ReadingInterval("$it", "s", "b", "r", 0, 0, first.plusDays(it).toString(), 60, 0f, 0f) }
        val end = first.plusDays(199)
        val bars = completionRhythm(intervals, CompletionDates(ReadingLogDate(2026, 1, 1), ReadingLogDate(end.year, end.monthValue, end.dayOfMonth)), "r", 12_000)!!
        assertTrue(bars.size in 20..36)
        assertEquals(12_000L, bars.sum())
    }

    @Test fun `the year is told when one of the dates is in another one`() {
        val start = ReadingLogDate(2026, 12, 6)
        assertEquals("6 Dec", completionDateText(start, CompletionDates(start, ReadingLogDate(2026, 12, 27)), today))
        val old = CompletionDates(ReadingLogDate(2025, 11, 3), ReadingLogDate(2026, 1, 9))
        assertEquals("3 Nov 2025", completionDateText(old.start!!, old, today))
        assertEquals("9 Jan 2026", completionDateText(old.end!!, old, today))
        assertEquals("Dec 2026", completionDateText(ReadingLogDate(2026, 12), CompletionDates(ReadingLogDate(2026, 12), null), today))
    }
}
