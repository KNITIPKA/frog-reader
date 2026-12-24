package com.example.frogreader.ui.components

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import com.example.frogreader.ui.profile.QUEUE_LATER_KEY
import com.example.frogreader.ui.profile.queueListIndex
import org.junit.Assert.*
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class ListReorderTest {
    private val list: LazyListState = mock()
    private val layout: LazyListLayoutInfo = mock()
    private val reorder = ListReorder(list, firstStays = true, listIndex = ::queueListIndex)
    private val keys = listOf("a", "b", "c", "d")

    init {
        whenever(list.layoutInfo).thenReturn(layout)
        whenever(layout.viewportStartOffset).thenReturn(0)
        whenever(layout.viewportEndOffset).thenReturn(800)
        show()
    }

    /** A large first card, the label, then three rows of 80 with a gap of 3. */
    private fun show(from: Int = 0, scroll: Int = 0) {
        val all = listOf("a" to (0 to 200), QUEUE_LATER_KEY to (203 to 30), "b" to (236 to 80), "c" to (319 to 80), "d" to (402 to 80))
        val items = all.withIndex().drop(from).map { (index, item) ->
            mock<LazyListItemInfo>().also {
                whenever(it.key).thenReturn(item.first)
                whenever(it.index).thenReturn(index)
                whenever(it.offset).thenReturn(item.second.first - scroll)
                whenever(it.size).thenReturn(item.second.second)
            }
        }
        whenever(layout.visibleItemsInfo).thenReturn(items)
    }

    private fun begin(key: String) {
        assertTrue(reorder.start(key, keys.indexOf(key), pointer = 0f))
        reorder.rowStep = 83f
    }

    @Test fun `books keep the label out of their numbering`() {
        assertEquals(listOf(0, 2, 3), (0..2).map(::queueListIndex))
    }

    @Test fun `numbers shown during a drag match the order after it`() {
        for (from in keys.indices) for (target in keys.indices) {
            val result = keys.toMutableList().apply { add(target, removeAt(from)) }
            assertEquals(keys.map { result.indexOf(it) }, keys.indices.map { indexAfterDrop(it, from, target) })
        }
    }

    @Test fun `rows step aside for a row and the first card never moves`() {
        assertEquals(listOf(0, 0, -1, -1), keys.indices.map { stepAside(it, from = 1, target = 3, firstStays = true) })
        assertEquals(listOf(0, 1, 1, 0), keys.indices.map { stepAside(it, from = 3, target = 0, firstStays = true) })
        assertEquals(listOf(0, 0, 0, 0), keys.indices.map { stepAside(it, from = 2, target = 2, firstStays = true) })
    }

    @Test fun `carrying the first card opens a gap below the drop point`() {
        assertEquals(listOf(0, 0, 0, 1), keys.indices.map { stepAside(it, from = 0, target = 2, firstStays = true) })
        assertEquals(listOf(0, 0, 0, 0), keys.indices.map { stepAside(it, from = 0, target = 0, firstStays = true) })
    }

    @Test fun `target follows the finger over cards that have not moved`() {
        begin("b")
        assertFalse(reorder.updateTarget(keys))
        reorder.dragBy(90f)
        assertTrue(reorder.updateTarget(keys))
        assertEquals(2, reorder.target)
        assertFalse(reorder.updateTarget(keys))
        reorder.dragBy(-90f)
        assertTrue(reorder.updateTarget(keys))
        assertEquals(1, reorder.target)
    }

    @Test fun `reaching into the lower part of the first card takes its place`() {
        begin("b")
        reorder.dragBy(-140f)
        assertTrue(reorder.updateTarget(keys))
        assertEquals(0, reorder.target)
    }

    @Test fun `first card shrinks after a clear movement and does not flicker at the border`() {
        begin("a")
        reorder.dragBy(20f)
        assertFalse(reorder.compact)
        reorder.dragBy(20f)
        assertTrue(reorder.compact)
        reorder.dragBy(-15f)
        assertTrue(reorder.compact)
        reorder.dragBy(-20f)
        assertFalse(reorder.compact)
    }

    @Test fun `books scrolled out above still count`() {
        begin("d")
        show(from = 3, scroll = 300)
        reorder.dragBy(-300f)
        reorder.updateTarget(keys)
        assertEquals(3, reorder.target)
        reorder.dragBy(-90f)
        reorder.updateTarget(keys)
        assertEquals(2, reorder.target)
    }

    @Test fun `held card stays under the finger while the list scrolls`() {
        begin("c")
        reorder.dragBy(50f)
        assertEquals(369f, 319f + reorder.translation("c", 0f), 0f)
        show(scroll = 40)
        assertEquals(369f, 279f + reorder.translation("c", 0f), 0f)
    }

    @Test fun `released cards start from the place where they were painted`() {
        begin("b")
        reorder.dragBy(100f)
        reorder.updateTarget(keys)
        reorder.translation("b", 0f)
        assertEquals(-83f, reorder.translation("c", -83f), 0f)
        reorder.release(2)
        assertNull(reorder.id)
        assertTrue(reorder.active)
        // Whatever the list measures next, nothing has moved on screen yet.
        show(scroll = 25)
        assertEquals(336f, 211f + reorder.translation("b", 0f), 0f)
        assertEquals(236f, 294f + reorder.translation("c", 0f), 0f)
        reorder.stop()
        assertFalse(reorder.active)
        assertEquals(0f, reorder.translation("b", 50f), 0f)
    }

    @Test fun `a card caught on its way home goes on from where it is seen`() {
        begin("b")
        reorder.dragBy(100f)
        reorder.updateTarget(keys)
        reorder.translation("b", 0f)
        reorder.release(2)
        assertTrue(reorder.start("b", 1, pointer = 336f))
        assertEquals("b", reorder.id)
        assertEquals(336f, 236f + reorder.translation("b", 0f), 0f)
    }

    @Test fun `a second finger cannot take another card`() {
        begin("b")
        assertFalse(reorder.start("c", 2, 0f))
        assertEquals("b", reorder.id)
    }

    @Test fun `held card stays under the finger when its own place has run out of view`() {
        begin("b")
        reorder.dragBy(200f)
        show(from = 3, scroll = 300)
        // The list keeps the row alive somewhere above: only its real place can tell how far away it is.
        assertEquals(436f, -83f + reorder.translation("b", 0f, place = -83f), 0f)
        assertEquals(436f, -600f + reorder.translation("b", 0f, place = -600f), 0f)
        reorder.release(3)
        show()
        assertEquals(436f, 236f + reorder.translation("b", 0f), 0f)
    }

    @Test fun `without a large first card every row steps aside`() {
        assertEquals(listOf(1, 1, 0, 0), keys.indices.map { stepAside(it, from = 2, target = 0, firstStays = false) })
        assertEquals(listOf(0, -1, -1, 0), keys.indices.map { stepAside(it, from = 0, target = 2, firstStays = false) })
    }

    @Test fun `a row with peers moves among them only`() {
        val log = ListReorder(list)
        assertTrue(log.start("c", 2, pointer = 350f, within = 1..2, edges = "b" to "c"))
        log.dragBy(-300f)
        assertTrue(log.updateTarget(keys))
        assertEquals(1, log.target)
        assertEquals(236f, 319f + log.translation("c", 0f), 0f)
        log.dragBy(700f)
        log.updateTarget(keys)
        assertEquals(2, log.target)
        assertEquals(319f, 319f + log.translation("c", 0f), 0f)
        assertEquals("its last peer is in view", 0f, log.scrollSpeed(60f, 750f), 0f)
    }

    @Test fun `edge scroll is proportional and bounded`() {
        assertTrue(reorder.start("b", 1, pointer = 700f))
        reorder.dragBy(70f)
        assertEquals(375f, reorder.scrollSpeed(60f, 750f), 0f)
        reorder.dragBy(200f)
        assertEquals(750f, reorder.scrollSpeed(60f, 750f), 0f)
        reorder.dragBy(-500f)
        assertEquals(0f, reorder.scrollSpeed(60f, 750f), 0f)
    }

    @Test fun `a row taken at the very edge does not start the list by itself`() {
        assertTrue(reorder.start("b", 1, pointer = 10f))
        assertEquals(0f, reorder.scrollSpeed(60f, 750f), 0f)
        reorder.dragBy(5f)
        assertEquals(0f, reorder.scrollSpeed(60f, 750f), 0f)
        reorder.dragBy(-11f)
        assertEquals(-75f, reorder.scrollSpeed(60f, 750f), 0f)
    }
}
