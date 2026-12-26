package com.example.frogreader.reader

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.VectorConverter
import com.example.frogreader.ui.reader.PageCurlDrag
import com.example.frogreader.ui.reader.PageCurlGeometry
import com.example.frogreader.ui.reader.PageCurlGesture
import com.example.frogreader.ui.reader.PageCurlMotion
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCurlMotionTest {
    @Test
    fun `tap starts and stops gently at both display refresh rates`() {
        val animation = animation(PageCurlMotion.turnSpec(), 0f, 1f)
        for (hz in listOf(60, 120)) {
            val frameNanos = 1_000_000_000L / hz
            // A tap begins at rest. The first frame must not throw the sheet
            // through the old 13 percent jump; neither end needs a hard reset.
            assertTrue(animation.getValueFromNanos(frameNanos) < 0.005f)
            assertTrue(1f - animation.getValueFromNanos(animation.durationNanos - frameNanos) < 0.005f)
        }
        assertEquals(0f, animation.getValueFromNanos(0), 0f)
        assertTrue("A tap still feels delayed after 50 ms", animation.getValueFromNanos(50_000_000L) >= 0.02f)
        assertTrue("A full tap takes too long", animation.durationNanos <= 350_000_000L)
        assertEquals(0.5f, animation.getValueFromNanos(animation.durationNanos / 2), 0.00001f)
        assertEquals(1f, animation.getValueFromNanos(animation.durationNanos), 0f)
    }

    @Test
    fun `settling a stopped finger does not invent an initial speed even for a small correction`() {
        for ((from, to) in listOf(0.3f to 1f, 0.1f to 0f, 0.98f to 1f, 0.8f to 0f)) {
            val animation = animation(PageCurlMotion.settleSpec(from, to, 0f), from, to)
            for (hz in listOf(60, 120)) {
                val first = animation.getValueFromNanos(1_000_000_000L / hz)
                assertTrue("Abrupt release at $from → $to", abs(first - from) < 0.002f)
            }
        }
    }

    @Test
    fun `same direction release retains slow and fast gesture speed instead of restarting a tap`() {
        for ((from, to) in listOf(0.3f to 1f, 0.8f to 0f)) {
            for (speed in listOf(0.2f, 0.8f, 2f, 5f)) {
                val velocity = if (to > from) speed else -speed
                val animation = animation(PageCurlMotion.settleSpec(from, to, velocity), from, to)
                val elapsedNanos = 100_000L
                val actualSpeed = (animation.getValueFromNanos(elapsedNanos) - from) * 1_000_000_000f / elapsedNanos
                assertEquals(velocity, actualSpeed, 0.01f)
            }
        }
    }

    @Test
    fun `commit and cancellation stay within their sheet and brake before the final frame`() {
        for (from in listOf(0.001f, 0.02f, 0.1f, 0.3f, 0.5f, 0.8f, 0.98f, 0.999f)) {
            for (to in listOf(0f, 1f)) {
                for (velocity in listOf(-100f, -5f, -0.2f, 0f, 0.2f, 5f, 100f, Float.NaN, Float.POSITIVE_INFINITY)) {
                    val spec = PageCurlMotion.settleSpec(from, to, velocity)
                    val animation = animation(spec, from, to)
                    assertTrue(spec.durationMillis in 100..340)
                    var previous = from
                    for (sample in 0..1000) {
                        val value = animation.getValueFromNanos(animation.durationNanos * sample / 1000)
                        assertTrue(value.isFinite())
                        assertTrue(value in minOf(from, to)..maxOf(from, to))
                        assertTrue("Release reversed at $from → $to, v=$velocity", (value - previous) * (to - from) >= -0.000001f)
                        previous = value
                    }
                    assertEquals(to, previous, 0f)
                    val beforeEnd = animation.getValueFromNanos(animation.durationNanos - 1_000_000L)
                    assertTrue("Hard stop at $from → $to", abs(to - beforeEnd) < 0.00001f)
                }
            }
        }
    }

    @Test
    fun `an already flat sheet finishes without waiting through an empty animation`() {
        for (endpoint in listOf(0f, 1f)) {
            val animation = animation(PageCurlMotion.settleSpec(endpoint, endpoint, 10f), endpoint, endpoint)
            assertEquals(0L, animation.durationNanos)
            assertEquals(endpoint, animation.getValueFromNanos(0), 0f)
        }
    }

    @Test
    fun `the paper leaves the finger at the speed it had under it`() {
        // A straight swipe: compare where the grip is drawn before and after the finger lifts.
        for (rtl in listOf(false, true)) for (backward in listOf(false, true)) for (start in listOf(0.05f, 0.3f, 0.5f)) {
            val away = if (rtl xor backward) 1f else -1f
            val startX = if (rtl xor backward) start else 1f - start
            val gesture = PageCurlGesture(143, backward, rtl, startX, 0.6f, 2f)
            val speed = 3f
            fun gripAt(travel: Float): Float {
                gesture.move(startX + away * travel, 0.6f)
                return grip(gesture, rtl, startX, startX + away * travel, gesture.progress, gesture.progress)
            }
            val travel = 0.3f
            val step = 0.002f
            val held = (gripAt(travel + step) - gripAt(travel - step)) / (2f * step) * speed
            gesture.move(startX + away * travel, 0.6f)
            val reference = gesture.progress
            val velocity = gesture.progressVelocity(away * speed, 0f, gesture.neighbourPage)
            val onward = if (gesture.endpoint(gesture.neighbourPage) > 0.5f) step else -step
            val x = startX + away * travel
            val settling = (grip(gesture, rtl, startX, x, reference + onward, reference) -
                grip(gesture, rtl, startX, x, reference, reference)) / onward * velocity
            assertEquals("rtl=$rtl backward=$backward start=$start", held, settling, abs(held) * 0.12f)
            // Back the way it came, the paper starts gently instead of being thrown on.
            val reversed = gesture.progressVelocity(-away * speed, 0f, gesture.neighbourPage)
            assertTrue(reversed * (gesture.endpoint(gesture.neighbourPage) - reference) < 0f)
        }
    }

    /** Where the free edge at the finger's height is drawn, in page widths. */
    private fun grip(gesture: PageCurlGesture, rtl: Boolean, startX: Float, x: Float, progress: Float, reference: Float): Float {
        val geometry = PageCurlGeometry()
        geometry.update(1000f, 2000f, progress, 0.6f, rtl, PageCurlDrag(startX, 0.6f, x, 0.6f, reference), backward = gesture.backward)
        return geometry.strips[geometry.stripCount - 1].destination[2] / 1000f
    }

    private fun animation(spec: TweenSpec<Float>, from: Float, to: Float) = TargetBasedAnimation(
        animationSpec = spec,
        typeConverter = Float.VectorConverter,
        initialValue = from,
        targetValue = to,
    )
}
