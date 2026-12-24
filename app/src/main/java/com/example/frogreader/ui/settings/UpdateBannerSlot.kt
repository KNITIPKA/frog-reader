package com.example.frogreader.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.rememberLast
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** The update notice on top of Settings. It can be thrown up and away; the rows below take its place while it flies. */
@Composable
internal fun UpdateBannerSlot(banner: (@Composable () -> Unit)?, onDismiss: () -> Unit) {
    val shown = rememberLast(banner)
    val lifted = remember { Animatable(0f, visibilityThreshold = .5f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalFrogHaptics.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(banner != null) {
        if (banner != null) lifted.snapTo(0f)
    }
    AnimatedVisibility(
        visible = banner != null,
        enter = FrogMotion.unfold(),
        // Unclipped: a thrown banner leaves its own place.
        exit = shrinkVertically(FrogMotion.resize, clip = false) + fadeOut(FrogMotion.fadeAlpha),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = lifted.value
                    alpha = (1f + lifted.value / size.height.coerceAtLeast(120.dp.toPx())).coerceIn(0f, 1f)
                }
                .pointerInput(Unit) {
                    val farEnough = -28.dp.toPx()
                    val fastEnough = -450.dp.toPx()
                    val give = 8.dp.toPx()
                    val velocity = VelocityTracker()
                    var leaving = false
                    fun rest() {
                        scope.launch { lifted.animateTo(0f, FrogMotion.move(.5f)) }
                    }
                    detectVerticalDragGestures(
                        onDragStart = {
                            leaving = false
                            velocity.resetTracking()
                        },
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            velocity.addPosition(change.uptimeMillis, change.position)
                            val place = (lifted.value + amount).coerceAtMost(give)
                            if (place < farEnough != leaving) {
                                leaving = !leaving
                                haptics.threshold(leaving)
                            }
                            scope.launch(start = CoroutineStart.UNDISPATCHED) { lifted.snapTo(place) }
                        },
                        onDragEnd = {
                            val speed = velocity.calculateVelocity().y
                            if (leaving || speed < fastEnough) {
                                scope.launch { lifted.animateTo(-size.height * 1.3f, FrogMotion.move(.5f), speed.coerceAtMost(0f)) }
                                currentOnDismiss()
                            } else rest()
                        },
                        onDragCancel = ::rest,
                    )
                },
        ) {
            shown?.invoke()
            Spacer(Modifier.height(16.dp))
        }
    }
}
