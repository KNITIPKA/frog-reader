package com.example.frogreader.ui.motion

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Back for a page that rises inside a screen. While the back gesture is held the page gives a little,
 * so it is clear what letting go will do. Subtract the result from the progress of [risingPage].
 */
@Composable
internal fun rememberBackPeek(enabled: Boolean, onBack: () -> Unit): () -> Float {
    val peek = remember { Animatable(0f, visibilityThreshold = .0005f) }
    val scope = rememberCoroutineScope()
    val currentOnBack by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled) { gesture ->
        try {
            gesture.collect { peek.snapTo(it.progress * PeekReach) }
            currentOnBack()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            // Also after Back itself: the page may stay open to ask about unsaved text.
            scope.launch { peek.animateTo(0f, FrogMotion.move(.0005f)) }
        }
    }
    return remember(peek) { { peek.value } }
}

private const val PeekReach = .12f
