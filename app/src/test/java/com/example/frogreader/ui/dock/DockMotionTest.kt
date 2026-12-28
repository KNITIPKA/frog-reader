package com.example.frogreader.ui.dock

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DockMotionTest {
    private val book = icon("book")
    private val plus = icon("plus")
    private val person = icon("person")
    private val check = icon("check")

    private val home = listOf(
        item("library", book), item("add", plus, DockTone.ADD, width = 56.dp), item("profile", person, selected = true),
    )

    @Test fun tilesFillTheDockWithEqualGaps() {
        for (width in listOf(300f, 380f, 648f)) for (row in listOf(home, List(3) { item("$it", book) }, home.take(1))) {
            val spans = dockSpans(row)
            assertEquals(0f, spans.first().start.px(width, 1f), .01f)
            assertEquals(width, spans.last().end.px(width, 1f), .01f)
            spans.zipWithNext { a, b -> assertEquals(DockGap, b.start.px(width, 1f) - a.end.px(width, 1f), .01f) }
        }
    }

    @Test fun plusStaysInTheMiddleAndKeepsItsWidth() {
        val add = dockSpans(home)[1]
        assertEquals(162f, add.start.px(380f, 1f), .01f)
        assertEquals(218f, add.end.px(380f, 1f), .01f)
    }

    @Test fun plusOpensIntoTheAddButtonAndBack() {
        val wide = listOf(item("log:add", plus, DockTone.ACTION))
        assertArrayEquals(intArrayOf(1), matchDockTiles(home, wide))
        assertArrayEquals(intArrayOf(-1, 0, -1), matchDockTiles(wide, home))
    }

    @Test fun singleButtonGrowsOutOfTheChosenTab() {
        val tabs = listOf(item("info", book), item("reading", person, selected = true))
        assertArrayEquals(intArrayOf(1), matchDockTiles(tabs, listOf(item("save", check, DockTone.SAVE))))
        assertArrayEquals(intArrayOf(-1, 0), matchDockTiles(listOf(item("save", check, DockTone.SAVE)), tabs))
    }

    @Test fun firstSetupHandsItsButtonsToTheLibrary() {
        val finished = listOf(item("welcome:back", icon("left"), DockTone.QUIET), item("welcome:next", check, DockTone.SAVE))
        val library = listOf(item("library", book, selected = true), item("add", plus, DockTone.ADD, width = 56.dp), item("profile", person))
        // Back turns into Library and the last button into Profile. Nothing on stage becomes +: it grows in the seam.
        assertArrayEquals(intArrayOf(0, -1, 1), matchDockTiles(finished, library))
        // The first button makes room for Back at the start instead of becoming it.
        assertEquals(1, matchDockTiles(listOf(item("welcome:next", icon("right"), DockTone.SAVE)), finished).indexOf(0))
    }

    @Test fun collapsingAtTheEndsKeepsTheOutline() {
        assertEquals(0f, dockSeam(null, DockEdge(0f, 0f)).px(380f, 1f), .01f)
        assertEquals(380f, dockSeam(DockEdge(1f, 0f), null).px(380f, 1f), .01f)
    }

    @Test fun matchedTilesNeverCross() {
        val next = listOf(item("profile", person), item("library", book))
        val used = matchDockTiles(home, next).filter { it >= 0 }
        assertEquals(used.sorted(), used)
    }

    @Test fun lastPublisherWinsAndALeavingPartCannotClearIt() {
        val host = DockHost()
        val tabs = DockSpec(home)
        val save = DockSpec(listOf(item("save", check, DockTone.SAVE)))
        val page = Any()
        val editor = Any()
        host.publish("book", page, tabs)
        host.publish("book", editor, save)
        host.withdraw("book", page)
        assertSame(save, host.current("book"))
        host.withdraw("book", editor)
        assertNull(host.current("book"))
    }

    @Test fun pageAboveTheScreenTakesTheDockOver() {
        val host = DockHost()
        val list = DockSpec(home)
        host.publish("library", Any(), list)
        host.openPage("scan")
        assertNull(host.current("library"))
        host.closePage("other")
        assertNull(host.current("library"))
        host.closePage("scan")
        assertSame(list, host.current("library"))
    }

    private fun icon(name: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).build()

    private fun item(
        key: String, icon: ImageVector, tone: DockTone = DockTone.TAB, selected: Boolean = false, width: Dp? = null,
    ) = DockItem(key, icon, key, tone, selected, width = width, onClick = {})
}
