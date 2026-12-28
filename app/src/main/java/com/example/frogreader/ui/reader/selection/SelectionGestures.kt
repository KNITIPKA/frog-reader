package com.example.frogreader.ui.reader.selection

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.dp
import androidx.pdf.selection.text.SteadyFinger

/** How far a finger strays while it means to rest. */
private val TREMBLE = 1.2.dp

/** What the quiet phase before any consumption turned out to be. */
private enum class Intent { TAP, ELSEWHERE, LONG_PRESS }

/**
 * The reader's whole selection gesture, as one state machine.
 *
 * Attached to the box that WRAPS both reading modes, so it can keep a
 * selection alive across a page turn — and therefore it sits *above* the pager
 * and the list in the tree. That is why everything here runs in the **Initial**
 * pass: Main-pass dispatch goes leaf → root, so the pager's `scrollable` would
 * see every move first, claim it at the touch slop and cut the drag off. The
 * brightness edge-drag in `readerGestures` runs on Initial for exactly the same
 * reason.
 *
 * Running first comes with the duty to stay out of the way, so nothing is
 * consumed until a long press has actually fired. Until then a swipe turns the
 * page, a drag scrolls the list, taps hit the page-turn zones and two fingers
 * still pinch — all unchanged. From the long press onwards every change is
 * consumed, so the page cannot slide out from under the selection.
 */
suspend fun PointerInputScope.bookSelectionGestures(
    controller: SelectionController,
    haptics: HapticFeedback,
) {
    val handleRadius = SelectionHitRules.HANDLE_RADIUS.toPx()
    val grabRadius = SelectionHitRules.HANDLE_GRAB_RADIUS.toPx()
    val startGap = SelectionHitRules.START_MAX_GAP.toPx()

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val hadSelection = controller.selection != null
        controller.pressed(down.position)

        // ── Grabbing a handle: no long press needed, it is already ours ──
        val grabbed = if (hadSelection) {
            SelectionHitRules.grabbedHandle(
                start = controller.handleCenter(SelectionEdge.START, handleRadius),
                end = controller.handleCenter(SelectionEdge.END, handleRadius),
                point = down.position,
                radiusPx = grabRadius,
            )
        } else {
            null
        }
        if (grabbed != null) {
            down.consume()
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            dragEdge(controller, down, grabbed, haptics)
            return@awaitEachGesture
        }

        // ── The quiet phase: watch, consume nothing ──────────────────────
        when (awaitIntent(down, hadSelection)) {
            Intent.ELSEWHERE -> return@awaitEachGesture // a swipe, a scroll, a pinch

            Intent.TAP -> {
                // Only reachable with a selection up (see awaitIntent): the
                // first tap puts it away and must not also turn the page.
                controller.clear()
                return@awaitEachGesture
            }

            Intent.LONG_PRESS -> Unit
        }

        val word = controller.wordAt(down.position, maxVerticalGap = startGap)
        if (word == null) {
            // Pressed somewhere with no text under it — an illustration, the
            // empty half of a chapter's last page. Leave the gesture alone
            // rather than reaching for the nearest paragraph.
            return@awaitEachGesture
        }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        controller.set(word)
        dragWords(controller, down, word, haptics)
    }
}

/**
 * Waits out the long-press timeout without consuming anything, and reports
 * what the finger turned out to be doing.
 *
 * Movement is what disqualifies a long press — never `isConsumed`. A touch
 * that lands on a flinging list is consumed by `scrollable` to stop the fling,
 * and refusing to select in that case would mean every press right after a
 * scroll silently did nothing.
 */
private suspend fun AwaitPointerEventScope.awaitIntent(
    down: PointerInputChange,
    hadSelection: Boolean,
): Intent = try {
    withTimeout(viewConfiguration.longPressTimeoutMillis) {
        val slop = viewConfiguration.touchSlop
        var outcome: Intent? = null
        while (outcome == null) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            outcome = when {
                change == null -> Intent.ELSEWHERE
                event.changes.count { it.pressed } > 1 -> Intent.ELSEWHERE
                !change.pressed -> if (hadSelection) {
                    // A tap with a selection up. Swallow the UP — not the
                    // down — so the page-turn zones stay silent while a
                    // SWIPE with a selection up still turns the page.
                    change.consume()
                    Intent.TAP
                } else {
                    Intent.ELSEWHERE
                }

                (change.position - down.position).getDistance() > slop -> Intent.ELSEWHERE
                else -> null // still down, still still: keep waiting
            }
        }
        outcome
    }
} catch (_: PointerEventTimeoutCancellationException) {
    Intent.LONG_PRESS
}

