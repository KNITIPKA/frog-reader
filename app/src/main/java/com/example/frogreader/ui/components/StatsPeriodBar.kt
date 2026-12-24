package com.example.frogreader.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import kotlin.math.abs

@Composable
internal fun frogIcon(@DrawableRes asset: Int): ImageVector = ImageVector.vectorResource(asset)

@Composable
internal fun StatsPeriodBar(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    previousDescription: String,
    nextDescription: String,
    modifier: Modifier = Modifier,
    canPrevious: Boolean = true,
    canNext: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val place = animateFloatAsState(selected.toFloat(), FrogMotion.quick(.002f), label = "statsPeriod")
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 50.dp)
                .background(colors.cardInsetSurface, CircleShape)
                .padding(3.dp)
                // One pill slides between the periods instead of one fading out as another fades in.
                .drawBehind {
                    val gap = 1.dp.toPx()
                    val width = (size.width - gap * (labels.size - 1)) / labels.size
                    val at = place.value * (width + gap)
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - at - width else at
                    drawRoundRect(colors.primary, Offset(x, 0f), Size(width, size.height), CornerRadius(size.height / 2))
                }
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(CircleShape)
                        .selectable(active, role = Role.Tab) {
                            if (!active) onSelect(index)
                        }
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        label,
                        color = { lerp(colors.onPrimary, colors.onSurface, abs(place.value - index).coerceAtMost(1f)) },
                        style = LocalTextStyle.current.copy(fontSize = 14.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatsStepButton(
                icon = frogIcon(R.drawable.ic_fr_chevron_left),
                contentDescription = previousDescription,
                enabled = canPrevious,
                shape = RoundedCornerShape(topStart = 25.dp, bottomStart = 25.dp, topEnd = 7.dp, bottomEnd = 7.dp),
                onClick = onPrevious,
            )
            StatsStepButton(
                icon = frogIcon(R.drawable.ic_fr_chevron_right),
                contentDescription = nextDescription,
                enabled = canNext,
                shape = RoundedCornerShape(topStart = 7.dp, bottomStart = 7.dp, topEnd = 25.dp, bottomEnd = 25.dp),
                onClick = onNext,
            )
        }
    }
}

@Composable
private fun StatsStepButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val bg = if (enabled) colors.highlightSurface else colors.cardInsetSurface
    val tint = if (enabled) colors.onHighlightSurface else colors.onSurfaceVariant
    val touch = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(touch)
            .width(54.dp)
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(bg)
            .clickable(touch, ripple(), enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, Modifier.size(21.dp), tint = tint)
    }
}
