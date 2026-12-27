package com.example.frogreader.reader

import com.example.frogreader.ui.reader.ReaderChangedDigits
import com.example.frogreader.ui.reader.readerChangedDigits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderCalmTextTest {
    @Test
    fun `only the digits that differ change`() {
        assertEquals(ReaderChangedDigits(1, 2, 2), readerChangedDigits("24 pages left", "23 pages left"))
        assertEquals(ReaderChangedDigits(1, 2, 2), readerChangedDigits("12/457", "13/457"))
        assertEquals(ReaderChangedDigits(0, 2, 2), readerChangedDigits("63% left", "57% left"))
    }

    @Test
    fun `a number may become longer or shorter`() {
        assertEquals(ReaderChangedDigits(0, 2, 1), readerChangedDigits("10 pages left", "9 pages left"))
        assertEquals(ReaderChangedDigits(0, 2, 3), readerChangedDigits("99/457", "100/457"))
        assertEquals(ReaderChangedDigits(1, 1, 2), readerChangedDigits("1/457", "11/457"))
        assertEquals(ReaderChangedDigits(0, 6, 6), readerChangedDigits("29/361", "32/420"))
    }

    @Test
    fun `other words are another phrase`() {
        assertNull(readerChangedDigits("2 pages left in chapter", "1 page left in chapter"))
        assertNull(readerChangedDigits("1 page left in chapter", "Last page of the chapter"))
        assertNull(readerChangedDigits("12/457", "12/457"))
    }
}
