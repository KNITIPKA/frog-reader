package com.example.frogreader.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import kotlinx.coroutines.delay

private class Last<T : Any>(var value: T?)

/** What was shown last, for content that is still leaving after its data is gone. */
@Composable
internal fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { Last(value) }
    if (value != null) last.value = value
    return value ?: last.value
}

/** A message or a row that unfolds in the flow of a page and folds away with the same words. */
@Composable
internal fun <T : Any> Unfolding(value: T?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val shown = rememberLast(value)
    AnimatedVisibility(value != null, modifier, enter = FrogMotion.unfold(), exit = FrogMotion.fold()) {
        if (shown != null) content(shown)
    }
}

/** A text or a picture that changes in place. The room it takes follows without being cut. */
@Composable
internal fun <T> Swapping(
    target: T, modifier: Modifier = Modifier, alignment: Alignment = Alignment.CenterStart,
    key: (T) -> Any? = { it }, content: @Composable (T) -> Unit,
) {
    AnimatedContent(target, modifier, contentAlignment = alignment, contentKey = key, label = "swap",
        transitionSpec = { FrogMotion.swap() using SizeTransform(clip = false) { _, _ -> FrogMotion.resize } }) {
        // The box takes a fixed size when there is one, so the content keeps its own size and place in it.
        Box(contentAlignment = alignment) { content(it) }
    }
}

/** The app's springs for a row that is added, removed or moved. [placed] is off while the finger owns the places. */
internal fun LazyItemScope.itemMotion(placed: Boolean): Modifier = with(this) {
    Modifier.animateItem(FrogMotion.fadeAlpha, if (placed) FrogMotion.itemPlacement else null, FrogMotion.fadeAlpha)
}

/**
 * True while rows are taking new places. The rest of the time a row simply stands below its neighbour:
 * one that chased a neighbour growing or folding on its own spring would slide over it.
 */
@Composable
internal fun rememberMoving(order: Any?): Boolean {
    var settled by remember { mutableStateOf(order) }
    LaunchedEffect(order) { if (settled != order) { delay(600); settled = order } }
    return settled != order
}

/** Tells whether a finger is down, without taking anything from the gestures inside. */
internal fun Modifier.watchTouch(onTouch: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.any { it.pressed }
                onTouch(down)
            } while (down)
        } finally {
            onTouch(false)
        }
    }
}

/** Saving takes a few milliseconds: a bar or a spinner that blinks would look like a fault. */
@Composable
internal fun rememberSlow(busy: Boolean): Boolean {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { slow = false; if (busy) { delay(300); slow = true } }
    return busy && slow
}

@Composable
internal fun SlowProgressBar(busy: Boolean, modifier: Modifier = Modifier) {
    Fading(rememberSlow(busy), modifier) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
}

@Composable
internal fun Fading(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(FrogMotion.fadeAlpha), exit = fadeOut(FrogMotion.fadeAlpha)) { content() }
}

/** Waiting for a page's data. It normally is there already, so this shows only a real wait. */
@Composable
internal fun SlowSpinner(modifier: Modifier = Modifier) {
    if (rememberSlow(true)) CircularProgressIndicator(modifier)
}

/** A small part in a place kept for it. */
@Composable
internal fun Popping(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, modifier, enter = FrogMotion.appear(), exit = FrogMotion.vanish()) { content() }
}

/** The scale of a small thing that lands each time [key] changes. What a page opens with stands still. */
@Composable
internal fun rememberLanding(key: Any?, from: Float = .7f): () -> Float {
    val opened = remember { booleanArrayOf(false) }
    val scale = remember(key) { Animatable(if (opened[0]) from else 1f) }
    LaunchedEffect(scale) {
        opened[0] = true
        if (scale.value != 1f) scale.animateTo(1f, FrogMotion.pop(.002f))
    }
    return { scale.value }
}

/** A flat Material surface that gives way under the finger. */
@Composable
internal fun PressSurface(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, shape: Shape, color: Color,
    contentColor: Color = MaterialTheme.colorScheme.onSurface, border: BorderStroke? = null, content: @Composable () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    Surface(onClick, modifier.pressScale(press), enabled, shape, color, contentColor, border = border,
        interactionSource = press, content = content)
}

/** Rows of one card touch: only the first and the last have round outer corners, and they pass them on softly. */
@Composable
internal fun rowShape(first: Boolean, last: Boolean, round: Dp): RoundedCornerShape {
    val top by animateDpAsState(if (first) round else 6.dp, FrogMotion.quick(.1.dp), label = "row top")
    val bottom by animateDpAsState(if (last) round else 6.dp, FrogMotion.quick(.1.dp), label = "row bottom")
    return RoundedCornerShape(top, top, bottom, bottom)
}
