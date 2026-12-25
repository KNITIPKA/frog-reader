package androidx.pdf.view

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** Slanted finger movements over a zoomed page, through the whole gesture handling of the view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class SidewaysPanGestureTest {
    @Test fun `without the lock a slanted finger carries the page to the side`() {
        val view = zoomedView(locked = false)
        val x = view.scrollX
        view.move(fingers = 1, dx = -300f, dy = -300f)
        assertTrue("$x -> ${view.scrollX}", abs(view.scrollX - x) > 100)
    }

    @Test fun `with the lock drags and flicks stay straight`() {
        val view = zoomedView(locked = true)
        val x = view.scrollX
        val y = view.scrollY
        view.move(fingers = 1, dx = -300f, dy = -300f)
        assertTrue("The page still moves along: $y -> ${view.scrollY}", abs(view.scrollY - y) > 100)
        view.move(fingers = 1, dx = 300f, dy = 300f, flick = true)
        view.move(fingers = 1, dx = -500f, dy = 200f, flick = true)
        assertEquals(x, view.scrollX)
    }

    @Test fun `two fingers aim the locked page`() {
        val view = zoomedView(locked = true)
        val x = view.scrollX
        view.move(fingers = 2, dx = -300f, dy = 0f)
        assertTrue("$x -> ${view.scrollX}", abs(view.scrollX - x) > 100)
    }

    private fun zoomedView(locked: Boolean): PdfView {
        val controller = Robolectric.buildActivity(Activity::class.java).create().start().resume()
        val activity = controller.get()
        val container = FrameLayout(activity)
        activity.setContentView(container)
        val viewport = PdfInitialViewport(fitWholePage = true, fallbackPageWidth = 400, fallbackPageHeight = 600)
        val view = PdfView(PdfInitialViewportRenderTest.HostConfigContext(activity, viewport, sidewaysLock = locked))
        container.addView(view, FrameLayout.LayoutParams(1080, 2000))
        controller.visible()
        view.dispatchWindowVisibilityChanged(View.VISIBLE)
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1080, 2000)
        view.pdfDocument = PdfInitialViewportRenderTest.FakeSinglePagePdfDocument(400, 600, cachedInitially = true)
        val deadline = System.currentTimeMillis() + 5_000
        while (view.hasPendingInitialViewport && System.currentTimeMillis() < deadline) {
            shadowOf(activity.mainLooper).idle()
            Thread.sleep(10)
        }
        view.zoom = 8f
        view.scrollTo(1000, 1200)
        assertEquals("The page has room on both sides", 1000, view.scrollX)
        return view
    }

    private fun PdfView.move(fingers: Int, dx: Float, dy: Float, flick: Boolean = false) {
        val down = SystemClock.uptimeMillis()
        val properties = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        fun send(action: Int, done: Float, count: Int = fingers) {
            val coords = Array(2) { index -> MotionEvent.PointerCoords().apply {
                x = 440f - dx / 2 + dx * done + index * 200f
                y = 1000f - dy / 2 + dy * done
                pressure = 1f; size = 1f
            } }
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, properties, coords, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0)
            onTouchEvent(event)
            event.recycle()
            // Only the clock moves: running the looper here would let a long press win over the drag.
            ShadowSystemClock.advanceBy(Duration.ofMillis(12))
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 0f, 1)
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_DOWN or second, 0f)
        repeat(12) { send(MotionEvent.ACTION_MOVE, (it + 1) / 12f) }
        if (!flick) repeat(3) { ShadowSystemClock.advanceBy(Duration.ofMillis(60)); send(MotionEvent.ACTION_MOVE, 1f) }
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_UP or second, 1f)
        send(MotionEvent.ACTION_UP, 1f, 1)
        // A flick goes on by itself: the view asks for the next step when it draws.
        repeat(if (flick) 60 else 2) {
            shadowOf(context.mainLooper).idleFor(Duration.ofMillis(16))
            computeScroll()
        }
        shadowOf(context.mainLooper).idleFor(Duration.ofMillis(500))
    }
}
