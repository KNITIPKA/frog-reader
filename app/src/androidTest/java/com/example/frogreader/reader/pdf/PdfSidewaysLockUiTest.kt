@file:Suppress("RestrictedApi")
@file:OptIn(androidx.pdf.ExperimentalPdfApi::class)

package com.example.frogreader.reader.pdf

import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.pdf.PdfPoint
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.frogreader.debug.PdfSinglePageTestActivity
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real slanted finger movements over a zoomed page, with the sideways lock and without it. */
@RunWith(AndroidJUnit4::class)
class PdfSidewaysLockUiTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test(timeout = 60_000) fun lockedScrollStaysStraight() = exercise(singlePage = false, locked = true)

    @Test(timeout = 60_000) fun lockedSinglePageStaysStraight() = exercise(singlePage = true, locked = true)

    /** Without the lock the same movement carries the page away: the finger above is slanted enough. */
    @Test(timeout = 60_000) fun unlockedPageStillMovesFreely() = exercise(singlePage = false, locked = false)

    private fun exercise(singlePage: Boolean, locked: Boolean) {
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "sideways-lock-fixture.pdf").also(::writeFixture)
        val intent = Intent(context, PdfSinglePageTestActivity::class.java).setData(Uri.fromFile(file))
            .putExtra(PdfSinglePageTestActivity.EXTRA_SINGLE_PAGE, singlePage)
            .putExtra(PdfSinglePageTestActivity.EXTRA_SIDEWAYS_LOCK, locked)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ActivityScenario.launch<PdfSinglePageTestActivity>(intent).use { host ->
                awaitReady(host)
                SystemClock.sleep(500)
                host.onActivity {
                    val view = it.nativeViewer()!!
                    view.zoom *= 2.5f
                    view.scrollToPosition(PdfPoint(0, 200f, 300f))
                }
                awaitReady(host)
                val start = scroll(host)
                assertTrue("The page must have room on both sides", start.first > 100)

                // Slowly and without a fling, then flicks leaning to either side.
                // About as far sideways as along: the viewer straightens anything steeper even without the lock.
                move(host, fingers = 1, dx = -.3f, dy = -.12f, stop = true)
                val dragged = scroll(host)
                move(host, fingers = 1, dx = .3f, dy = .12f, stop = false)
                SystemClock.sleep(900)
                move(host, fingers = 1, dx = -.3f, dy = .12f, stop = false)
                SystemClock.sleep(900)
                val flicked = scroll(host)
                assertTrue("The page must still move along: $start -> $dragged", abs(dragged.second - start.second) > 100)
                if (!locked) {
                    assertTrue("The movement is slanted: $start -> $dragged", abs(dragged.first - start.first) > 100)
                    return@use
                }
                assertEquals("A slanted drag must not shift the page", start.first, dragged.first)
                assertEquals("Slanted flicks must not shift the page", start.first, flicked.first)

                move(host, fingers = 2, dx = -.3f, dy = 0f, stop = true)
                val aimed = scroll(host)
                assertTrue("Two fingers must still move it: ${flicked.first} -> ${aimed.first}", abs(aimed.first - flicked.first) > 100)
                host.onActivity { assertTrue(!it.failed()) }
            }
        } finally {
            file.delete()
        }
    }

    private fun scroll(host: ActivityScenario<PdfSinglePageTestActivity>): Pair<Int, Int> {
        var at = 0 to 0
        host.onActivity { at = it.nativeViewer()!!.let { view -> view.scrollX to view.scrollY } }
        return at
    }

    /** Moves [fingers] together by parts of the width and height of the page view, from its middle. */
    private fun move(host: ActivityScenario<PdfSinglePageTestActivity>, fingers: Int, dx: Float, dy: Float, stop: Boolean) {
        var x = 0f; var y = 0f; var width = 0; var height = 0
        host.onActivity {
            val view = it.nativeViewer()!!
            val origin = IntArray(2).also(view::getLocationOnScreen)
            width = view.width
            height = view.height
            x = origin[0] + width * (.5f - dx / 2)
            y = origin[1] + height * (.5f - dy / 2)
        }
        val down = SystemClock.uptimeMillis()
        val properties = Array(2) { index -> MotionEvent.PointerProperties().apply { id = index; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun send(action: Int, done: Float, count: Int = fingers) {
            val coords = Array(2) { index -> MotionEvent.PointerCoords().apply {
                this.x = x + dx * width * done + (if (fingers == 1) 0f else (index * 2 - 1) * width * .12f)
                this.y = y + dy * height * done
                pressure = 1f; size = 1f
            } }
            MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, properties, coords, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0).let { instrumentation.sendPointerSync(it); it.recycle() }
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 0f, 1)
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_DOWN or second, 0f)
        repeat(16) { step -> SystemClock.sleep(10); send(MotionEvent.ACTION_MOVE, (step + 1) / 16f) }
        if (stop) repeat(3) { SystemClock.sleep(60); send(MotionEvent.ACTION_MOVE, 1f) }
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_UP or second, 1f)
        send(MotionEvent.ACTION_UP, 1f, 1)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(200)
    }

    private fun awaitReady(host: ActivityScenario<PdfSinglePageTestActivity>) {
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            var ready = false
            host.onActivity { activity ->
                activity.loadFailure?.let { throw AssertionError(it) }
                ready = activity.nativeViewer()?.let { it.visiblePagesCount > 0 && it.arePagesFullyRendered() } == true
            }
            if (ready) return
            SystemClock.sleep(50)
        }
        throw AssertionError("The PDF did not open")
    }

    private fun writeFixture(file: File) {
        val pdf = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 10f }
            repeat(4) { index ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(400, 640, index).create())
                for (row in 0 until 40) page.canvas.drawText("Page ${index + 1}, line ${row + 1}, a line as wide as the page itself", 20f, 20f + row * 15, paint)
                pdf.finishPage(page)
            }
            file.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
    }
}
