package com.example.frogreader.ui.reader

import android.os.SystemClock
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.nav.FlingDistance
import com.example.frogreader.ui.nav.FlingSpeed
import com.example.frogreader.ui.nav.LiftThreshold
import com.example.frogreader.ui.nav.PullReach
import com.example.frogreader.ui.nav.RestMillis
import com.example.frogreader.ui.nav.passes
import kotlinx.coroutines.delay

/** A finger pulling the open book down, back into its card. */
internal interface BookPull {
    /** There is a handle to pull now: the page below is built ahead. */
    fun expect()

    fun forget()

    /** False when there is no page below to show: the book then closes in one go. */
    fun begin(): Boolean

    /** The finger is [down] pixels below where it began. */
    fun move(down: Float, height: Float)

    /** The finger let go at [downwards] pixels a second. Without [close] the book goes back to its place. */
    fun end(downwards: Float, height: Float, close: (() -> Unit)?)
}

/** The header is the handle of the book: pulled down, it takes the book away, as the swipe up on its card brings it. */
@Composable
internal fun Modifier.pullsBookAway(enabled: Boolean, onClose: () -> Unit): Modifier {
    val arrival = LocalBookArrival.current
    val pull = arrival.pull
    val haptics = LocalFrogHaptics.current
    val close by rememberUpdatedState(onClose)
    if (pull == null || !enabled) return this
    val landed by remember(arrival) { derivedStateOf { arrival.landed() } }
    if (landed) DisposableEffect(pull) { onDispose { pull.forget() } }
    if (landed) LaunchedEffect(pull) {
        delay(SettleMillis)
        pull.expect()
    }
    val header = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onPlaced { header[0] = it }.pointerInput(pull) {
        val tracker = VelocityTracker()
        var began = 0f
        var down = 0f
        var height = 1f
        var movedAt = 0L
        var pulling = false
        var alone = false
        var far = false
        // The header goes down together with the book, so the finger is measured against the screen.
        fun onScreen(at: Offset): Offset = header[0]?.takeIf { it.isAttached }?.localToRoot(at) ?: at
        fun finish(cancelled: Boolean) {
            if (!pulling) return
            pulling = false
            val speed = if (cancelled || SystemClock.uptimeMillis() - movedAt > RestMillis) 0f else tracker.calculateVelocity().y
            val closes = !cancelled && speed > -FlingSpeed.toPx() && (far || speed > FlingSpeed.toPx() && down > FlingDistance.toPx())
            if (closes && !far) haptics.threshold(true)
            pull.end(speed, height, close.takeIf { closes })
        }
        detectVerticalDragGestures(
            onDragStart = { at ->
                tracker.resetTracking()
                height = header[0]?.takeIf { it.isAttached }?.findRootCoordinates()?.size?.height?.toFloat() ?: 1f
                began = onScreen(at).y
                far = false
                pulling = false
                alone = false
            },
            onVerticalDrag = { change, _ ->
                val at = onScreen(change.position)
                tracker.addPosition(change.uptimeMillis, at)
                movedAt = change.uptimeMillis
                down = at.y - began
                if (!pulling && !alone && down > 0f) {
                    pulling = pull.begin()
                    alone = !pulling
                }
                if (alone && !far && down > height * LiftThreshold / 2) {
                    far = true
                    haptics.threshold(true)
                    close()
                }
                if (pulling) {
                    change.consume()
                    pull.move(down, height)
                    // Measured by the finger alone: the place the book goes to may still be on the move itself.
                    val now = passes(down / (height * PullReach), far)
                    if (now != far) {
                        far = now
                        haptics.threshold(now)
                    }
                }
            },
            onDragCancel = { finish(cancelled = true) },
            onDragEnd = { finish(cancelled = false) },
        )
    }
}

// The header itself comes in first.
private const val SettleMillis = 300L
