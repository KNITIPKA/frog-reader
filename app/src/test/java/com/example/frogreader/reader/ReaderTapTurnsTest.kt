package com.example.frogreader.reader

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.example.frogreader.ui.reader.ReaderTapTurns
import com.example.frogreader.ui.reader.ReaderTapZone
import com.example.frogreader.ui.reader.readerTapZone
import com.example.frogreader.ui.reader.tapsOnMovingPages
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real touches over a real pager: a tap must count also while the page before it is still moving. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReaderTapTurnsTest {
    private val pager = PagerState(currentPage = 5) { 12 }
    private lateinit var view: View
    private var middleTaps = 0

    @Test fun `every tap turns a page at any pace`() = reader {
        for (gap in listOf(0L, 40L, 120L, 240L, 360L)) {
            repeat(4) { tap(.95f); advance(gap) }
            rest()
            assertEquals("forward, $gap ms apart", 9, pager.currentPage)
            repeat(4) { tap(.05f); advance(gap) }
            rest()
            assertEquals("back, $gap ms apart", 5, pager.currentPage)
        }
    }

    @Test fun `the middle calls the menus and lets the page arrive`() = reader {
        tap(.95f); advance(40); tap(.5f)
        rest()
        assertEquals(6, pager.currentPage)
        assertEquals(1, middleTaps)
        tap(.5f); rest()
        assertEquals(6, pager.currentPage)
        assertEquals(2, middleTaps)
    }

    @Test fun `a tap back returns from a turn just begun`() = reader {
        tap(.95f); advance(40); tap(.05f)
        rest()
        assertEquals(5, pager.currentPage)
    }

    @Test fun `quick taps stop at the last page`() = reader {
        repeat(9) { tap(.95f); advance(40) }
        rest()
        assertEquals(11, pager.currentPage)
        tap(.05f); rest()
        assertEquals(10, pager.currentPage)
    }

    private fun reader(check: () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            val scope = rememberCoroutineScope()
            val turns = remember { ReaderTapTurns(pager, scope) { pager.animateScrollToPage(it) } }
            fun delta(zone: ReaderTapZone): Int {
                if (zone == ReaderTapZone.CENTER) middleTaps++
                return zone.ordinal - ReaderTapZone.CENTER.ordinal
            }
            HorizontalPager(
                pager,
                Modifier.fillMaxSize()
                    .tapsOnMovingPages(pager, turns) { zone, heading ->
                        turns.goTo((heading + delta(zone)).coerceIn(0, 11), caught = true)
                    }
                    .pointerInput(Unit) { detectTapGestures { turns.turn(delta(readerTapZone(it.x, size.width.toFloat()))) } },
            ) { Box(Modifier.fillMaxSize()) }
        }
        view = activity.window.decorView
        rest()
        check()
    }

    private fun tap(x: Float) {
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x * view.width, view.height * .5f, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(event)
            event.recycle()
            advance(48)
        }
    }

    private fun rest() = advance(1_200)
    private fun advance(millis: Long) = repeat((millis / 8).toInt()) { shadowOf(view.context.mainLooper).idleFor(Duration.ofMillis(8)) }
}
