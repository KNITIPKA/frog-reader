@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.example.frogreader.ui.reader.pdf

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Observe a fitted page's horizontal drag without cancelling the native multi-touch stream. */
@Composable
internal fun Modifier.pdfSinglePageDrag(
    pager: PagerState,
    enabled: Boolean,
    canScrollVertically: Boolean,
    onGrab: () -> Int?,
    onDragging: (Boolean) -> Unit,
    onRelease: (Int, Float) -> Unit,
): Modifier {
    val canDrag by rememberUpdatedState(enabled)
    val verticalScrollAvailable by rememberUpdatedState(canScrollVertically)
    val grabbed by rememberUpdatedState(onGrab)
    val draggingChanged by rememberUpdatedState(onDragging)
    val released by rememberUpdatedState(onRelease)
    val flingVelocity = with(LocalDensity.current) { 240.dp.toPx() }
    val longPressTimeout = LocalViewConfiguration.current.longPressTimeoutMillis
    return pointerInput(pager, flingVelocity, longPressTimeout) {
        var dragging = false
        var startPage = pager.currentPage
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!canDrag) return@awaitEachGesture
                val interrupted = pager.isScrollInProgress
                val interruptedTarget = grabbed() // Cancel settling immediately, keeping the exact on-screen offset.
                startPage = pager.currentPage
                val initialOffset = pager.currentPageOffsetFraction
                var intendedOffset = initialOffset
                val start = down.position
                val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, start) }
                var previousX = start.x
                var cancelled = false
                var handedToPinch = false
                val slop = viewConfiguration.touchSlop
                val lastPage = (pager.pageCount - 1).coerceAtLeast(0)
                val minOffset = if (startPage <= 0) 0f else -1f
                val maxOffset = if (startPage >= lastPage) 0f else 1f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (event.changes.count { it.pressed } > 1) {
                        // AndroidView keeps the original DOWN and receives POINTER_DOWN. Restore
                        // the touched sheet synchronously, before the native detector sees it;
                        // an asynchronous page-settle animation would move the pinch pivot.
                        val pageSize = pager.layoutInfo.pageSize.toFloat()
                        pager.dispatchRawDelta((startPage - pager.currentPage - pager.currentPageOffsetFraction) * pageSize)
                        if (dragging) draggingChanged(false)
                        dragging = false
                        handedToPinch = true
                        break
                    }
                    if (change == null || event.changes.size != 1 || (!dragging && !canDrag)) {
                        cancelled = true
                        break
                    }
                    // Record historical high-rate samples and only pressed movement points so a
                    // stationary ACTION_UP pause never drags release velocity down toward zero.
                    for (sample in change.historical) {
                        velocity.addPosition(sample.uptimeMillis, sample.position)
                    }
                    if (change.pressed) {
                        velocity.addPosition(change.uptimeMillis, change.position)
                    }
                    val dx = change.position.x - start.x
                    val dy = change.position.y - start.y
                    if (!dragging) {
                        if (!change.pressed || change.uptimeMillis - down.uptimeMillis >= longPressTimeout) break
                        if (verticalScrollAvailable) {
                            if (abs(dy) > slop && abs(dy) > abs(dx) * 1.25f) break
                            if (abs(dx) <= slop || abs(dx) <= abs(dy) * 1.05f) continue
                        } else {
                            // Fitted sheets have no vertical scroll to protect; allow natural
                            // one-handed thumb arcs while still ignoring steep vertical drags.
                            if (abs(dy) > slop * 2f && abs(dy) > abs(dx) * 2f) break
                            if (abs(dx) <= slop * 0.75f || abs(dx) < abs(dy) * 0.85f) continue
                        }
                        dragging = true
                        draggingChanged(true)
                        // Start dragging smoothly from the slop boundary without an initial jump.
                        val anchorSlop = if (verticalScrollAvailable) slop else slop * 0.75f
                        previousX = start.x + anchorSlop * if (dx > 0f) 1f else -1f
                    }
                    val pageSize = pager.layoutInfo.pageSize.toFloat()
                    if (pageSize > 0f) {
                        val position = pager.currentPage + pager.currentPageOffsetFraction - startPage
                        val requested = -(change.position.x - previousX)
                        intendedOffset = (intendedOffset + requested / pageSize).coerceIn(minOffset, maxOffset)
                        pager.dispatchRawDelta((intendedOffset - position) * pageSize)
                    }
                    previousX = change.position.x
                    if (!change.pressed) break
                }
                if (dragging) {
                    val releaseVelocityX = if (cancelled) 0f else velocity.calculateVelocity().x
                    val targetPage = if (cancelled) startPage else pdfDragReleaseTarget(
                        startPage = startPage,
                        initialOffset = initialOffset,
                        intendedOffset = intendedOffset,
                        velocityX = releaseVelocityX,
                        minimumVelocity = flingVelocity,
                        settlingTarget = interruptedTarget,
                        pageCount = pager.pageCount,
                    )
                    dragging = false
                    draggingChanged(false)
                    released(targetPage, releaseVelocityX)
                } else if (interrupted && !handedToPinch) {
                    released(interruptedTarget ?: startPage, 0f)
                }
            }
        } finally {
            if (dragging) {
                draggingChanged(false)
                released(startPage, 0f)
            }
        }
    }
}

