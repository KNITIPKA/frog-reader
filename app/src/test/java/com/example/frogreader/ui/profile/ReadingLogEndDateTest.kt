package com.example.frogreader.ui.profile

import com.example.frogreader.data.model.*
import org.junit.Assert.*
import org.junit.Test

class ReadingLogEndDateTest {
    private val ongoing = ReadingLogEntry("reading", "Book", source = ReadingLogSource.FROGREADER,
        status = ReadingLogStatus.IN_PROGRESS, lastOpenedAtMillis = 100, ratingHalfStars = 9, review = "My review")

    @Test fun `choosing an ending completes an ongoing FrogReader reading`() {
        val date = ReadingLogDate(2026, 10, 8)
        val completed = ongoing.withEditedEndDate(date)
        assertEquals(ReadingLogStatus.FINISHED, completed.status)
        assertEquals(date, completed.finishedOn)
        assertEquals(ongoing.lastOpenedAtMillis, completed.lastOpenedAtMillis)
        assertEquals(ongoing.review, completed.review)
        assertEquals(ongoing.ratingHalfStars, completed.ratingHalfStars)
    }

    @Test fun `correcting or forgetting an ending retains finished or abandoned status`() {
        for (status in listOf(ReadingLogStatus.FINISHED, ReadingLogStatus.ABANDONED)) {
            val entry = ongoing.copy(status = status, finishedOn = ReadingLogDate(2026, 10, 8), finishedAtMillis = 100)
            val corrected = entry.withEditedEndDate(ReadingLogDate(2026, 10, 9))
            assertEquals(status, corrected.status)
            assertEquals(ReadingLogDate(2026, 10, 9), corrected.finishedOn)
            assertNull(corrected.finishedAtMillis)
            assertEquals(status, entry.withEditedEndDate(null).status)
            assertNull(entry.withEditedEndDate(null).finishedOn)
        }
    }

    @Test fun `status changes do not turn last opened into a guessed ending`() {
        val completed = ongoing.withEditedStatus(ReadingLogStatus.FINISHED)
        assertNull(completed.finishedOn)
        val resumed = completed.withEditedEndDate(ReadingLogDate(2026, 10, 8)).withEditedStatus(ReadingLogStatus.IN_PROGRESS)
        assertNull(resumed.finishedOn)
        assertNull(resumed.finishedAtMillis)
        assertEquals(ReadingLogStatus.IN_PROGRESS, resumed.status)
    }

    @Test fun `trying another status and coming back keeps the original ending`() {
        val finished = ongoing.copy(status = ReadingLogStatus.FINISHED, finishedOn = ReadingLogDate(2026, 10, 8), finishedAtMillis = 100)
        val back = finished.withEditedStatus(ReadingLogStatus.IN_PROGRESS, finished).withEditedStatus(ReadingLogStatus.FINISHED, finished)
        assertEquals(finished, back)
        val abandoned = finished.withEditedStatus(ReadingLogStatus.ABANDONED, finished)
        assertEquals(finished.finishedOn, abandoned.finishedOn)
        assertNull(abandoned.finishedAtMillis)
    }

    @Test fun `days are counted from the first to the last one only for whole dates`() {
        val entry = ongoing.copy(status = ReadingLogStatus.FINISHED, startedOn = ReadingLogDate(2026, 10, 28), finishedOn = ReadingLogDate(2026, 11, 28))
        assertEquals(32, readingLogDays(entry))
        assertEquals(1, readingLogDays(entry.copy(finishedOn = entry.startedOn)))
        assertNull(readingLogDays(entry.copy(finishedOn = ReadingLogDate(2026, 11))))
        assertNull(readingLogDays(entry.copy(startedOn = null)))
    }
}
