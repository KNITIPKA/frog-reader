package androidx.pdf.view.fastscroll

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One pixel is one dp here, and the track is that of a usual phone. */
class FastScrollScrubberTest {
    private val track = 100..720
    private val longBooks = listOf(100, 151, 400, 1000, 1500)

    private inner class Finger(val pages: Int, fraction: Double) {
        val scrubber = FastScrollScrubber(1f)
        var y = (track.first + fraction * (track.last - track.first)).toFloat()
        var time = 1_000L
        init { scrubber.start(fraction, pages, y, time) }

        /** Moves by [way] at [speed] dp a second, an event every 8 ms. Returns the pages turned. */
        fun move(way: Float, speed: Float): Double {
            val before = scrubber.fraction
            val steps = (abs(way) / speed * 1000 / 8).toInt().coerceAtLeast(1)
            repeat(steps) { y += way / steps; time += 8; scrubber.move(y, time, track) }
            return (scrubber.fraction - before) * pages
        }
    }

    @Test
    fun aMillimetreNeverTurnsMoreThanAPage() {
        for (pages in longBooks) for (speed in listOf(10f, 30f, 60f, 90f)) {
            val turned = Finger(pages, .4).move(6.3f, speed)
            assertTrue("$pages pages at $speed: $turned", turned in .3..1.0)
        }
    }

    @Test
    fun aJerkOfAMillimetreStaysNearby() {
        for (pages in longBooks) {
            val turned = Finger(pages, .4).move(6.3f, 250f)
            assertTrue("$pages pages: $turned", turned < 3)
        }
    }

    @Test
    fun aQuickSweepCrossesTheWholeBook() {
        for (pages in longBooks + 20) {
            val finger = Finger(pages, 0.0)
            finger.move(620f, 1500f)
            assertEquals("$pages pages down", 1.0, finger.scrubber.fraction, 0.0)
            finger.move(-620f, 1500f)
            assertEquals("$pages pages up", 0.0, finger.scrubber.fraction, 0.0)
        }
    }

    @Test
    fun aQuickSweepToTheEndMakesUpForASlowStretch() {
        val finger = Finger(1000, 0.0)
        finger.move(200f, 60f)
        assertTrue("precise first: ${finger.scrubber.fraction}", finger.scrubber.fraction < .02)
        finger.move(420f, 1500f)
        assertEquals(1.0, finger.scrubber.fraction, 0.0)
    }

    @Test
    fun aShortBookFollowsTheFingerExactly() {
        val finger = Finger(40, 0.0)
        finger.move(310f, 40f)
        assertEquals(.5, finger.scrubber.fraction, .001)
    }

    @Test
    fun touchingAloneMovesNothing() {
        val finger = Finger(1000, .3337)
        assertEquals(.3337, finger.scrubber.move(finger.y, 2_000L, track), 0.0)
    }

    @Test
    fun fasterNeverMeansFewerPages() {
        var last = 0.0
        for (speed in listOf(30f, 90f, 150f, 250f, 400f, 700f, 1500f)) {
            val turned = Finger(1000, .3).move(100f, speed)
            assertTrue("$speed: $turned after $last", turned >= last - 1e-6)
            last = turned
        }
    }
}
