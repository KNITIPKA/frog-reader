package com.example.frogreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

class PinchHandlers(
    val onPinch: (Float) -> Unit,
    val onPinchEnd: () -> Unit,
)

class BrightnessHandlers(
    /** delta is a fraction of full brightness (drag up → positive). */
    val onDelta: (Float) -> Unit,
)

/**
 * Tap zones (left/right/center), two-finger pinch for font size and a
 * brightness drag along the left screen edge.
 */
internal fun Modifier.readerGestures(
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    pinchHandlers: PinchHandlers,
    brightnessHandlers: BrightnessHandlers?,
    enabled: Boolean = true,
    tapGestureKey: Any? = Unit,
): Modifier {
    if (!enabled) return this
    return this
        .pointerInput(tapGestureKey) {
            detectTapGestures { offset ->
                when (readerTapZone(offset.x, size.width.toFloat())) {
                    ReaderTapZone.LEFT -> onTapLeft()
                    ReaderTapZone.RIGHT -> onTapRight()
                    ReaderTapZone.CENTER -> onTapCenter()
                }
            }
        }
        .pointerInput(pinchHandlers) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                var zoomed = false
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } >= 2) {
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) {
                            pinchHandlers.onPinch(zoom)
                            zoomed = true
                            event.changes.forEach { it.consume() }
                        }
                    }
                    if (event.changes.none { it.pressed }) break
                }
                if (zoomed) pinchHandlers.onPinchEnd()
            }
        }
        .pointerInput(brightnessHandlers) {
            if (brightnessHandlers == null) return@pointerInput
            // Runs in the Initial pass so the edge drag wins over list scrolling.
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                if (down.position.x > size.width * 0.12f) return@awaitEachGesture

                val slop = viewConfiguration.touchSlop
                var dragging = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    if (event.changes.count { it.pressed } > 1) break // pinch takes over
                    // Text selection runs on Initial too, one level up, and the
                    // page margin it starts in is inside this edge zone. Once it
                    // claims the gesture, the brightness is not ours to change.
                    if (change.isConsumed) break

                    val totalDx = change.position.x - down.position.x
                    val totalDy = change.position.y - down.position.y
                    if (!dragging) {
                        if (abs(totalDy) > slop && abs(totalDy) > abs(totalDx) * 1.5f) {
                            dragging = true
                        } else if (abs(totalDx) > slop) {
                            break // horizontal → let the pager/scroll have it
                        }
                    }
                    if (dragging) {
                        val dy = change.position.y - change.previousPosition.y
                        brightnessHandlers.onDelta(-dy / (size.height * 0.7f))
                        change.consume()
                    }
                }
            }
        }
}

/** Small sun pill shown near the left edge while brightness changes. */
@Composable
internal fun BrightnessOverlay(
    brightness: Float?,
    visibleUntil: Long,
    colors: ReaderColors,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(visibleUntil) {
        if (visibleUntil == 0L) return@LaunchedEffect
        visible = true
        delay((visibleUntil - System.currentTimeMillis()).coerceAtLeast(0).milliseconds)
        visible = false
    }
    AnimatedVisibility(
        visible = visible && brightness != null,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Surface(
            color = colors.chrome,
            contentColor = colors.onChrome,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 4.dp,
            modifier = Modifier.padding(start = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(
                    Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = colors.accent,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${(brightnessPosition(brightness ?: 0f) * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
