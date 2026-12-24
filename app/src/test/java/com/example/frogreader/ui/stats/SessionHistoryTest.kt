package com.example.frogreader.ui.stats

import com.example.frogreader.data.db.ReadingInterval
import com.example.frogreader.data.db.SessionMark
import com.example.frogreader.data.db.splitDays
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.Bookmark
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionHistoryTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun row(start: String, seconds: Long, id: String = "a"): ReadingInterval {
        val instant = Instant.parse(start)
        return ReadingInterval(start, "session-$id", id, "pass", instant.toEpochMilli(),
            instant.plusSeconds(seconds).toEpochMilli(), instant.atZone(zone).toLocalDate().toString(),
            seconds, .1f, .6f)
    }

    @Test fun hourChangesRespectSkippedAndRepeatedClockHours() {
        val spring = hourSlices(listOf(row("2026-03-29T00:59:30Z", 90)), zone)
        assertEquals(listOf(1 to 30L, 3 to 60L), spring.map { it.hour to it.seconds })
        val autumn = hourSlices(listOf(row("2026-10-25T00:59:30Z", 90)), zone)
        assertEquals(listOf(2 to 30L, 2 to 60L), autumn.map { it.hour to it.seconds })
    }

    @Test fun midnightKeepsOneSessionAndOnePassageAcrossTwoDates() {
        val original = row("2026-11-01T22:59:50Z", 30)
        val rows = original.splitDays(zone)
        val time = rows.last().started
        val book = Book("a", "Book", format = BookFormat.EPUB, addedAtMillis = 0,
            bookmarks = listOf(Bookmark("b", 0, 0, "text", time)))
        val marks = listOf(SessionMark("Bookmark", "b", "a", "pass", time, original.session))
        val days = sessions(rows, mapOf("a" to book), true, marks)
        assertEquals(listOf(10L, 20L), days.map { it.seconds })
        assertEquals(listOf("text"), days.flatMap { it.passages })
        assertEquals(listOf("text"), days.last().passages)
        val today = sessions(rows.takeLast(1), mapOf("a" to book), true, marks)
        val hours = hourSlices(rows.takeLast(1), zone)
        assertEquals(today, sessionsAtHour(today, hours, 0))
        assertEquals(emptyList<Session>(), sessionsAtHour(today, hours, 1))
        val pass = sessions(rows, mapOf("a" to book), false, marks).single()
        assertEquals(30L, pass.seconds)
        assertEquals(listOf("text"), pass.passages)
    }

    @Test fun pausedTimeIsExcludedAndIdenticalTitlesStaySeparate() {
        val rows = listOf(row("2026-11-01T12:00:00Z", 20), row("2026-11-01T12:04:00Z", 40),
            row("2026-11-01T12:05:00Z", 10, "b"))
        val books = listOf("a", "b").associateWith { Book(it, "Book", format = BookFormat.EPUB, addedAtMillis = 0) }
        val list = sessions(rows, books, true)
        assertEquals(listOf("a", "b"), list.map { it.bookId })
        assertEquals(listOf(60L, 10L), list.map { it.seconds })
        assertEquals(70L, hourSlices(rows, zone).sumOf { it.seconds })
        val rhythm = readingRhythm(rows, zone)
        assertEquals(70L, rhythm.hours[13])
        assertEquals(2, rhythm.count)
        assertEquals(60L, rhythm.longest)
    }

    @Test fun weekdayTotalsUseExactlyFourCompletedWeeks() {
        val today = java.time.LocalDate.of(2026, 12, 22)
        val stats = com.example.frogreader.data.ReadingStats((0L..29L).associate { today.minusDays(it).toString() to 15L })
        assertEquals(List(7) { 60L }, weekdayTotals(stats, today))
    }
}
