package com.example.frogreader.ui.nav

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pages inside one screen of the app, such as the sections of Settings. They are full pages for the eye, so they
 * move as [AppPages] does: over from the right, and back under the finger. Each page draws its own background.
 *
 * [stack] is the way here, first page first; [onBack] takes its last page away. [arrival] is a page the screen was
 * opened for: it comes together with the screen, not after it.
 */
@Composable
internal fun <T : Any> InnerPages(
    stack: List<T>, onBack: () -> Unit, modifier: Modifier = Modifier, arrival: T? = null, content: @Composable (T) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val stage = remember { PageStage<T>(scope, keyOf = { it }, isReader = { false }).also { it.show(stack, animate = false) } }
    val goBack by rememberUpdatedState(onBack)
    val saved = rememberSaveableStateHolder()
    val visited = remember { mutableSetOf<T>() }
    val arriving = remember { booleanArrayOf(arrival != null) }
    LaunchedEffect(stack) {
        val together = arriving[0] && stack.last() == arrival
        if (together) arriving[0] = false
        stage.show(stack, animate = !together)
    }
    LaunchedEffect(stage.settled, stack) {
        // A page that has gone for good starts anew next time; one still on the way back keeps its place.
        if (stage.settled) visited.filter { it !in stack }.forEach { saved.removeState(it); visited -= it }
        visited += stack
    }
    val waiting = remember { arrayOfNulls<Job>(1) }
    PredictiveBackHandler(enabled = stack.size > 1) { gesture ->
        waiting[0]?.cancel()
        try {
            var held = false
            gesture.collect { event ->
                if (!held) { held = true; stage.hold(stack[stack.size - 2]) }
                stage.drag(event.progress, event.frameTimeMillis)
            }
            goBack()
            // The screen may have had a reason to stay.
            if (held) waiting[0] = scope.launch { delay(300); stage.release() }
        } catch (cancelled: CancellationException) {
            stage.release()
            throw cancelled
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier) {
        stage.pages.forEach { page ->
            key(page.key) {
                Box(Modifier.fillMaxSize().onStage(stage, page, rtl).ignoreTouch(page.leaving)) {
                    saved.SaveableStateProvider(page.key) { content(page.entry) }
                }
            }
        }
    }
}