/** Extending a fresh selection. The word the long press landed on stays selected throughout. */
private suspend fun AwaitPointerEventScope.dragWords(
    controller: SelectionController,
    down: PointerInputChange,
    word: BookSelection,
    haptics: HapticFeedback,
) {
    controller.showsHandles = false
    try {
        // A finger that only holds its word trembles. That is neither a choice of more nor a call for the loupe.
        dragSelection(controller, down, BookSelectionDrag(controller, word, word), Offset.Zero, haptics, slop = viewConfiguration.touchSlop)
    } finally {
        controller.showsHandles = true
    }
}

/**
 * Dragging one handle.
 *
 * Dragging an edge past the other one swaps their roles, the way both
 * platforms do it — the finger keeps holding "the edge it is dragging", which
 * after the crossing is the other end of the selection.
 */
private suspend fun AwaitPointerEventScope.dragEdge(
    controller: SelectionController,
    down: PointerInputChange,
    grabbed: SelectionEdge,
    haptics: HapticFeedback,
) {
    val current = controller.selection ?: return
    val fixed = if (grabbed == SelectionEdge.START) current.end else current.start
    // Keep the distance between the finger and the character it grabbed, so
    // the selection does not jump on the first pixel of movement. Measured to
    // the MIDDLE of the caret: its bottom edge belongs to the next line as
    // often as to this one.
    val grabOffset = controller.caretOf(grabbed)?.let { down.position - it.center } ?: Offset.Zero
    dragSelection(controller, down, BookSelectionDrag(controller, BookSelection.of(fixed, fixed), current), grabOffset, haptics)
}

private suspend fun AwaitPointerEventScope.dragSelection(
    controller: SelectionController,
    down: PointerInputChange,
    drag: BookSelectionDrag,
    fingerOffset: Offset,
    haptics: HapticFeedback,
    /** How far the finger goes before it moves anything. */
    slop: Float = 0f,
) {
    val steady = SteadyFinger<BookSelection?>(TREMBLE.toPx())
    controller.loupe = null
    var seen: Offset? = null
    var onItsWay = slop == 0f
    val pressedAt = down.position
    val lifted = consumeDrag(controller, down) { position ->
        onItsWay = onItsWay || (position - pressedAt).getDistance() > slop
        if (!onItsWay) return@consumeDrag
        val at = position - fingerOffset
        // The same place again: the page has moved under a finger that rests.
        val pageMoved = position == seen
        seen = position
        if (pageMoved) drag.forgetLine()
        if (pageMoved || steady.hasMoved(position.x, position.y)) {
            val next = drag.move(at)
            if (next != null && next != controller.selection) {
                controller.set(next)
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            steady.accepted(SystemClock.uptimeMillis(), position.x, position.y, controller.selection)
        }
        controller.loupe = drag.loupeAt(at)
    }
    controller.loupe = null
    if (lifted) steady.lifted(SystemClock.uptimeMillis())?.let(controller::set)
}

/**
 * The shared drag loop. Every change is consumed in the Initial pass, which is
 * what keeps the pager, the list, the tap zones and the brightness edge-drag
 * quiet for as long as the selection owns the finger.
 *
 * A second finger ENDS the drag instead of being consumed: `calculateZoom`
 * ignores consumption, so a pinch would otherwise repaginate the book in the
 * middle of a selection.
 *
 * True when the finger was simply lifted.
 */
private suspend fun AwaitPointerEventScope.consumeDrag(
    controller: SelectionController,
    down: PointerInputChange,
    onMove: (Offset) -> Unit,
): Boolean {
    controller.lastPoint = down.position
    controller.dragStartPoint = down.position
    // Published so the auto-advance loop can re-extend the selection after a
    // page turn, with the same granularity this drag uses.
    controller.extend = onMove
    controller.dragging = true
    try {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: return false
            if (event.changes.count { it.pressed } > 1) return false
            event.changes.forEach { it.consume() }
            if (!change.pressed) return true
            if (change.position != controller.lastPoint) {
                controller.updateDragPoint(change.position)
            }
        }
    } finally {
        controller.dragging = false
        controller.extend = null
        controller.dragStartPoint = null
    }
}
