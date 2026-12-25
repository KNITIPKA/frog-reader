package androidx.pdf.view

import org.junit.Assert.assertEquals
import org.junit.Test

class SidewaysPanTest {
    @Test fun `the lock holds one finger and lets two move the page`() {
        assertEquals(0, sidewaysPan(40, locked = true, pointerCount = 1))
        assertEquals(40, sidewaysPan(40, locked = true, pointerCount = 2))
        assertEquals(-40, sidewaysPan(-40, locked = false, pointerCount = 1))
    }

    @Test fun `a roughly vertical fling is straight whatever way it leans`() {
        for (x in listOf(-900f, 900f)) for (y in listOf(-3000f, 3000f)) {
            assertEquals(0f, sidewaysFling(x, y, locked = false, verticalRatio = 1.5f), 0f)
        }
    }

    @Test fun `a slanted fling goes sideways only without the lock`() {
        assertEquals(-2500f, sidewaysFling(-2500f, 3000f, locked = false, verticalRatio = 1.5f), 0f)
        assertEquals(0f, sidewaysFling(-2500f, 3000f, locked = true, verticalRatio = 1.5f), 0f)
    }
}
