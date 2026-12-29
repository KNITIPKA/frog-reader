package com.example.frogreader.ui.reader

import android.os.SystemClock
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.pager.PagerState
import kotlin.math.abs

/**
 * How much time a turn has before the reader asks for the next one. A calm turn keeps its full animation, a quick one
 * gets a shorter one that fits between two touches, and at a pace no eye can follow the pages simply change.
 *
 * It lives above the pager: the next part of the book may replace the pager in the middle of quick turning.
 */
internal class ReaderTurnPace(private val now: () -> Long = SystemClock::uptimeMillis) {
    private var last: Long? = null
    private var hurried = false
    private var racing = false

    /** The time for the turn asked for now: null for the usual animation, 0 for none at all. */
    fun nextTurnMillis(): Int? {
        val at = now()
        val gap = last?.let { at - it } ?: CALM_GAP
        last = at
        if (gap >= CALM_GAP) {
            hurried = false
            racing = false
            return null
        }
        // Two short gaps in a row, so that a chance double tap still shows its pages. An uneven finger must not
        // switch the animation on and off either, so leaving takes a longer gap than entering.
        val short = gap < RACING_GAP
        racing = if (racing) gap < SLOWER_GAP else short && hurried
        hurried = short
        // The finger is down for a part of the gap and stops the pages meanwhile.
        return if (racing) 0 else (gap * .6f).toInt().coerceAtLeast(SHORTEST_TURN)
    }

    companion object {
        const val CALM_GAP = 500L
        const val RACING_GAP = 200L
        const val SLOWER_GAP = 300L
        const val SHORTEST_TURN = 100

        /** A volume key held down repeats itself far faster than anybody reads. */
        const val HELD_KEY_GAP = 300L
    }
}

/** The usual slide is short by itself, a hurried one must not take longer. */
private const val HurriedSlideMillis = 160

/**
 * One turn asked for by a tap or a volume key, in the time [ReaderTurnPace] has for it.
 * [sheets] is given by the animations that paint one sheet over another, and only they need it.
 */
internal suspend fun PagerState.turnAtPace(
    target: Int,
    hurriedMillis: Int?,
    usual: AnimationSpec<Float>,
    sheets: PageCurlSession?,
) {
    if (hurriedMillis == 0) {
        scrollToPage(target)
        sheets?.begin(target)
        return
    }
    if (hurriedMillis == null) return animateScrollToPage(target, animationSpec = usual)
    val way = target - (currentPage + currentPageOffsetFraction)
    if (sheets != null && abs(way) > 1.01f) {
        // One sheet moves at a time: the one still in the air has arrived, and only the new one is shown turning.
        val from = if (way > 0f) target - 1 else target + 1
        scrollToPage(from)
        sheets.begin(from)
    }
    animateScrollToPage(
        target,
        animationSpec = PageCurlMotion.hurriedSpec(if (sheets == null) minOf(hurriedMillis, HurriedSlideMillis) else hurriedMillis),
    )
}
