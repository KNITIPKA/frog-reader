package androidx.pdf.selection.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionDragTest {
    private val pages = listOf("alpha beta gamma", "delta epsilon")

    private fun word(page: Int, at: Int): TextRange {
        val text = pages[page]
        val i = at.coerceAtMost(text.lastIndex)
        if (text[i] == ' ') return TextRange(TextPlace(page, at), TextPlace(page, at))
        val end = text.indexOf(' ', i).let { if (it < 0) text.length else it }
        return TextRange(TextPlace(page, text.lastIndexOf(' ', i) + 1), TextPlace(page, end))
    }

    private fun SelectionDrag.to(at: Int, page: Int = 0) = move(TextPlace(page, at), word(page, at))
    private fun range(start: Int, end: Int, endPage: Int = 0) = TextRange(TextPlace(0, start), TextPlace(endPage, end))
    private fun press() = word(0, 7).let { SelectionDrag(it, it) }
    private fun hold(edge: Int) = SelectionDrag(range(edge, edge), word(0, 7))

    @Test fun `the pressed word stays whichever way the finger goes`() {
        val drag = press()
        assertEquals(range(6, 16), drag.to(14))
        assertTrue(drag.movesEnd)
        assertEquals(range(6, 10), drag.to(8))
        assertEquals(range(0, 10), drag.to(2))
        assertFalse(drag.movesEnd)
    }

    @Test fun `a long press takes whole words there and back`() {
        val drag = press()
        for (at in listOf(12, 13, 15, 14, 12)) assertEquals(range(6, 16), drag.to(at))
        assertEquals("nothing of the next word is touched yet", range(6, 11), drag.to(11))
        for (at in listOf(4, 1, 3)) assertEquals(range(0, 10), drag.to(at))
    }

    @Test fun `a handle goes by letters in both directions`() {
        val end = hold(6)
        for (at in listOf(12, 13, 15, 14, 12, 8, 7)) assertEquals(range(6, at), end.to(at))
        val start = hold(10)
        for (at in listOf(4, 2, 3, 7, 1)) assertEquals(range(at, 10), start.to(at))
    }

    @Test fun `where an edge lands does not depend on the way it came`() {
        for (make in listOf(::press, { hold(6) })) for (at in 0..16) for (from in 0..16) {
            val straight = make().to(at)
            val around = make().run { to(from); to(16); to(at) }
            if (at !in 6..10) assertEquals("$from to $at", straight, around)
        }
    }

    @Test fun `it goes on to the next page`() {
        val drag = press()
        assertEquals(range(6, 5, endPage = 1), drag.to(3, page = 1))
        assertEquals(range(6, 16), drag.to(14))
    }

    @Test fun `a handle crosses the other one and never leaves nothing selected`() {
        val drag = hold(6)
        assertTrue(drag.movesEnd)
        assertFalse(drag.to(6).isEmpty)
        assertEquals(range(2, 6), drag.to(2))
        assertFalse(drag.movesEnd)
        assertFalse(drag.to(6).isEmpty)
        assertEquals(range(6, 14), drag.to(14))
    }

    @Test fun `a finger that slips while it is lifted moves nothing`() {
        val finger = SteadyFinger<String>(tremble = 3f)
        finger.accepted(0, 100f, 100f, "wo")
        assertFalse(finger.hasMoved(101f, 101f))
        finger.accepted(50, 140f, 100f, "word")
        finger.accepted(400, 144f, 102f, "words")
        finger.accepted(410, 148f, 104f, "words a")
        assertEquals("word", finger.lifted(420))
    }

    @Test fun `a finger lifted on its way keeps the last place`() {
        val finger = SteadyFinger<String>(tremble = 3f)
        for (i in 0..20) finger.accepted(i * 16L, i * 12f, 0f, "$i")
        assertNull(finger.lifted(325))
        assertNull("it rested long after the last change", SteadyFinger<String>(3f).apply { accepted(0, 0f, 0f, "a"); accepted(100, 50f, 0f, "b") }.lifted(900))
    }
}
