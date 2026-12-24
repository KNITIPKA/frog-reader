package com.example.frogreader.ui.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class MenuPlaceTest {
    private val window = IntSize(400, 800)

    /** No room for a shadow here, so the window and the menu are the same box. */
    private fun place() = MenuPlace(room = 0, gap = 4, side = 8, end = 24)
    private fun MenuPlace.at(anchor: IntRect, height: Int) =
        calculatePosition(anchor, window, LayoutDirection.Ltr, IntSize(200, height))

    @Test fun `hangs under the button and starts where it starts`() =
        assertEquals(IntOffset(20, 104), place().at(IntRect(20, 60, 100, 100), 150))

    @Test fun `ends where the button ends when there is no room to the right`() =
        assertEquals(IntOffset(180, 104), place().at(IntRect(340, 60, 380, 100), 150))

    @Test fun `opens above near the bottom of the screen`() =
        assertEquals(IntOffset(20, 546), place().at(IntRect(20, 700, 100, 740), 150))

    @Test fun `a menu that grows stays on its side of the button`() {
        val place = place()
        val button = IntRect(20, 500, 100, 540)
        assertEquals(IntOffset(20, 544), place.at(button, 150))
        assertEquals(IntOffset(20, 476), place.at(button, 300))
    }

    @Test fun `the shadow does not move the menu`() {
        val place = MenuPlace(room = 16, gap = 4, side = 8, end = 24)
        assertEquals(IntOffset(4, 88), place.calculatePosition(IntRect(20, 60, 100, 100), window, LayoutDirection.Ltr, IntSize(232, 182)))
    }
}
