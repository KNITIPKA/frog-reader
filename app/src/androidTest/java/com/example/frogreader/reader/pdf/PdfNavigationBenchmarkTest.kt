@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.reader.pdf

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Choreographer
import android.view.MotionEvent
import androidx.pdf.PdfDocument
import androidx.pdf.view.PdfSharedCacheDocument
import androidx.pdf.view.PdfView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.example.frogreader.data.pdf.compat.PdfTextClient
import com.example.frogreader.debug.PdfSinglePageTestActivity
import com.example.frogreader.ui.reader.pdf.openReaderPdfDocument
import com.example.frogreader.ui.reader.pdf.openSandboxedPdfDocument
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * How long a reader looks at an empty sheet: after opening, after a jump far ahead, and after the
 * scroll handle was dragged far ahead. Pass `-e pdfNavigationFixture <file name>` for a long PDF
 * in the app's external files directory; results go to the log under [TAG].
 */
@RunWith(AndroidJUnit4::class)
class PdfNavigationBenchmarkTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun fixture(): File {
        val name = InstrumentationRegistry.getArguments().getString("pdfNavigationFixture")
        assumeTrue("Pass a PDF to measure", !name.isNullOrBlank())
        return File(instrumentation.targetContext.getExternalFilesDir(null), name!!).also { assertTrue("$it", it.isFile) }
    }

    /** What the engine itself needs, with nothing else running. */
    @Test(timeout = 300_000) fun engine() = runBlocking {
        val context = instrumentation.targetContext
        val uri = Uri.fromFile(fixture())
        repeat(RUNS) { run ->
            val opened: PdfDocument
            val open = measureTimeMillis { opened = openSandboxedPdfDocument(context, uri, null) }
            val worker: PdfTextClient
            val connect = measureTimeMillis { worker = PdfTextClient.connect(context, uri, null) }
            val sizes: IntArray
            val all = measureTimeMillis { sizes = worker.pageSizes() }
            Log.i(TAG, "engine: open $open ms, worker $connect ms, all sizes $all ms")
            for (page in listOf(0, 50, 99, 105)) {
                val info: PdfDocument.PageInfo
                val size = measureTimeMillis { info = opened.getPageInfo(page) }
                assertEquals("Page $page", listOf(info.width, info.height), listOf(sizes[page * 2], sizes[page * 2 + 1]))
                opened.getPageBitmapSource(page).use { source ->
                    val small = measureTimeMillis { source.getBitmap(Size(info.width, info.height)).recycle() }
                    val again = measureTimeMillis { source.getBitmap(Size(info.width, info.height)).recycle() }
                    val width = context.resources.displayMetrics.widthPixels
                    val full = measureTimeMillis { source.getBitmap(Size(width, width * info.height / info.width)).recycle() }
                    if (run == RUNS - 1) Log.i(TAG, "engine, page $page ${info.width}x${info.height}: size $size ms, preview $small ms, again $again ms, full $full ms")
                }
            }
            if (run == 0) for (page in 0 until opened.pageCount step 7) {
                val info = opened.getPageInfo(page)
                assertEquals("Page $page", listOf(info.width, info.height), listOf(sizes[page * 2], sizes[page * 2 + 1]))
            }
            worker.close()
            opened.close()
        }
    }

    @Test(timeout = 60_000) fun secondOpeningKnowsAllPageSizesAtOnce() = runBlocking {
        val context = instrumentation.targetContext
        val file = fixture().copyTo(File(context.cacheDir, "sizes-fixture.pdf"), overwrite = true)
        try {
            suspend fun known(read: suspend (PdfDocument, PdfSharedCacheDocument) -> Unit) =
                openReaderPdfDocument(context, Uri.fromFile(file), null).use { read(it, it as PdfSharedCacheDocument) }
            known { document, sizes ->
                document.getPageBitmapSource(0).use { it.getBitmap(Size(100, 140)).recycle() }
                while ((0 until document.pageCount).any { sizes.cachedPageInfo(it) == null }) delay(20)
                delay(200) // Saved right after it was read.
            }
            known { document, sizes ->
                assertTrue((0 until document.pageCount).all { sizes.cachedPageInfo(it) != null })
            }
        } finally { file.delete() }
    }

    @Test(timeout = 300_000) fun opening() = repeat(RUNS) {
        open(page = 0) { }
        open(page = TARGET) { }
    }

    @Test(timeout = 300_000) fun jumpRightAfterOpening() = repeat(RUNS) {
        open(page = 0) { host -> jump(host, TARGET) }
    }

    @Test(timeout = 300_000) fun handleRightAfterOpening() = repeat(RUNS) {
        open(page = 0) { host -> dragHandle(host, "handle, fresh") }
    }

    @Test(timeout = 300_000) fun handleInSettledDocument() = repeat(RUNS) {
        open(page = 0) { host ->
            settle(host)
            dragHandle(host, "handle, settled")
        }
    }

    @Test(timeout = 300_000) fun jumpInSettledDocument() = repeat(RUNS) {
        open(page = 0) { host ->
            settle(host)
            jump(host, TARGET)
        }
    }

    /** Waits until the size of every page is known and the first pages are drawn. */
    private fun settle(host: ActivityScenario<PdfSinglePageTestActivity>) {
        lateinit var document: PdfDocument
        host.onActivity { document = it.nativeViewer()!!.pdfDocument!! }
        val sizes = document as PdfSharedCacheDocument
        val started = SystemClock.uptimeMillis()
        val settled = eachFrame { (0 until document.pageCount).all { sizes.cachedPageInfo(it) != null } }
        Log.i(TAG, "all page sizes known ${settled - started} ms after the first page")
        SystemClock.sleep(1_500)
    }

    private fun open(page: Int, then: (ActivityScenario<PdfSinglePageTestActivity>) -> Unit) {
        val context = instrumentation.targetContext
        val intent = Intent(context, PdfSinglePageTestActivity::class.java)
            .setData(Uri.fromFile(fixture()))
            .putExtra(PdfSinglePageTestActivity.EXTRA_INITIAL_PAGE, page)
            .putExtra(PdfSinglePageTestActivity.EXTRA_INITIAL_ZOOM, context.resources.displayMetrics.widthPixels / 612f)
            .putExtra(PdfSinglePageTestActivity.EXTRA_SINGLE_PAGE, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Watched from another thread: launching returns only once the activity has settled.
        var viewerAt = 0L
        var shown = 0L
        val started = SystemClock.uptimeMillis()
        val watching = thread {
            viewerAt = eachFrame { currentViewer()?.pdfDocument != null }
            shown = eachFrame { currentViewer()?.showsAt(page) == true }
        }
        ActivityScenario.launch<PdfSinglePageTestActivity>(intent).use { host ->
            watching.join()
            Log.i(TAG, "open at $page: document ${viewerAt - started} ms, first content ${shown - started} ms")
            then(host)
        }
    }

    private fun currentViewer(): PdfView? = ActivityLifecycleMonitorRegistry.getInstance()
        .getActivitiesInStage(Stage.RESUMED).filterIsInstance<PdfSinglePageTestActivity>().firstOrNull()?.nativeViewer()

    private fun jump(host: ActivityScenario<PdfSinglePageTestActivity>, page: Int) {
        lateinit var viewer: PdfView
        host.onActivity { viewer = it.nativeViewer()!!; viewer.scrollToPage(page) }
        val started = SystemClock.uptimeMillis()
        val drawn = (viewer.pdfDocument as PdfSharedCacheDocument).bitmapCache
        val own = eachFrame { drawn.getBest(page) != null }
        val shown = eachFrame { viewer.showsAt(page) }
        val sharp = eachFrame { viewer.showsAt(page) && viewer.arePagesFullyRendered() }
        Log.i(TAG, "jump to $page: this page ${own - started} ms, whole screen ${shown - started} ms, sharp ${sharp - started} ms")
    }

    private fun dragHandle(host: ActivityScenario<PdfSinglePageTestActivity>, name: String) {
        lateinit var viewer: PdfView
        var thumbY = -1
        host.onActivity {
            viewer = it.nativeViewer()!!
            viewer.fastScrollVisibility = PdfView.FastScrollVisibility.ALWAYS_SHOW
        }
        eachFrame {
            thumbY = (0 until viewer.height step 8).firstOrNull { viewer.isFastScrollThumbHit(viewer.width - 20f, it.toFloat()) } ?: -1
            thumbY >= 0
        }
        val x = viewer.width - 20f
        val from = thumbY + 20f
        val to = viewer.height * 0.66f
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).let {
            instrumentation.runOnMainSync { viewer.dispatchTouchEvent(it) }; it.recycle()
        }
        send(MotionEvent.ACTION_DOWN, from)
        for (step in 1..40) {
            SystemClock.sleep(16)
            send(MotionEvent.ACTION_MOVE, from + (to - from) * step / 40)
        }
        val stopped = SystemClock.uptimeMillis()
        val drawn = (viewer.pdfDocument as PdfSharedCacheDocument).bitmapCache
        val first = eachFrame { (0 until viewer.visiblePagesCount).any { drawn.getBest(viewer.firstVisiblePage + it) != null } }
        val shown = eachFrame { viewer.hasVisiblePageContent() }
        val shownPage = viewer.firstVisiblePage
        send(MotionEvent.ACTION_UP, to)
        val released = SystemClock.uptimeMillis()
        val sharp = eachFrame { viewer.hasVisiblePageContent() && viewer.arePagesFullyRendered() }
        val sharpPage = viewer.firstVisiblePage
        SystemClock.sleep(3_000)
        Log.i(TAG, "$name: first page ${first - stopped} ms, whole screen ${shown - stopped} ms, sharp ${sharp - released} ms after release, " +
            "pages $shownPage/$sharpPage/${viewer.firstVisiblePage}")
    }

    private fun PdfView.showsAt(page: Int): Boolean = !hasPendingInitialViewport &&
        page in firstVisiblePage until firstVisiblePage + visiblePagesCount && hasVisiblePageContent()

    /** Checks on every frame, as the eye does, and returns the time of the first one that passes. */
    private fun eachFrame(passes: () -> Boolean): Long {
        val done = CountDownLatch(1)
        var at = 0L
        instrumentation.runOnMainSync {
            lateinit var callback: Choreographer.FrameCallback
            callback = Choreographer.FrameCallback {
                if (passes()) { at = SystemClock.uptimeMillis(); done.countDown() }
                else if (done.count > 0) Choreographer.getInstance().postFrameCallback(callback)
            }
            callback.doFrame(0)
        }
        assertTrue("Page never appeared", done.await(120, TimeUnit.SECONDS))
        return at
    }

    private companion object {
        const val TAG = "PdfNavigation"
        val RUNS = InstrumentationRegistry.getArguments().getString("runs")?.toInt() ?: 3
        const val TARGET = 99
    }
}
