package com.example.frogreader.reader

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.ui.reader.selection.BookAnchor
import com.example.frogreader.ui.reader.selection.BookSelection
import com.example.frogreader.ui.reader.selection.BookSelectionDrag
import com.example.frogreader.ui.reader.selection.SelectionController
import com.example.frogreader.ui.reader.selection.SelectionEdge
import com.example.frogreader.ui.reader.selection.TextFragment
import com.example.frogreader.ui.reader.selection.readerHighlights
import com.example.frogreader.ui.reader.selection.rememberReaderHighlights
import com.example.frogreader.ui.reader.selection.rememberTextFragment
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** What a finger at an exact place of real laid-out text selects. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h923dp-420dpi")
class BookSelectionDragTest {
    private lateinit var texts: List<String>
    private val controller = SelectionController()
    private val fragments = HashMap<Int, TextFragment>()

    private fun show(vararg paragraphs: String) {
        texts = paragraphs.toList()
        controller.textAt = texts::getOrNull
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            val highlights = rememberReaderHighlights(controller, emptyList(), emptyMap(), Color.Yellow)
            Box(Modifier.fillMaxSize().onGloballyPositioned { controller.space = it }) {
                Column(Modifier.padding(start = 40.dp, top = 80.dp).width(300.dp)) {
                    texts.forEachIndexed { index, text ->
                        val fragment = rememberTextFragment(highlights, index, 0, text.length)
                        fragment?.let { fragments[index] = it }
                        BasicText(text, Modifier.readerHighlights(fragment, highlights),
                            style = TextStyle(fontSize = 18.sp), onTextLayout = { fragment?.layout = it })
                    }
                }
            }
        }
        val root = activity.window.decorView
        repeat(8) {
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            root.draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
        }
    }

    private fun layout(item: Int): TextLayoutResult = checkNotNull(fragments.getValue(item).layout)

    /** The point [across] the character, 0 at its left side and 1 at its right one. */
    private fun on(index: Int, across: Float = .5f, item: Int = 0): Offset {
        val box = layout(item).getBoundingBox(index)
        return controller.space!!.localPositionOf(fragments.getValue(item).coords!!, Offset(box.left + box.width * across, box.center.y))
    }

    private fun BookSelection?.text(): String? = this?.let {
        if (it.isSingleElement) texts[it.start.itemIndex].substring(it.start.charOffset, it.end.charOffset)
        else texts[it.start.itemIndex].substring(it.start.charOffset) + "|" + texts[it.end.itemIndex].take(it.end.charOffset)
    }

    private fun press(at: Offset) = controller.wordAt(at).also(controller::set)

    private fun hold(word: BookSelection?) = BookSelectionDrag(controller, word!!, word)

    @Test fun `every part of every letter selects its own word`() {
        val text = "Well, he said (twice) \"no\"."
        show(text)
        for (word in listOf("Well", "he", "said", "twice", "no")) {
            val start = text.indexOf(word)
            for (i in start until start + word.length) for (across in listOf(.05f, .5f, .95f)) {
                assertEquals("$word, letter $i at $across", word, press(on(i, across)).text())
            }
        }
    }

    @Test fun `Japanese takes the character under the finger, not its neighbour`() {
        val text = "青色 赤色"
        show(text)
        assertEquals("青色", press(on(1, .95f)).text())
        assertEquals("赤色", press(on(3, .05f)).text())
    }

    @Test fun `right to left text is hit by its own halves`() {
        val text = "שלום, עולם"
        show(text)
        // The last letter of a word is its leftmost one.
        assertEquals("שלום", press(on(3, .05f)).text())
        assertEquals("עולם", press(on(6, .95f)).text())
        val end = checkNotNull(controller.caretOf(SelectionEdge.END))
        val start = checkNotNull(controller.caretOf(SelectionEdge.START))
        assertTrue(end.isRtl && start.isRtl)
        assertTrue("the end is on the left", end.center.x < start.center.x)
        assertTrue("the handle hangs away from the text", controller.handleCenter(SelectionEdge.END, 10f)!!.x < end.center.x)
        assertTrue(controller.handleCenter(SelectionEdge.START, 10f)!!.x > start.center.x)
    }

    @Test fun `an end where a line wraps stays on that line`() {
        val text = "字".repeat(80)
        show(text)
        val wrap = layout(0).getLineEnd(0)
        controller.set(BookSelection.of(BookAnchor(0, 2), BookAnchor(0, wrap)))
        val end = checkNotNull(controller.caretOf(SelectionEdge.END))
        assertEquals(on(wrap - 1).y, end.center.y, 2f)
        assertEquals(on(wrap - 1, 1f).x, end.center.x, 2f)
        controller.set(BookSelection.of(BookAnchor(0, wrap), BookAnchor(0, wrap + 3)))
        val start = checkNotNull(controller.caretOf(SelectionEdge.START))
        assertEquals(on(wrap).y, start.center.y, 2f)
        assertNotEquals(end.center.y, start.center.y, 2f)
    }

    @Test fun `a long press goes by words both ways`() {
        show("one two seven eight nine")
        val drag = hold(press(on(5)))
        assertEquals("two seven", drag.move(on(10)).text())
        assertEquals("two seven eight", drag.move(on(17)).text())
        assertEquals("two seven eight", drag.move(on(15, .1f)).text())
        assertEquals("one two", drag.move(on(1)).text())
        assertEquals(SelectionEdge.START, drag.edge)
        assertEquals("two", drag.move(on(5)).text())
    }

    @Test fun `a handle goes by letters and becomes the other one when it crosses it`() {
        show("one two seven eight nine")
        val word = press(on(10))!!
        val drag = BookSelectionDrag(controller, BookSelection.of(word.start, word.start), word)
        assertEquals("seven eig", drag.move(on(16, .9f)).text())
        assertEquals("seven ei", drag.move(on(15, .9f)).text())
        assertEquals("seven eig", drag.move(on(16, .9f)).text())
        assertEquals("wo", drag.move(on(5, .1f)).text()?.trim())
        assertEquals(SelectionEdge.START, drag.edge)
    }

    @Test fun `a finger moving along a line never makes the edge go back`() {
        val text = "Christmas won't be Christmas without any presents, grumbled Jo, lying on the rug. It's so dreadful to be poor! sighed Meg."
        show(text)
        val word = press(on(1))!!
        for (line in 0 until layout(0).lineCount) {
            val y = on(layout(0).getLineStart(line)).y
            val drag = BookSelectionDrag(controller, BookSelection.of(word.start, word.start), word)
            var last = -1
            for (x in on(0, 1f).x.toInt()..900 step 2) {
                val end = drag.move(Offset(x.toFloat(), y))?.end?.charOffset ?: continue
                assertTrue("line $line at $x: $last to $end", end >= last)
                last = end
            }
        }
    }

    @Test fun `a finger between two lines stays on its line and the loupe with it`() {
        val text = "字".repeat(80)
        show(text)
        val word = press(on(1))!!
        val wrap = layout(0).getLineEnd(0)
        val drag = BookSelectionDrag(controller, BookSelection.of(word.start, word.start), word)
        val first = on(5)
        val second = on(wrap + 5)
        val border = (first.y + second.y) / 2
        drag.move(first)
        val end = drag.move(Offset(first.x, border + 3f))
        assertEquals(drag.move(first), end)
        assertEquals(first.y, drag.loupeAt(first)!!.line.center.y, 2f)
        drag.move(second)
        assertEquals(second.y, drag.loupeAt(second)!!.line.center.y, 2f)
        assertTrue(drag.move(Offset(first.x, border - 3f))!!.end.charOffset > wrap)
    }

    @Test fun `the full stop at the end of a line can be taken`() {
        val text = "one two."
        show(text)
        val drag = hold(press(on(1)))
        assertEquals("one two.", drag.move(on(7) + Offset(200f, 0f)).text())
    }

    @Test fun `an edge between two paragraphs stands at the letter it follows`() {
        show("first line", "second line")
        val drag = hold(press(on(1)))
        val next = checkNotNull(drag.move(on(0, .02f, item = 1)))
        controller.set(next)
        checkNotNull(controller.caretOf(SelectionEdge.END))
        assertTrue(next.end.charOffset > 0)
        assertEquals("first line|second line", drag.move(on(9, item = 1)).text())
    }
}