/** A quick flick follows velocity; a slow drag must expose at least a quarter of the next sheet. */
internal fun pdfDragTarget(pageOffset: Float, velocityX: Float, minimumVelocity: Float): Int = when {
    !pageOffset.isFinite() || !velocityX.isFinite() -> 0
    abs(velocityX) >= minimumVelocity && abs(pageOffset) > 0.01f -> when {
        velocityX < 0f && pageOffset > 0f -> 1
        velocityX > 0f && pageOffset < 0f -> -1
        else -> 0 // Reversing the flick returns to the sheet where the drag began.
    }
    pageOffset >= 0.25f -> 1
    pageOffset <= -0.25f -> -1
    else -> 0
}

/**
 * Resolves the target page on drag release, including rapid consecutive flicks that interrupt an
 * in-flight settle animation so fast paging never swallows the next flick.
 */
internal fun pdfDragReleaseTarget(
    startPage: Int,
    initialOffset: Float,
    intendedOffset: Float,
    velocityX: Float,
    minimumVelocity: Float,
    settlingTarget: Int?,
    pageCount: Int,
): Int {
    if (pageCount <= 1) return 0
    val lastPage = pageCount - 1
    if (!initialOffset.isFinite() || !intendedOffset.isFinite() || !velocityX.isFinite()) {
        return startPage.coerceIn(0, lastPage)
    }
    if (settlingTarget == null && abs(initialOffset) < 0.01f) {
        return (startPage + pdfDragTarget(intendedOffset, velocityX, minimumVelocity)).coerceIn(0, lastPage)
    }
    val dragDelta = intendedOffset - initialOffset
    val currentPos = startPage + intendedOffset
    val initialPos = startPage + initialOffset
    val hasFlick = abs(velocityX) >= minimumVelocity && abs(dragDelta) > 0.01f && dragDelta * (-velocityX) > 0f
    val target = when {
        hasFlick && velocityX < 0f -> {
            if (settlingTarget != null && settlingTarget > initialPos + 0.01f) settlingTarget + 1
            else floor(currentPos.toDouble()).toInt() + 1
        }
        hasFlick && velocityX > 0f -> {
            if (settlingTarget != null && settlingTarget < initialPos - 0.01f) settlingTarget - 1
            else ceil(currentPos.toDouble()).toInt() - 1
        }
        else -> {
            val reversedFlick = abs(velocityX) >= minimumVelocity && dragDelta * (-velocityX) < 0f
            if (reversedFlick) startPage
            else when {
                intendedOffset >= 0.25f && dragDelta >= 0f -> startPage + 1
                intendedOffset <= -0.25f && dragDelta <= 0f -> startPage - 1
                intendedOffset >= 0.5f -> startPage + 1
                intendedOffset <= -0.5f -> startPage - 1
                else -> startPage
            }
        }
    }
    return target.coerceIn(0, lastPage)
}

/** Crisp critically-damped spring settle carrying finger velocity directly without overshoot. */
internal suspend fun settlePdfPage(pager: PagerState, target: Int, fingerVelocity: Float) {
    val pageSize = pager.layoutInfo.pageSize.toFloat()
    if (pageSize <= 0f) { pager.scrollToPage(target); return }
    val pages = target - pager.currentPage - pager.currentPageOffsetFraction
    if (abs(pages) > 1.5f) {
        pager.animateScrollToPage(target, animationSpec = tween(180))
        return
    }
    val distance = pages * pageSize
    if (abs(distance) < 0.5f) { pager.scrollToPage(target); return }
    // Convert finger pixel velocity (right = +) into pager scroll velocity (forward/next = +).
    val scrollVelocity = if (fingerVelocity.isFinite()) (-fingerVelocity).coerceIn(-6_000f, 6_000f) else 0f
    // Only carry initial velocity that moves toward the target; opposing velocity starts clean.
    val initialVelocity = if (scrollVelocity * distance > 0f) scrollVelocity else 0f
    pager.scroll {
        var previous = 0f
        animate(
            initialValue = 0f,
            targetValue = distance,
            initialVelocity = initialVelocity,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = 750f,
                visibilityThreshold = 0.5f,
            ),
        ) { value, _ ->
            scrollBy(value - previous)
            previous = value
        }
    }
    pager.scrollToPage(target)
}
