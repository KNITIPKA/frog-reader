package com.example.frogreader.reader.pdf

import com.example.frogreader.ui.reader.pdf.pdfDragReleaseTarget
import com.example.frogreader.ui.reader.pdf.pdfDragTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfSinglePageDragTest {
    @Test fun `short slow drags return to the current sheet`() {
        assertEquals(0, pdfDragTarget(0.2f, -100f, 500f))
        assertEquals(0, pdfDragTarget(-0.2f, 100f, 500f))
    }
    @Test fun `dragging a quarter page commits in physical PDF order`() {
        assertEquals(1, pdfDragTarget(0.25f, 0f, 500f))
        assertEquals(-1, pdfDragTarget(-0.25f, 0f, 500f))
    }
    @Test fun `a flick commits early and reversing velocity returns to the current sheet`() {
        assertEquals(1, pdfDragTarget(0.1f, -800f, 500f))
        assertEquals(0, pdfDragTarget(0.1f, 800f, 500f))
        assertEquals(0, pdfDragTarget(0f, 800f, 500f))
    }
    @Test fun `invalid motion cannot navigate`() {
        assertEquals(0, pdfDragTarget(Float.NaN, 0f, 500f))
        assertEquals(0, pdfDragTarget(0.4f, Float.POSITIVE_INFINITY, 500f))
    }

    @Test fun `rapid consecutive forward flicks during settle advance without stalling`() {
        // Grabbed at 35% of 0 -> 1 settle and flicked left again: advances to page 2.
        assertEquals(2, pdfDragReleaseTarget(
            startPage = 0, initialOffset = 0.35f, intendedOffset = 0.55f,
            velocityX = -1200f, minimumVelocity = 500f, settlingTarget = 1, pageCount = 10,
        ))
        // Grabbed at 65% of 0 -> 1 settle (currentPage=1, offset=-0.35) and flicked left by 0.20:
        // intendedOffset is still negative (-0.15), yet must advance to page 2!
        assertEquals(2, pdfDragReleaseTarget(
            startPage = 1, initialOffset = -0.35f, intendedOffset = -0.15f,
            velocityX = -1200f, minimumVelocity = 500f, settlingTarget = 1, pageCount = 10,
        ))
    }

    @Test fun `rapid consecutive backward flicks during settle advance without stalling`() {
        // Grabbed at 1.65 of 2 -> 1 settle and flicked right again: advances to page 0.
        assertEquals(0, pdfDragReleaseTarget(
            startPage = 2, initialOffset = -0.35f, intendedOffset = -0.55f,
            velocityX = 1200f, minimumVelocity = 500f, settlingTarget = 1, pageCount = 10,
        ))
        // Grabbed at 1.35 of 2 -> 1 settle (currentPage=1, offset=+0.35) and flicked right by 0.20:
        assertEquals(0, pdfDragReleaseTarget(
            startPage = 1, initialOffset = 0.35f, intendedOffset = 0.15f,
            velocityX = 1200f, minimumVelocity = 500f, settlingTarget = 1, pageCount = 10,
        ))
    }

    @Test fun `reversing a flick mid-settle returns cleanly without overshooting`() {
        // Settling 0 -> 1, grabbed at 0.35 and flicked right to cancel: returns to 0 (not -1).
        assertEquals(0, pdfDragReleaseTarget(
            startPage = 0, initialOffset = 0.35f, intendedOffset = 0.15f,
            velocityX = 1200f, minimumVelocity = 500f, settlingTarget = 1, pageCount = 10,
        ))
        // Settling 1 -> 0, grabbed at 0.65 and flicked left to cancel: returns to 1 (not 2).
        assertEquals(1, pdfDragReleaseTarget(
            startPage = 1, initialOffset = -0.35f, intendedOffset = -0.15f,
            velocityX = -1200f, minimumVelocity = 500f, settlingTarget = 0, pageCount = 10,
        ))
    }

    @Test fun `release targets stay clamped within document page bounds`() {
        assertEquals(0, pdfDragReleaseTarget(
            startPage = 0, initialOffset = 0f, intendedOffset = -0.2f,
            velocityX = 1200f, minimumVelocity = 500f, settlingTarget = null, pageCount = 5,
        ))
        assertEquals(4, pdfDragReleaseTarget(
            startPage = 4, initialOffset = 0f, intendedOffset = 0.2f,
            velocityX = -1200f, minimumVelocity = 500f, settlingTarget = null, pageCount = 5,
        ))
    }
}
