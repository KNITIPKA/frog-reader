package com.example.frogreader.ui.library

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfDateTest {
    @Test
    fun `the day is read out of the date a PDF carries`() {
        val day = LocalDate.of(2026, 3, 9)
        for (raw in listOf("D:20260309210436Z", "D:20260309210436+03'00'", "20260309", " D:20260309 ")) assertEquals(raw, day, pdfDate(raw))
    }

    @Test
    fun `a date that is not a day is left out`() {
        for (raw in listOf(null, "", "D:2026", "D:20261399", "D:00000000000000", "Monday, 9 March")) assertNull(raw, pdfDate(raw))
    }
}
