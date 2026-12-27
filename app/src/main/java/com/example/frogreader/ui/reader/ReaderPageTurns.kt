package com.example.frogreader.ui.reader

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.example.frogreader.data.PageTurnAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Selection uses the same short transition in every animated renderer. */
internal fun selectionPageTurnSpec(): AnimationSpec<Float> =
    tween(durationMillis = 240, easing = FastOutSlowInEasing)

/** All programmatic page changes honor the chosen animation, including chapter jumps. */
internal suspend fun PagerState.turnReaderPage(
    target: Int,
    animation: PageTurnAnimation,
    animationSpec: AnimationSpec<Float>,
) {
    if (animation == PageTurnAnimation.NONE) scrollToPage(target)
    else animateScrollToPage(target, animationSpec = animationSpec)
}

/**
 * Turns asked for by taps. A turn takes about a third of a second and a quick finger does not wait for it, so the
 * next tap counts from the page the last one was going to, not from the one still leaving the screen.
 */
internal class ReaderTapTurns(
    private val pager: PagerState,
    private val scope: CoroutineScope,
    private val turnTo: suspend (page: Int) -> Unit,
) {
    private var job: Job? = null
    private var goal: Int? = null

    /** The page the pager is on its way to, or the one it rests on. */
    val heading: Int get() = goal ?: if (pager.isScrollInProgress) pager.targetPage else pager.currentPage

    fun turn(delta: Int) = goTo((heading + delta).coerceIn(0, pager.pageCount - 1))

    /** [caught]: the touch has stopped the pages, and they first settle by themselves for a frame. */
    fun goTo(page: Int, caught: Boolean = false) {
        goal = page
        val before = job
        job = scope.launch {
            before?.cancel()
            try {
                if (caught) withFrameNanos { }
                turnTo(page)
            } finally {
                if (job === coroutineContext[Job]) goal = null
            }
        }
    }
}

/** Where on the screen a tap falls: the edges turn pages, the middle calls the menus. */
internal enum class ReaderTapZone { LEFT, CENTER, RIGHT }

internal fun readerTapZone(x: Float, width: Float): ReaderTapZone = when {
    x < width * .22f -> ReaderTapZone.LEFT
    x > width * .78f -> ReaderTapZone.RIGHT
    else -> ReaderTapZone.CENTER
}

/**
 * Moving pages stop under a finger, and the pager keeps that touch to itself. If it turns out to be a tap, it is
 * delivered here together with the page the pager was going to.
 */
internal fun Modifier.tapsOnMovingPages(
    pager: PagerState,
    turns: ReaderTapTurns,
    onTap: (zone: ReaderTapZone, heading: Int) -> Unit,
): Modifier = pointerInput(pager, turns) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.isConsumed || !pager.isScrollInProgress) return@awaitEachGesture
        val heading = turns.heading
        // Whoever takes a touch of moving pages does it at once. An untouched one is an ordinary tap.
        if (awaitPointerEvent(PointerEventPass.Final).changes.none { it.id == down.id && it.isConsumed }) return@awaitEachGesture
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final)
            val finger = event.changes.singleOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (event.changes.size > 1 || finger.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis ||
                (finger.position - down.position).getDistance() > viewConfiguration.touchSlop
            ) return@awaitEachGesture
            if (!finger.pressed) break
        }
        onTap(readerTapZone(down.position.x, size.width.toFloat()), heading)
    }
}
