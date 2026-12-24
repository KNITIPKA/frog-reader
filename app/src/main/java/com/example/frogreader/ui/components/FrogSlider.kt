package com.example.frogreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface

/** The app's slider: a solid bar with a round knob. It sits on a card, whose color rings the knob. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FrogSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: String,
    spoken: String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
    ink: Color = MaterialTheme.colorScheme.primary,
) {
    val colors = MaterialTheme.colorScheme
    val state = remember(range, steps) { SliderState(steps = steps, trackRange = range) }
    state.value = value
    val share = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Slider(
        state = state, enabled = enabled, onValueChange = onChange,
        // The knob's card ring hangs outside, so the bar starts and ends with the text above it.
        modifier = modifier.layout { measurable, limits ->
            val ring = 3.dp.roundToPx()
            val placed = measurable.measure(limits.offset(horizontal = ring * 2))
            layout(placed.width - ring * 2, placed.height) { placed.place(-ring, 0) }
        }.fillMaxWidth().height(44.dp).semantics { contentDescription = label; stateDescription = spoken },
        thumb = {
            Box(Modifier.size(26.dp).background(colors.cardSurface, CircleShape), Alignment.Center) {
                Box(Modifier.size(20.dp).background(ink, CircleShape))
            }
        },
        track = {
            Box(Modifier.fillMaxWidth().height(7.dp).drawBehind {
                val round = CornerRadius(size.height / 2)
                // Material keeps half a knob free at both ends; the bar runs under it.
                val end = 10.dp.toPx()
                drawRoundRect(colors.cardInsetSurface, Offset(-end, 0f), Size(size.width + end * 2, size.height), round)
                val width = end + size.width * share
                drawRoundRect(ink, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width + end - width else -end, 0f),
                    Size(width, size.height), round)
            })
        },
    )
}
