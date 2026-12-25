package com.example.frogreader.ui.motion

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal data class KeyboardFrame(val bottom: Int, val source: Int, val target: Int)

/**
 * The way up of a panel that opens for typing. The panel is laid out on top of the keyboard from the first frame and drawn
 * lower by [below], which shrinks exactly as the keyboard rises: both start under the screen and stop together.
 */
@Stable
internal class KeyboardSheetEntrance(typing: Boolean = true) {
    var visible by mutableStateOf(!typing)
        private set
    var finished by mutableStateOf(!typing)
        private set
    /** How far the panel still is from its place: 1 is below the screen. */
    var below by mutableFloatStateOf(0f)
        private set
    private var openingTarget: Int? = null
    /** Known once the panel has its window; tells whether a keyboard was there to leave with. */
    internal var sendKeyboardAway: () -> Boolean = { false }
    internal var layoutGap: Float = 0f
    /** The keyboard of the panel's own window. */
    internal var ime by mutableStateOf(WindowInsets(0))
    /**
     * The keyboard height the panel stays laid out for while it leaves. Material drops its slide halfway when the
     * room under the panel changes, so the layout holds still and the drawing follows the keyboard: see [fallen].
     */
    internal var frozen by mutableStateOf<Int?>(null)
    internal fun fallen(density: Density): Int = frozen?.let { (it - ime.getBottom(density)).coerceAtLeast(0) } ?: 0
    internal val layoutInsets = object : WindowInsets {
        override fun getLeft(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getTop(density: Density) = 0
        override fun getRight(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getBottom(density: Density) = frozen ?: ime.getBottom(density)
    }
    /** A finger is on the panel. */
    internal var held by mutableStateOf(false)

    /** Still where it was put, not pulled down by a finger. */
    internal val settled get() = layoutGap <= 1f

    /** The way down: the keyboard leaves under the panel, which stays on it and sinks faster. */
    internal suspend fun sink() = coroutineScope {
        sendKeyboardAway()
        reveal(below)
        val sinking = launch { animate(below, 1f, animationSpec = FrogMotion.move(.001f)) { value, _ -> rise(value) } }
        // The last pixels of the spring cannot be seen, and the next page should not wait for them.
        snapshotFlow { below }.first { it > .985f }
        sinking.cancel()
        rise(1f)
    }

    fun followIme(frame: KeyboardFrame): Boolean {
        if (finished) return true
        val distance = frame.target - frame.source
        if (distance <= 0) {
            // onEnd may reset source/target before the collector sees the last frame.
            if (openingTarget?.let { frame.bottom >= it } == true) {
                reveal()
            }
            return finished
        }
        openingTarget = frame.target
        if (frame.bottom > frame.source) {
            val left = (frame.target - frame.bottom).toFloat() / distance
            // Only ever upwards: a restart or a keyboard that changes its mind must not send the panel back.
            below = if (visible) minOf(below, left) else left
            visible = true
        }
        if (frame.bottom >= frame.target) reveal()
        return finished
    }

    fun reveal(from: Float = 0f) {
        below = from
        visible = true
        finished = true
    }

    internal fun revealFromBelow() {
        below = 1f
        visible = true
        finished = true
    }

    internal fun rise(value: Float) {
        below = value.coerceIn(0f, 1f)
    }
}

/** Must run in the modal's content, where WindowInsets refer to the window owning the input. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FollowKeyboard(
    entrance: KeyboardSheetEntrance, closing: Boolean,
) {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    LaunchedEffect(entrance, closing) {
        // Stop listening once dismissal starts, so a late IME frame cannot reveal it again.
        if (closing) {
            return@LaunchedEffect
        }
        val frames = snapshotFlow {
            KeyboardFrame(ime.getBottom(density), source.getBottom(density), target.getBottom(density))
        }
        // Wait for the opening signal, not its completion. The short timeout covers a floating
        // or hardware keyboard or rejected show request without staying invisible for half a second.
        val start = withTimeoutOrNull(220) {
            frames.first { it.target > it.source || it.bottom > 0 }
        }
        if (start != null && start.target > start.source) {
            if (entrance.followIme(start)) return@LaunchedEffect
            withTimeoutOrNull(1500) {
                frames.first { frame ->
                    entrance.followIme(frame) || frame.target <= frame.source
                }
            }
            entrance.reveal()
        } else if (start != null && start.bottom > 0) {
            // Already-open docked IME: reveal at full opacity without a second animation.
            entrance.reveal()
        } else {
            // Floating keyboard, hardware keyboard, or canceled show: it comes up by itself.
            entrance.revealFromBelow()
            try {
                animate(1f, 0f, animationSpec = FrogMotion.move(.001f)) { value, _ ->
                    entrance.rise(value)
                }
            } finally {
                entrance.rise(0f)
            }
        }
    }
}

/**
 * Keeps a drawn panel on the keyboard. The panel's own box ends where the keyboard begins, so its floor moves with every frame of the
 * keyboard. A panel sliding away more slowly than the keyboard is drawn on that floor instead of hanging above it.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun Modifier.standOnKeyboard(state: SheetState, entrance: KeyboardSheetEntrance): Modifier {
    val floor = intArrayOf(0)
    return windowInsetsPadding(entrance.layoutInsets).layout { measurable, constraints ->
        floor[0] = constraints.maxHeight
        val placed = measurable.measure(constraints)
        layout(placed.width, placed.height) { placed.place(0, 0) }
    }.pointerInput(entrance) {
        awaitPointerEventScope {
            while (true) entrance.held = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
        }
    }.drawWithContent {
        if (!entrance.visible) return@drawWithContent
        val top = runCatching { state.requireOffset() }.getOrDefault(0f)
        entrance.layoutGap = top + size.height - floor[0]
        translate(top = sheetShift(top, size.height, floor[0].toFloat(), entrance.below, entrance.fallen(this).toFloat())) { this@drawWithContent.drawContent() }
    }
}

/**
 * How much lower than its layout a panel of [height] at [top] is drawn, so that it never hangs above [floor].
 * [fallen] is how far the keyboard has already left the place the panel is laid out for.
 */
internal fun sheetShift(top: Float, height: Float, floor: Float, below: Float, fallen: Float = 0f): Float =
    (floor - (top + height)).coerceAtLeast(0f) + height * below + fallen

/** The keyboard leaves together with the panel, and returns when the panel is caught on its way out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KeyboardLeavesWith(state: SheetState, entrance: KeyboardSheetEntrance) {
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    SideEffect {
        entrance.ime = ime
        entrance.sendKeyboardAway = { (ime.getBottom(density) > 0).also { if (it) keyboard?.hide() } }
    }
    LaunchedEffect(state, keyboard) {
        // Not isAnimationRunning: a panel thrown down by a finger is on its way out without it.
        snapshotFlow {
            val open = state.currentValue == SheetValue.Expanded && !entrance.held
            (open && state.targetValue == SheetValue.Hidden) to (open && state.targetValue == SheetValue.Expanded && !state.isAnimationRunning)
        }.collect { (leaving, settled) ->
            val height = ime.getBottom(density)
            if (leaving && entrance.frozen == null && height > 0) {
                entrance.frozen = height
                entrance.sendKeyboardAway()
            } else if (settled && entrance.frozen != null) {
                keyboard?.show()
                // A keyboard that does not come back leaves the panel at the bottom of the screen.
                withTimeoutOrNull(700) { snapshotFlow { entrance.fallen(density) }.first { it == 0 } }
                entrance.frozen = null
            }
        }
    }
}
