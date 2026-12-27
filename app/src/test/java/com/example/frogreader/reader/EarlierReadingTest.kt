package com.example.frogreader.reader

import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingStatus
import com.example.frogreader.ui.reader.EarlierReading
import com.example.frogreader.ui.reader.EarlierReading.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlierReadingTest {
    private fun opened(status: ReadingStatus) = EarlierReading().apply {
        opened(Book("book", "A book", format = BookFormat.EPUB, addedAtMillis = 1, status = status), null)
    }

    @Test fun `looking something up in a finished book is never taken for reading`() {
        val earlier = opened(ReadingStatus.FINISHED)
        for ((place, seconds) in listOf(.4f to 0L, .4f to 300L, .41f to 600L, .8f to 900L)) {
            assertEquals(Verdict.LOOKING, earlier.watch(place, seconds))
        }
        assertFalse(earlier.readAnew.value)
    }

    @Test fun `a finished book read on from its beginning is noticed after a minute`() {
        val earlier = opened(ReadingStatus.FINISHED)
        assertEquals(Verdict.LOOKING, earlier.watch(1f, 5))
        // What was spent before the beginning is put aside.
        assertEquals(Verdict.LOOKING, earlier.watch(0f, 0))
        assertEquals(Verdict.MAYBE, earlier.watch(.002f, 30))
        assertEquals(Verdict.READING, earlier.watch(.004f, 60))
        assertTrue(earlier.readAnew.value)
        // A jump away from there is a search again.
        assertEquals(Verdict.LOOKING, earlier.watch(.6f, 90))
        assertFalse(earlier.readAnew.value)
    }

    @Test fun `a finished book left lying at its beginning is not being read`() {
        val earlier = opened(ReadingStatus.FINISHED)
        earlier.watch(0f, 0)
        assertEquals(Verdict.MAYBE, earlier.watch(0f, 3_600))
    }

    @Test fun `an abandoned book is taken up wherever it is read on`() {
        val earlier = opened(ReadingStatus.ABANDONED)
        assertEquals(Verdict.MAYBE, earlier.watch(.4f, 0))
        assertEquals(Verdict.MAYBE, earlier.watch(.4f, 70))
        assertEquals(Verdict.MAYBE, earlier.watch(.41f, 40))
        assertEquals(Verdict.READING, earlier.watch(.41f, 60))
    }
}
