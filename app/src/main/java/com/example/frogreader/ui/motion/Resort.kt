package com.example.frogreader.ui.motion

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * A list put in another order by choice. Nobody can follow twenty rows flying through each other, so the new
 * order is simply there, in the very frame it is known, and settles into place. The list is never empty on the way.
 * While [running], rows must not travel (`placementSpec = null`).
 */
@Stable
internal class Resort(private val scope: CoroutineScope) {
    private var shown by mutableFloatStateOf(1f)
    private var job: Job? = null
    private var waiting: (() -> Unit)? = null
    private var order: Any? = Unset

    var running by mutableStateOf(false)
        private set

    /** For the list itself. */
    val modifier: Modifier = Modifier.graphicsLayer {
        alpha = lerp(.6f, 1f, shown)
        translationY = (1f - shown) * 14.dp.toPx()
    }

    /**
     * [change] sets the new order. It may arrive later: until then the old one stays in view.
     * [toTop] runs in the frame in which it arrives, or by itself when the order turns out to be the same.
     */
    operator fun invoke(toTop: () -> Unit = {}, change: () -> Unit) {
        job?.cancel()
        running = true
        waiting = toTop
        change()
        job = scope.launch {
            delay(SameOrder)
            arrive()
        }
    }

    /** After every composition, before the list is measured. */
    internal fun follow(next: Any?) {
        if (order == next) return
        val first = order === Unset
        order = next
        if (!first) arrive()
    }

    private fun arrive() {
        val toTop = waiting ?: return
        waiting = null
        toTop()
        shown = 0f
        val before = job
        job = scope.launch {
            animate(0f, 1f, animationSpec = FrogMotion.takeOver) { value, _ -> shown = value.coerceIn(0f, 1f) }
            running = false
        }
        before?.cancel()
    }

    private companion object {
        val Unset = Any()
        /** An order that has not changed by now is the same one. */
        const val SameOrder = 250L
    }
}

/** [order] is what the list shows now, for example the ids of its rows. */
@Composable
internal fun rememberResort(order: Any?): Resort {
    val scope = rememberCoroutineScope()
    return remember { Resort(scope) }.also { resort -> SideEffect { resort.follow(order) } }
}
