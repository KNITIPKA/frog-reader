package androidx.pdf.view.fastscroll

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Added by FrogReader. Turns the way of the finger into the way through the document.
 *
 * The track is as long as the screen while a document can have a thousand pages, so a plain mapping turns ten pages
 * a millimetre. Here a slow finger turns pages one by one, and a quick one still crosses the whole document: the
 * faster it moves, the closer it comes to the plain mapping. What a slow stretch leaves behind is made up on the
 * next quick one, so that a quick move to an end of the track arrives at that end of the document. Short documents,
 * where the plain mapping is already this fine, are not slowed down at all.
 */
internal class FastScrollScrubber(density: Float) {
    private val pxPerPage = DP_PER_PAGE * density
    private val slowSpeed = SLOW_DP_PER_SECOND * density
    private val quickSpeed = QUICK_DP_PER_SECOND * density

    /** The place in the document, 0 to 1. */
    var fraction = 0.0
        private set
    private var pages = 1
    private var lastY = 0f
    private var lastTime = 0L
    private var speed = 0.0

    fun start(fraction: Double, pageCount: Int, y: Float, timeMillis: Long) {
        this.fraction = fraction.coerceIn(0.0, 1.0)
        pages = pageCount.coerceAtLeast(1)
        lastY = y
        lastTime = timeMillis
        speed = 0.0
    }

    /** [y] is where the thumb would be under the finger; it may lie outside of [track]. */
    fun move(y: Float, timeMillis: Long, track: IntRange): Double {
        val way = (y - lastY).toDouble()
        val time = (timeMillis - lastTime).coerceAtLeast(1).toDouble()
        val length = (track.last - track.first).toDouble()
        if (way == 0.0 || length <= 0) return fraction
        speed += (abs(way) / time * 1000 - speed) * (1 - exp(-time / SPEED_MEMORY_MILLIS))

        val plain = 1 / length
        val precise = minOf(plain, 1 / (pages * pxPerPage).toDouble())
        val down = way > 0
        val leftToRead = if (down) 1 - fraction else fraction
        val leftToMove = if (down) track.last - lastY else lastY - track.first
        // Past the end of the track there is nothing to catch up with.
        val quick = if (leftToMove <= 0) plain else (leftToRead / leftToMove).coerceIn(precise, plain * MAX_CATCH_UP)
        val haste = ((speed - slowSpeed) / (quickSpeed - slowSpeed)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
        fraction = (fraction + way * precise.pow(1 - haste) * quick.pow(haste)).coerceIn(0.0, 1.0)

        // The last pages are not left out when the finger slows down right at the end.
        val nearly = NEARLY_PAGES.toDouble() / pages
        if (down && y >= track.last - 1 && 1 - fraction <= nearly) fraction = 1.0
        if (!down && y <= track.first + 1 && fraction <= nearly) fraction = 0.0
        lastY = y
        lastTime = timeMillis
        return fraction
    }

    private companion object {
        /** About two millimetres for a page. */
        const val DP_PER_PAGE = 12f
        const val SLOW_DP_PER_SECOND = 90f
        const val QUICK_DP_PER_SECOND = 480f
        const val SPEED_MEMORY_MILLIS = 40.0
        const val MAX_CATCH_UP = 4.0
        const val NEARLY_PAGES = 3
    }
}
