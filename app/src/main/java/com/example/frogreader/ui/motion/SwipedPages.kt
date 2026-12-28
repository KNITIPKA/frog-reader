package com.example.frogreader.ui.motion

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * One tick at the moment a swipe brings another page over the middle of the screen. Not when it comes to rest:
 * by then the finger is long gone and the answer feels late. A tap on a tab has its own answer.
 */
@Composable
internal fun TickOnSwipe(pager: PagerState, feedback: FrogHaptics.() -> Unit = { tick() }) {
    val haptics = LocalFrogHaptics.current
    val answer by rememberUpdatedState(feedback)
    LaunchedEffect(pager, haptics) {
        var swiped = false
        var last = pager.currentPage
        launch { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) swiped = true } }
        snapshotFlow { pager.isScrollInProgress to pager.currentPage }.collect { (moving, page) ->
            if (moving && swiped && page != last) haptics.answer()
            last = page
            if (!moving) swiped = false
        }
    }
}

/**
 * How many pages on each side to keep ready (`beyondViewportPageCount`). None while the screen opens, then one more
 * each quiet moment, so that by the first tap on a tab there is nothing left to build.
 */
@Composable
internal fun rememberReadyPages(pager: PagerState, ready: Boolean = true, busy: () -> Boolean = { false }): Int {
    var beyond by remember(pager) { mutableIntStateOf(0) }
    val isBusy by rememberUpdatedState(busy)
    LaunchedEffect(pager, ready) {
        if (!ready) return@LaunchedEffect
        delay(350)
        while (beyond < pager.pageCount - 1) {
            delay(120)
            snapshotFlow { pager.isScrollInProgress || isBusy() }.first { !it }
            beyond++
        }
    }
    return beyond
}

/**
 * Back from a later page to the first one, or to the one [to] names, which comes in under the finger.
 * [onSelect] finishes the move either way.
 */
@Composable
internal fun PagerBackHandler(pager: PagerState, enabled: Boolean, to: (Int) -> Int = { 0 }, onSelect: (Int) -> Unit) {
    val select by rememberUpdatedState(onSelect)
    val target by rememberUpdatedState(to)
    PredictiveBackHandler(enabled) { gesture ->
        val from = pager.currentPage
        val goal = target(from)
        try {
            // One scroll for the whole gesture: the chosen tab changes when it ends, not on the way.
            pager.scroll(MutatePriority.UserInput) {
                val start = pager.currentPage + pager.currentPageOffsetFraction
                gesture.collect { event ->
                    val now = pager.currentPage + pager.currentPageOffsetFraction
                    scrollBy((start + (goal - start) * event.progress - now) * (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing))
                }
            }
            select(goal)
        } catch (cancelled: CancellationException) {
            select(from)
            throw cancelled
        }
    }
}
