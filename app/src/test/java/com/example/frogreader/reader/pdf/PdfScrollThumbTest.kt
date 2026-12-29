package com.example.frogreader.reader.pdf

import com.example.frogreader.ui.reader.pdf.heldShift
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfScrollThumbTest {
    @Test
    fun theOpenHandleLiesUnderTheFinger() {
        assertEquals(12f, heldShift(wanted = 12f, extra = 30f, above = 500f, below = 500f), 0f)
        assertEquals(-20f, heldShift(wanted = -20f, extra = 30f, above = 500f, below = 500f), 0f)
    }

    @Test
    fun atTheEndsOfItsWayItOpensAwayFromTheBars() {
        // At the very top it may only grow down, at the bottom only up.
        assertEquals(30f, heldShift(wanted = -20f, extra = 30f, above = 0f, below = 500f), 0f)
        assertEquals(-30f, heldShift(wanted = 20f, extra = 30f, above = 500f, below = 0f), 0f)
        // Nearly there, it is already half way aside.
        assertEquals(15f, heldShift(wanted = 0f, extra = 30f, above = 15f, below = 500f), 0f)
    }

    @Test
    fun aTrackShorterThanTheOpenHandleKeepsItInTheMiddle() {
        assertEquals(5f, heldShift(wanted = 40f, extra = 30f, above = 10f, below = 20f), 0f)
    }
}
