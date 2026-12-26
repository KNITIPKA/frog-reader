package com.example.frogreader.reader

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.Modifier
import com.example.frogreader.ui.reader.PageCurlTouch
import com.example.frogreader.ui.reader.pageCurlGestures
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real touches over a real pager: what the reader ends up on after each of them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PageCurlGesturesTest {
    private val pager = PagerState(currentPage = 5) { 12 }
    private val touch = PageCurlTouch()
    private lateinit var view: View
    private var downTime = 0L

    @Test fun `a quick swipe turns either way`() = reader {
        swipe(.8f, .5f); rest()
        assertEquals(6, pager.currentPage)
        swipe(.3f, .6f); rest()
        assertEquals(5, pager.currentPage)
    }

    @Test fun `a swipe that begins with a tremble the other way is not lost`() = reader {
        down(.7f)
        move(.725f); move(.73f)
        for (x in listOf(.7f, .66f, .6f, .5f, .4f, .3f)) move(x)
        up(.3f); rest()
        assertEquals(6, pager.currentPage)
    }

    @Test fun `throwing the page back keeps it even from the far side`() = reader {
        down(.9f)
        for (x in listOf(.8f, .6f, .4f, .2f, .1f)) move(x)
        for (x in listOf(.16f, .24f, .32f, .4f)) move(x)
        up(.4f); rest()
        assertEquals(5, pager.currentPage)
    }

    @Test fun `a page let go at rest falls to the closer side`() = reader {
        down(.9f)
        for (step in 1..10) move(.9f - .018f * step)
        pause(); up(.72f); rest()
        assertEquals(5, pager.currentPage)
        down(.9f)
        for (step in 1..10) move(.9f - .045f * step)
        pause(); up(.45f); rest()
        assertEquals(6, pager.currentPage)
    }

    @Test fun `a second thumb does not throw back a page already on its way`() = reader {
        down(.9f)
        for (x in listOf(.8f, .65f, .5f)) move(x)
        secondDown(.5f)
        secondUp(.5f); up(.5f); rest()
        assertEquals(6, pager.currentPage)
    }

    @Test fun `the first finger of a pinch does not turn the page`() = reader {
        down(.6f)
        move(.56f)
        secondDown(.56f)
        secondUp(.56f); up(.56f); rest()
        assertEquals(5, pager.currentPage)
    }

    @Test fun `swipes without waiting turn a page each`() = reader {
        repeat(4) { swipe(.8f, .45f); advance(40) }
        rest()
        assertEquals(9, pager.currentPage)
        repeat(3) { swipe(.2f, .55f); advance(40) }
        rest()
        assertEquals(6, pager.currentPage)
    }

    @Test fun `the book ends quietly and still turns the other way`() {
        val last = PagerState(currentPage = 11) { 12 }
        reader(last) {
            swipe(.8f, .3f); rest()
            assertEquals(11, last.currentPage)
            down(.6f)
            // First towards the page that does not exist.
            move(.57f)
            for (x in listOf(.62f, .7f, .8f, .9f)) move(x)
            up(.9f); rest()
            assertEquals(10, last.currentPage)
        }
    }

    private fun reader(state: PagerState = pager, check: () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            HorizontalPager(state, Modifier.fillMaxSize().pageCurlGestures(touch, state, rtl = false), userScrollEnabled = false) {
                Box(Modifier.fillMaxSize())
            }
        }
        view = activity.window.decorView
        rest()
        check()
        assertNull("The sheet was left in the air", touch.gesture)
    }

    private fun swipe(from: Float, to: Float) {
        down(from)
        for (step in 1..6) move(from + (to - from) * step / 6)
        up(to)
    }

    private fun down(x: Float) { downTime = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_DOWN, x, 1) }
    private fun move(x: Float) = send(MotionEvent.ACTION_MOVE, x, 1)
    private fun up(x: Float) = send(MotionEvent.ACTION_UP, x, 1)
    private fun secondDown(x: Float) = send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), x, 2)
    private fun secondUp(x: Float) = send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), x, 2)
    private fun pause() = advance(200)
    private fun rest() = advance(800)
    private fun advance(millis: Long) = repeat((millis / 8).toInt()) { shadowOf(view.context.mainLooper).idleFor(Duration.ofMillis(8)) }

    private fun send(action: Int, x: Float, count: Int) {
        val properties = Array(count) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(count) { index -> MotionEvent.PointerCoords().apply {
            this.x = (if (index == 0) x else .2f) * view.width; y = view.height * (.5f + index * .2f); pressure = 1f; size = 1f
        } }
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, count, properties, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
        advance(16)
    }
}
