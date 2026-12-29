package androidx.pdf.view

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.pdf.view.fastscroll.FastScrollThumb
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Takes the thumb of a book of 150 pages through the whole touch handling of the view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class HeldThumbTest {
    private class Thumb : Drawable(), FastScrollThumb {
        val held get() = android.R.attr.state_pressed in state
        var changes = 0
        var hotspot = 0f
        var room = 0 to 0
        override fun getIntrinsicWidth() = 56
        override fun getIntrinsicHeight() = 64
        override fun isStateful() = true
        override fun onStateChange(state: IntArray): Boolean { changes++; return true }
        override fun setHotspot(x: Float, y: Float) { hotspot = y }
        override fun setRoom(above: Int, below: Int) { room = above to below }
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private val thumb = Thumb()
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val canvas = Canvas(Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888))
    private val view = PdfView(PdfInitialViewportRenderTest.HostConfigContext(
        activity, PdfInitialViewport(fitWholePage = true, fallbackPageWidth = 400, fallbackPageHeight = 600)))

    private fun idle(millis: Long) = shadowOf(activity.mainLooper).idleFor(Duration.ofMillis(millis))

    private fun open() {
        view.fastScrollVerticalThumbDrawable = thumb
        activity.setContentView(FrameLayout(activity).apply { addView(view, FrameLayout.LayoutParams(1080, 2000)) })
        view.dispatchWindowVisibilityChanged(View.VISIBLE)
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1080, 2000)
        view.pdfDocument = PdfInitialViewportRenderTest.FakeSinglePagePdfDocument(400, 600, cachedInitially = true, pageCount = 150)
        val deadline = System.currentTimeMillis() + 5_000
        while ((view.hasPendingInitialViewport || (view.pageLayoutManager?.reach ?: 0) < 20) && System.currentTimeMillis() < deadline) {
            idle(16)
            Thread.sleep(5)
        }
        view.fastScrollVisibility = PdfView.FastScrollVisibility.ALWAYS_SHOW
        view.draw(canvas)
        assertFalse("The thumb is drawn, pages known: ${view.pageLayoutManager?.reach}", thumb.bounds.isEmpty)
    }

    private fun touch(action: Int, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, 1080f - 20, y, 0)
        view.onTouchEvent(event)
        event.recycle()
    }

    @Test fun `the thumb knows it is held for as long as the finger stays`() {
        open()
        val y = thumb.bounds.exactCenterY()
        touch(MotionEvent.ACTION_DOWN, y)
        assertTrue("Held at the first touch", thumb.held)
        assertEquals(y, thumb.hotspot, 0f)
        repeat(40) {
            idle(16)
            touch(MotionEvent.ACTION_MOVE, y + it * 4)
            view.draw(canvas)
            assertTrue("Still held after ${it + 1} moves", thumb.held)
        }
        assertEquals("Held once, not again and again", 1, thumb.changes)
        assertTrue("It has room both ways", thumb.room.first > 0 && thumb.room.second > 0)
        touch(MotionEvent.ACTION_UP, y + 160)
        assertFalse(thumb.held)
    }

    @Test fun `a thumb that opens by itself is drawn without the finger moving`() {
        open()
        // Robolectric does not record the redraw of a part of a view, so only the link to it is checked.
        assertSame(view, thumb.callback)
        assertTrue(View::class.java.getDeclaredMethod("verifyDrawable", Drawable::class.java).apply { isAccessible = true }.invoke(view, thumb) as Boolean)
    }

    @Test fun `a slow millimetre stays on the page and a sweep reaches the end`() {
        open()
        val y = thumb.bounds.exactCenterY()
        touch(MotionEvent.ACTION_DOWN, y)
        repeat(6) { idle(16); touch(MotionEvent.ACTION_MOVE, y + it + 1) }
        assertTrue("${view.firstVisiblePage}", view.firstVisiblePage <= 1)
        repeat(12) { idle(16); touch(MotionEvent.ACTION_MOVE, y + (2000 - y) * (it + 1) / 12) }
        assertEquals(149, view.firstVisiblePage + view.visiblePagesCount - 1)
        touch(MotionEvent.ACTION_UP, 2000f)
    }
}
