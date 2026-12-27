package com.example.frogreader.ui.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.frogreader.ui.motion.FrogMotion
import kotlinx.coroutines.delay

/** A tap pushes the icons and lets them spring back. A new tap takes over from wherever they are. */
internal class ReaderPush {
    private val amount = Animatable(0f, visibilityThreshold = .002f)
    val value: Float get() = amount.value

    suspend fun kick(way: Float) {
        amount.animateTo(way, FrogMotion.fade(.05f))
        amount.animateTo(0f, FrogMotion.pop(.002f))
    }
}

/** Half of a stepper's plate. Repetition belongs to the press, never to the value being recomposed. */
@Composable
internal fun ReaderStepperButton(
    colors: ReaderColors,
    enabled: Boolean,
    description: String,
    shape: Shape,
    onStep: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val currentStep by rememberUpdatedState(onStep)
    val haptics = LocalHapticFeedback.current
    var repeating by remember { mutableStateOf(false) }
    val platformConfiguration = LocalViewConfiguration.current
    val quickHoldConfiguration = remember(platformConfiguration) {
        object : ViewConfiguration by platformConfiguration {
            override val longPressTimeoutMillis: Long = 200L
        }
    }

    LaunchedEffect(pressed, enabled, repeating) {
        if (!pressed || !enabled) {
            repeating = false
        } else if (repeating) {
            repeatReaderStepper { currentStep() }
        }
    }

    fun singleStep() {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        currentStep()
    }

    val fill by animateColorAsState(if (pressed && enabled) colors.chip else colors.chip.copy(alpha = 0f), FrogMotion.fade(), label = "stepper")
    // Keep Foundation's scroll cancellation, accessibility click and release
    // suppression, with a shorter hold threshold scoped to this button only.
    CompositionLocalProvider(LocalViewConfiguration provides quickHoldConfiguration) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .heightIn(min = 40.dp)
                .clip(shape)
                .background(fill)
                .semantics { contentDescription = description }
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    hapticFeedbackEnabled = false,
                    // Foundation cancels a held press when scrolling takes over,
                    // and suppresses the normal release click after a long press.
                    onLongClick = {
                        singleStep()
                        repeating = true
                    },
                    onClick = ::singleStep,
                )
                .graphicsLayer { alpha = if (enabled) 1f else 0.38f },
        ) { content() }
    }
}

/** Called after the short hold threshold and its first step. Cancellation stops immediately. */
internal suspend fun repeatReaderStepper(onStep: () -> Unit) {
    var repeats = 0
    while (true) {
        delay(if (repeats < 5) 100L else 60L)
        onStep()
        repeats++
    }
}
