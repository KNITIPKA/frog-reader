package com.example.frogreader.reader

import com.example.frogreader.ui.reader.ReaderTurnPace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTurnPaceTest {
    private var clock = 10_000L
    private val pace = ReaderTurnPace { clock }

    private fun after(gap: Long): Int? { clock += gap; return pace.nextTurnMillis() }

    @Test fun `calm turns keep the whole animation`() {
        assertNull(pace.nextTurnMillis())
        for (gap in listOf(500L, 900L, 20_000L)) assertNull(after(gap))
    }

    @Test fun `a quick turn fits before the next touch`() {
        pace.nextTurnMillis()
        for (gap in listOf(480L, 400L, 330L, 250L, 210L)) {
            val millis = checkNotNull(after(gap))
            assertTrue("$millis ms for a gap of $gap", millis in 100..(gap * .65f).toInt())
        }
    }

    @Test fun `only a series of very quick taps drops the animation`() {
        pace.nextTurnMillis()
        assertEquals(100, after(120))
        assertEquals(0, after(120))
        assertEquals(0, after(120))
    }

    @Test fun `an uneven finger does not switch the animation on and off`() {
        pace.nextTurnMillis(); after(150); after(150)
        for (gap in listOf(190L, 230L, 180L, 280L, 210L)) assertEquals(0, after(gap))
        assertTrue(checkNotNull(after(320)) > 0)
    }

    @Test fun `a pause brings the usual animation back`() {
        pace.nextTurnMillis(); after(100); after(100); after(100)
        assertNull(after(500))
        assertEquals(100, after(100))
    }
}
