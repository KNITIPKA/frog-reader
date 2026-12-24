package com.example.frogreader.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** One icon, label or spinner giving way to another in the same place. [clip] when it is taller than what follows can hide. */
@Composable
internal fun <T> Swap(
    state: T,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    clip: Boolean = false,
    contentKey: (T) -> Any? = { it },
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = state,
        modifier = modifier,
        transitionSpec = { FrogMotion.swap() using SizeTransform(clip) { _, _ -> FrogMotion.moveSize } },
        contentAlignment = alignment,
        contentKey = contentKey,
        label = "swap",
    ) { content(it) }
}

/** Something that comes and goes under the part above it. It brings its own [gap], so nothing jumps by the spacing. */
@Composable
internal fun ColumnScope.Unfolding(visible: Boolean, gap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(visible, enter = FrogMotion.unfold(), exit = FrogMotion.fold()) {
        Column(Modifier.padding(top = gap), content = content)
    }
}

/** The last thing there was, so it can leave with its content instead of an empty place. */
@Composable
internal fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T?
}

/** Half a turn for the arrow of an open section. */
@Composable
internal fun Modifier.turnedWhen(open: Boolean): Modifier {
    val turn = animateFloatAsState(if (open) 180f else 0f, FrogMotion.quick(.2f), label = "chevron")
    return graphicsLayer { rotationZ = turn.value }
}

/** A rounded progress bar that travels to a new value. The first value is simply there. */
@Composable
internal fun Modifier.progressFill(fraction: Float, color: Color, track: Color, least: Float = 0f): Modifier {
    val filled = animateFloatAsState(fraction.coerceIn(0f, 1f), FrogMotion.fill(.001f), label = "progressFill")
    return drawBehind {
        val corner = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = corner)
        val amount = filled.value
        if (amount > 0f) {
            val width = (size.width * amount.coerceAtLeast(least)).coerceAtLeast(size.height).coerceAtMost(size.width)
            val start = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRoundRect(color, Offset(start, 0f), Size(width, size.height), corner)
        }
    }
}
