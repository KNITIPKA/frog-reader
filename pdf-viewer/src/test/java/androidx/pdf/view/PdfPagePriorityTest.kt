package androidx.pdf.view

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Size
import android.view.View
import android.widget.FrameLayout
import androidx.pdf.PdfDocument
import androidx.pdf.view.PdfInitialViewportRenderTest.FakeSinglePagePdfDocument
import androidx.pdf.view.PdfInitialViewportRenderTest.HostConfigContext
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The page in front of the reader comes before every other one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class PdfPagePriorityTest {
    /** Opening page 0 is free; any other page is measured only when [gate] opens, a far one also needs [farGate]. */
    private class LongDocument(private val fake: FakeSinglePagePdfDocument, val farGate: CompletableDeferred<Unit> = CompletableDeferred(Unit)) : PdfDocument by fake, PdfSharedCacheDocument by fake {
        val gate = CompletableDeferred<Unit>()
        val measured: MutableList<Int> = Collections.synchronizedList(mutableListOf())
        val drawn: MutableList<Int> = Collections.synchronizedList(mutableListOf())
        @Volatile var sizes: Map<Int, PdfDocument.PageInfo> = emptyMap()

        override fun cachedPageInfo(localPageNum: Int): PdfDocument.PageInfo? = sizes[localPageNum]
        override suspend fun getPageInfo(pageNumber: Int): PdfDocument.PageInfo {
            sizes[pageNumber]?.let { return it }
            measured += pageNumber
            if (pageNumber > 0) gate.await()
            if (pageNumber >= 100) farGate.await()
            return PdfDocument.PageInfo(pageNumber, 1600, 1080)
        }
        override suspend fun getPageInfo(pageNumber: Int, pageInfoFlags: Long) = getPageInfo(pageNumber)
        override fun getPageBitmapSource(pageNumber: Int): PdfDocument.BitmapSource {
            val source = fake.getPageBitmapSource(pageNumber)
            return object : PdfDocument.BitmapSource by source {
                override suspend fun getBitmap(scaledPageSizePx: Size, tileRegion: Rect?): Bitmap {
                    drawn += pageNumber
                    return source.getBitmap(scaledPageSizePx, tileRegion)
                }
            }
        }
    }

    private lateinit var activity: Activity

    private fun open(document: LongDocument): PdfView {
        val controller = Robolectric.buildActivity(Activity::class.java).create().start().resume()
        activity = controller.get()
        val container = FrameLayout(activity)
        activity.setContentView(container)
        val view = PdfView(HostConfigContext(activity, PdfInitialViewport(pageIndex = 0)))
        container.addView(view, FrameLayout.LayoutParams(1080, 1600))
        controller.visible()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1080, 1600)
        view.pdfDocument = document
        view.dispatchWindowVisibilityChanged(View.VISIBLE)
        return view
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            assertTrue("Timed out waiting for $what", System.currentTimeMillis() < deadline)
            shadowOf(activity.mainLooper).idle()
            Thread.sleep(5)
        }
    }

    private fun document(farGate: CompletableDeferred<Unit> = CompletableDeferred(Unit)) =
        LongDocument(FakeSinglePagePdfDocument(1080, 1600, cachedInitially = false, pageCount = 300), farGate)

    @Test fun `a page far ahead is measured before the pages on the way to it`() {
        val document = document()
        val view = open(document)
        waitFor("the first page") { view.hasVisiblePageContent() && document.measured.size > 1 }

        // The handle flies over the book, stopping nowhere, and comes to rest far ahead.
        for (page in listOf(40, 90, 140, 200)) view.scrollTo(0, page * 1620)
        val before = document.measured.size
        document.gate.complete(Unit)
        waitFor("the pages in front of the reader") { document.measured.size >= before + 1 }
        val next = document.measured[before]
        assertTrue("Page $next was measured first", next in 198..202)
        waitFor("their pictures") { document.drawn.any { it in 199..202 } }
        val flownPast = document.drawn.filter { it in 20..190 }
        assertEquals("Drew pages nobody stopped at", emptyList<Int>(), flownPast)
        view.pdfDocument = null
    }

    @Test fun `a jump does not wait for pictures of the pages being left`() {
        val farGate = CompletableDeferred<Unit>()
        val document = document(farGate)
        val view = open(document)
        waitFor("the first page") { view.hasVisiblePageContent() && document.measured.size > 1 }

        document.drawn.clear()
        view.scrollToPage(150)
        document.gate.complete(Unit)
        waitFor("page 150 to be opened") { 150 in document.measured }
        repeat(20) { shadowOf(activity.mainLooper).idle(); Thread.sleep(5) }
        assertEquals("Drawn while page 150 is awaited", emptyList<Int>(), document.drawn.toList())
        farGate.complete(Unit)
        waitFor("page 150") { document.drawn.isNotEmpty() }
        assertEquals(150, document.drawn.first())
        view.pdfDocument = null
    }

    @Test fun `sizes learned at once lay out the whole book without opening a page`() {
        val document = document()
        val view = open(document)
        waitFor("the first page") { view.hasVisiblePageContent() && document.measured.size > 1 }
        document.sizes = (0 until 300).associateWith { PdfDocument.PageInfo(it, if (it % 2 == 0) 1600 else 800, 1080) }
        document.gate.complete(Unit)
        waitFor("the last page") { view.pageLayoutManager?.isPageLoaded(299) == true }
        assertTrue("Opened ${document.measured}", document.measured.size <= 3)
        assertEquals(800, view.pageLayoutManager?.getPageSize(299)?.y)
        assertEquals(0, view.firstVisiblePage)

        document.drawn.clear()
        view.scrollToPage(150)
        waitFor("page 150") { view.hasVisiblePageContent() && 150 in view.firstVisiblePage until view.firstVisiblePage + view.visiblePagesCount }
        assertEquals("The page asked for is drawn first", 150, document.drawn.first())
        assertFalse(document.measured.contains(150))
        view.pdfDocument = null
    }
}
