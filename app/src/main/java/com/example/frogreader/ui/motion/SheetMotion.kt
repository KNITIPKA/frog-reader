package com.example.frogreader.ui.motion

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Slides a bottom panel away and runs [then] as soon as nothing of it can be seen. `SheetState.hide()`
 * returns only when its spring has died down, twice as late: long enough to feel like the app is thinking.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun CoroutineScope.slideAway(state: SheetState, then: () -> Unit) = launch {
    val hiding = launch { state.hide() }
    var last = state.offsetOrNull() ?: 0f
    var lastFrame = withFrameNanos { it }
    var fastest = 0f
    while (hiding.isActive) {
        val frame = withFrameNanos { it }
        val now = state.offsetOrNull() ?: break
        val speed = (now - last) / ((frame - lastFrame) / 1_000_000f).coerceAtLeast(1f)
        last = now
        lastFrame = frame
        if (speed > fastest) fastest = speed else if (fastest > .3f && speed < fastest * .6f && speed < OutOfSight) break
    }
    then()
}

@OptIn(ExperimentalMaterial3Api::class)
private fun SheetState.offsetOrNull(): Float? = runCatching { requireOffset() }.getOrNull()

/** Pixels per millisecond. Once slower, the panel's spring is within some forty pixels of its end, and the next page needs a few frames to start. */
private const val OutOfSight = 2f
