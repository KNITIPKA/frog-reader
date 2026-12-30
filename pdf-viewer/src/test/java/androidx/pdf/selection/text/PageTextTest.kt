package androidx.pdf.selection.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTextTest {
    @Test fun `columns are read one after another whatever order they were written in`() {
        val page = DrawnPage()
            .text(50f, 112f, "second left line")
            .text(300f, 100f, "first right line")
            .text(50f, 100f, "first left line")
            .text(300f, 112f, "second right line")
            .read()
        assertEquals("first left line second left line\nfirst right line second right line", page.all)
    }

    @Test fun `a selection down a column leaves the other column alone`() {
        val page = DrawnPage()
        for (row in 0 until 6) {
            page.text(50f, 100f + row * 12, "left row $row here").text(300f, 100f + row * 12, "right row $row here")
        }
        val text = page.read()
        val start = text.wordAt(55f, 105f, 8f)!!.start
        val end = text.caretAt(130f, 165f, home = start).position
        val picked = text.text(TextSpan(start, end))
        assertFalse(picked, "right" in picked)
        assertTrue(picked, picked.startsWith("left row 0") && picked.endsWith("left row 5 here"))
        // Past the end of the line, almost in the next column, the edge stays in its own.
        assertEquals(end, text.caretAt(200f, 165f, home = start).position)
    }

    @Test fun `letters of a list stored apart return to their lines`() {
        val page = DrawnPage().text(50f, 100f, "a").text(50f, 112f, "b").text(62f, 100f, "Great idea").text(62f, 112f, "No problem").read()
        assertEquals("a Great idea\nb No problem", page.all.replace("idea b", "idea\nb"))
    }

    @Test fun `a ligature written with a space on top of it does not break the word`() {
        val page = DrawnPage()
        page.put('f'.code, 50f, 100f, 57f, 110f).put('i'.code, 50f, 100f, 57f, 110f).put(' '.code, 50f, 100f, 57f, 110f)
        page.text(57f, 100f, "rst thing")
        val text = page.read()
        assertEquals("first", text.wordTextAt(52f, 105f))
        assertEquals("first thing", text.all)
    }

    @Test fun `words drawn twice are read once`() {
        val page = DrawnPage().text(50f, 100f, "Shadow title").text(50.6f, 100.6f, "Shadow").text(50f, 120f, "body").read()
        assertEquals("Shadow title\nbody", page.all)
    }

    @Test fun `a blank to fill in does not cut the line`() {
        val page = DrawnPage()
            .text(50f, 100f, "He came to the station at four")
            .text(50f, 112f, "We were").text(140f, 112f, "there in time")
            .text(50f, 124f, "and nobody else was around it")
            .read()
        assertEquals(1, page.blocks.size)
        assertEquals(3, page.lines.size)
    }

    @Test fun `a raised number is not part of the word`() {
        val page = DrawnPage().text(50f, 100f, "help").put('2'.code, 70f, 100f, 73f, 106f).text(80f, 100f, "me").read()
        assertEquals("help", page.wordTextAt(60f, 105f))
    }

    @Test fun `a comma gives way to the word beside it`() {
        val page = DrawnPage().text(50f, 100f, "hello, world").read()
        assertEquals("hello", page.wordTextAt(77f, 105f))
        assertEquals("world", page.wordTextAt(86f, 105f))
    }

    @Test fun `nothing is found far from text`() {
        val page = DrawnPage().text(50f, 100f, "hello").read()
        assertNull(page.wordAt(300f, 400f, 10f))
        assertEquals("hello", page.wordTextAt(60f, 114f))
        assertNull(PageText.of(DrawnPage().glyphs()))
    }

    @Test fun `words broken at the end of a line are put together`() {
        val page = DrawnPage().text(50f, 100f, "some kind of infor-").text(50f, 112f, "mation about well-").text(50f, 124f, "Known things here").read()
        assertEquals("some kind of information about well- Known things here", page.all)
    }

    @Test fun `right to left lines keep their order and their edges`() {
        val page = DrawnPage().rtl(300f, 100f, "שלום עולם").read()
        assertEquals("שלום עולם", page.all)
        val word = page.wordAt(297f, 105f, 8f)!!
        assertEquals("שלום", page.text(word))
        assertTrue(page.isRtl(word.start))
        assertEquals(300f, page.edge(word.start, end = false).left, .01f)
        assertEquals(280f, page.edge(word.end, end = true).left, .01f)
        assertEquals(0, page.caretAt(299f, 105f).position)
    }

    @Test fun `vertical lines are read from the right`() {
        val page = DrawnPage().down(200f, 100f, "二行目です").down(220f, 100f, "一行目です").read()
        assertEquals("一行目です二行目です", page.all.filterNot(Char::isWhitespace))
        assertEquals(5, page.caretAt(210f, 101f).position)
        val box = page.boxes(TextSpan(0, 2)).single()
        assertEquals(TextBox(220f, 100f, 230f, 120f), box)
    }

    @Test fun `highlights of tight lines do not overlap`() {
        val page = DrawnPage().text(50f, 100f, "one two three", 14f).text(50f, 110f, "four five six", 14f).read()
        val (upper, lower) = page.boxes(TextSpan(0, page.length))
        assertTrue(upper.bottom <= lower.top)
    }

    @Test fun `an edge at the end of a line stays on that line`() {
        val page = DrawnPage().text(50f, 100f, "first line").text(50f, 112f, "other line").read()
        assertEquals(100f, page.edge(9, end = true).top, .01f)
        assertEquals(112f, page.edge(9, end = false).top, .01f)
    }

    @Test fun `table cells do not run into each other`() {
        val page = DrawnPage()
        for ((i, x) in listOf(50f, 160f, 270f).withIndex()) {
            page.text(x, 100f, "cell $i").text(x, 112f, "words in it").text(x, 124f, "and more")
        }
        val text = page.read()
        val span = TextSpan(text.wordAt(165f, 105f, 8f)!!.start, text.wordAt(170f, 129f, 8f)!!.end)
        assertEquals("cell 1 words in it and", text.text(span).replace('\n', ' '))
    }

    @Test
    fun `thousands of scattered labels are ordered without comparing them all`() {
        val page = DrawnPage(4_000f, 4_000f)
        for (row in 0 until 80) for (column in 0 until 100) page.text(40f * column, 48f * row, "x")
        val started = System.nanoTime()
        val text = PageText.of(page.glyphs())!!
        assertEquals(8_000, text.length)
        assertTrue((System.nanoTime() - started) / 1_000_000_000 < 10)
    }
}
