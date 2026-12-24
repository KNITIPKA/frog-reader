package com.example.frogreader.ui.library

import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfStopsTest {
    private val stops = ShelfStops().apply { peek = 600f; full = 1000f }

    @Test fun followsFingerAcrossFittedHeight() {
        val down = stops.move(2f, 550f)
        assertEquals(450f, stops.height(down), .01f)
        assertEquals(2f, stops.move(down, -550f), .001f)
        assertEquals(0f, stops.move(1f, 900f), .001f)
        assertEquals(2f, stops.move(1f, -900f), .001f)
    }

    @Test fun shortDragsReboundAndDeliberatePullsChangeHeight() {
        assertEquals(1, stops.settle(.9f, false, 0f))
        assertEquals(1, stops.settle(1.15f, false, 0f))
        assertEquals(2, stops.settle(1.5f, false, 0f))
        assertEquals(2, stops.settle(1.9f, true, 0f))
        assertEquals(1, stops.settle(1.5f, true, 0f))
        assertEquals(0, stops.settle(.5f, true, 0f))
    }

    @Test fun flickMovesOneStopUnlessAlreadyPastDismissThreshold() {
        assertEquals(2, stops.settle(1.01f, false, -980f))
        assertEquals(1, stops.settle(1.95f, true, 980f))
        assertEquals(0, stops.settle(.95f, false, 980f))
        assertEquals(0, stops.settle(.4f, true, 980f))
        assertEquals(1, stops.settle(.45f, false, -980f))
    }

    @Test fun pixelsAndPositionsAgreeOnBothStretches() {
        for (height in listOf(0f, 300f, 600f, 800f, 1000f)) assertEquals(height, stops.height(stops.position(height)), .01f)
        // A folder whose books already fill the screen has no second stretch.
        val fitted = ShelfStops().apply { peek = 600f; full = 600f }
        assertEquals(1f, fitted.position(600f), .001f)
    }
}
