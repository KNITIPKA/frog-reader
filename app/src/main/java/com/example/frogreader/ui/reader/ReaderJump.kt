package com.example.frogreader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A jump to another place of the book: a chapter, a bookmark, a quote, the way back. The page being left goes out at
 * the touch itself, towards the side it lies on, and the new one comes in from the other. In between there is nothing
 * to see, so a far chapter may be read from the file and laid out there, and near and far places feel the same.
 * Everything runs on springs: the next touch takes over from wherever the page is.
 */
@Stable
internal class ReaderJump(private val scope: CoroutineScope) {
    /** 1 for a page in its place, 0 for one that is gone. */
    private val presence = Animatable(1f, .004f)
    /** Which side the page is on, as a part of [Travel]. */
    private val shift = Animatable(0f, .002f)
    private var job: Job? = null
    private var side = 1f
    private var away = false

    /** The old page can still be seen, so the new one has to wait. */
    var leaving by mutableStateOf(false)
        private set

    /** Laying the pages out anew would show in the middle of the motion. */
    var moving by mutableStateOf(false)
        private set

    /** [towards] is where the new place lies: 1 further to the right or down, -1 the other way. */
    fun leave(towards: Int) {
        side = if (towards < 0) -1f else 1f
        away = true
        leaving = true
        moving = true
        replaceJob {
            // The first frame of a spring stands still. The touch is answered by the very next picture instead.
            presence.snapTo(minOf(presence.value, FirstPresence))
            coroutineScope {
                launch { shift.animateTo(-side * LeavingShare, spring(stiffness = LeavingStiffness)) }
                // The rest of the fade is too faint to be seen: the new page need not wait for it.
                presence.animateTo(0f, FrogMotion.makeWay) { if (value < Unseen) left() }
            }
            left()
            // A place that takes this long to open leaves the reader with the page they had.
            delay(PatienceMillis)
            comeIn()
        }
    }

    private fun left() {
        leaving = false
        moving = false
    }

    /** The new place is laid out; does nothing for a page that has not left. */
    fun arrive() {
        if (!away) return
        replaceJob { comeIn() }
    }

    /** Suspends until the old page cannot be seen any more. */
    suspend fun gone() {
        snapshotFlow { leaving }.first { !it }
    }

    private suspend fun comeIn() {
        away = false
        leaving = false
        moving = true
        shift.snapTo(side)
        presence.snapTo(maxOf(presence.value, FirstGlimpse))
        coroutineScope {
            launch { shift.animateTo(0f, spring(stiffness = ArrivingStiffness)) }
            presence.animateTo(1f, FrogMotion.takeOver)
        }
        moving = false
    }

    private fun replaceJob(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }

    /** Pages lie side by side, a text that is scrolled lies up and down. */
    fun modifier(vertical: Boolean): Modifier = Modifier.graphicsLayer {
        alpha = presence.value.coerceIn(0f, 1f)
        val way = shift.value * Travel.toPx()
        if (vertical) translationY = way else translationX = way
    }

    private companion object {
        val Travel = 56.dp
        const val FirstPresence = .8f
        const val FirstGlimpse = .2f
        const val Unseen = .1f
        const val LeavingShare = .5f
        const val LeavingStiffness = 2_400f
        const val ArrivingStiffness = 520f
        const val PatienceMillis = 1_500L
    }
}

/** The side of the screen a place [to] comes from, seen from the place [from]. */
internal fun readerJumpSide(from: ReaderReturnLocation.Main, to: ReaderReturnLocation.Main, reversed: Boolean): Int {
    val forward = compareValuesBy(to, from, { it.flatItemIndex }, { it.charOffset ?: 0 }) >= 0
    return if (forward != reversed) 1 else -1
}
