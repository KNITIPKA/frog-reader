package androidx.pdf.selection

import android.graphics.PointF
import android.os.Parcel
import androidx.pdf.PdfPoint
import androidx.pdf.selection.text.DrawnPage
import androidx.pdf.selection.text.PageText
import androidx.pdf.selection.text.PageTextSource
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Letters are 5 wide and 10 high; the first line of every page starts at 50, 100. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SelectionControllerTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = TestScope(dispatcher)
    private var failures = 0
    private var broken = false
    private var gate: CompletableDeferred<Unit>? = null

    private val pages = listOf(
        DrawnPage().text(50f, 100f, "alpha beta gamma").read(),
        null,
        DrawnPage().text(50f, 100f, "delta epsilon").read(),
    )

    private val source = object : PageTextSource {
        override suspend fun pageText(page: Int): PageText? {
            gate?.await()
            if (broken) throw IOException("The worker died")
            return pages[page]
        }
        override fun onTextUnavailable() { failures++ }
    }

    private fun controller(saved: SavedSelection? = null) = SelectionController(source, pages.size, scope, saved)
    private val SelectionController.text get() = selectionModel.value?.selection?.text?.toString()

    /** On the letter number [index] of the line. */
    private fun at(index: Int, page: Int = 0) = PdfPoint(page, PointF(52.5f + index * 5, 105f))

    @Before fun before() = Dispatchers.setMain(dispatcher)
    @After fun after() = Dispatchers.resetMain()

    @Test fun `a long press selects its word and goes on with the finger`() {
        val selection = controller()
        selection.press(at(7), 8f) { true }
        assertEquals("beta", selection.text)
        selection.dragTo(at(13))
        assertEquals("beta gamma", selection.text)
        selection.release()
        assertFalse(selection.isDragging)
        assertEquals("beta gamma", selection.text)
    }

    @Test fun `a page of pictures between two pages of text is passed over`() {
        val selection = controller()
        selection.press(at(12), 8f) { true }
        selection.dragTo(at(3, page = 1))
        assertEquals("gamma", selection.text)
        selection.dragTo(at(3, page = 2))
        assertEquals("gamma delta", selection.text)
    }

    @Test fun `a press far from any text selects nothing`() {
        val selection = controller()
        selection.press(PdfPoint(0, PointF(400f, 600f)), 8f) { true }
        assertNull(selection.text)
        assertFalse(selection.isDragging)
        assertEquals(0, failures)
    }

    @Test fun `a page that could not be read says so and is read again`() {
        val selection = controller()
        broken = true
        selection.press(at(7), 8f) { false }
        assertNull(selection.text)
        assertEquals(1, failures)
        broken = false
        selection.prepare(0)
        selection.press(at(7), 8f) { false }
        assertEquals("beta", selection.text)
        assertEquals(1, failures)
    }

    @Test fun `a finger lifted before the page was read still gets its word, but no drag`() {
        val selection = controller()
        gate = CompletableDeferred()
        var pressed = true
        selection.press(at(7), 8f) { pressed }
        assertNull(selection.text)
        pressed = false
        gate!!.complete(Unit)
        assertEquals("beta", selection.text)
        assertFalse(selection.isDragging)
    }

    @Test fun `a cleared selection does not come back when its page is read`() {
        val selection = controller()
        gate = CompletableDeferred()
        selection.press(at(7), 8f) { true }
        selection.clearCurrentSelection()
        gate!!.complete(Unit)
        assertNull(selection.text)
        assertFalse(selection.isDragging)
    }

    @Test fun `handles move their own edge`() {
        val selection = controller()
        assertFalse(selection.grab(SelectionEdge.END))
        selection.press(at(7), 8f) { false }
        assertTrue(selection.grab(SelectionEdge.START))
        selection.dragTo(PdfPoint(0, PointF(62f, 105f)))
        assertEquals("pha beta", selection.text)
        selection.release()
        assertTrue(selection.grab(SelectionEdge.END))
        selection.dragTo(PdfPoint(0, PointF(116f, 105f)))
        assertEquals("pha beta ga", selection.text)
    }

    @Test fun `the selection returns after the screen was turned`() {
        val before = controller()
        before.press(at(7), 8f) { true }
        before.dragTo(at(13))
        before.release()
        val parcel = Parcel.obtain()
        before.selectionModel.value!!.toSaved().writeToParcel(parcel, 0)
        parcel.setDataPosition(0)
        val after = controller(SavedSelection.CREATOR.createFromParcel(parcel))
        parcel.recycle()
        assertEquals("beta gamma", after.text)
        assertNotNull(after.edgeBox(SelectionEdge.START))
        assertNull(controller(SavedSelection(at(0, page = 9), at(1, page = 9))).text)
    }
}
