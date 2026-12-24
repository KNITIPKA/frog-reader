package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.frogreader.R
import com.example.frogreader.data.model.ProfileSearchCategory
import com.example.frogreader.ui.components.FrogButton
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.ProfileSearchColors
import kotlinx.coroutines.launch

private class Landing(val category: ProfileSearchCategory, val offset: Animatable<Float, AnimationVector1D>)

/** Order and visibility of the search categories. */
@Composable
internal fun CategoryOrderCard(
    categoryOrder: List<ProfileSearchCategory>,
    hiddenCategories: Set<ProfileSearchCategory>,
    searchColors: ProfileSearchColors,
    onToggleVisibility: (ProfileSearchCategory) -> Unit,
    onMoveCategory: (Int, Int) -> Unit,
    onDone: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalFrogHaptics.current
    val currentOrder by rememberUpdatedState(categoryOrder)
    val currentOnMove by rememberUpdatedState(onMoveCategory)

    val scope = rememberCoroutineScope()
    var draggedCategory by remember { mutableStateOf<ProfileSearchCategory?>(null) }
    var landing by remember { mutableStateOf<Landing?>(null) }
    var dragAccumulatedY by remember { mutableFloatStateOf(0f) }
    var rowStepPx by remember { mutableFloatStateOf(132f) }

    fun letGo(category: ProfileSearchCategory) {
        val going = Landing(category, Animatable(dragAccumulatedY))
        landing = going
        draggedCategory = null
        dragAccumulatedY = 0f
        scope.launch {
            going.offset.animateTo(0f, FrogMotion.move(.5f))
            if (landing === going) landing = null
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = searchColors.categoryOrderContainer,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.profile_search_category_order_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.profile_search_category_order_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                categoryOrder.forEachIndexed { index, category ->
                    key(category) {
                        val isVisible = category !in hiddenCategories
                        val isDragged = draggedCategory == category
                        // A row that gets another place is first drawn where it was, then slides over.
                        val slot = animateFloatAsState(index.toFloat(), if (isDragged) snap() else FrogMotion.move(.002f), label = "category slot")
                        val lift = animateFloatAsState(if (isDragged) 1f else 0f, FrogMotion.quick(.004f), label = "category lift")
                        val ownLanding = landing?.takeIf { it.category == category }
                        val ink by animateColorAsState(if (isVisible) scheme.onSurface else scheme.onSurfaceVariant, FrogMotion.fade(), label = "category ink")
                        val label = categoryDisplayName(category)
                        val moveUpLabel = stringResource(R.string.profile_search_move_up, label)
                        val moveDownLabel = stringResource(R.string.profile_search_move_down, label)

                        val accessibilityMoves = buildList {
                            if (index > 0) {
                                add(
                                    CustomAccessibilityAction(moveUpLabel) {
                                        onMoveCategory(index, index - 1)
                                        true
                                    },
                                )
                            }
                            if (index < categoryOrder.lastIndex) {
                                add(
                                    CustomAccessibilityAction(moveDownLabel) {
                                        onMoveCategory(index, index + 1)
                                        true
                                    },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragged) 2f else if (ownLanding != null) 1f else 0f)
                                .onSizeChanged { size ->
                                    if (size.height > 0) rowStepPx = size.height.toFloat()
                                }
                                .graphicsLayer {
                                    translationY = when {
                                        isDragged -> dragAccumulatedY
                                        ownLanding != null -> ownLanding.offset.value
                                        else -> (slot.value - index) * (rowStepPx + 8.dp.toPx())
                                    }
                                    val scale = 1f + .02f * lift.value
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .semantics {
                                    if (accessibilityMoves.isNotEmpty()) {
                                        customActions = accessibilityMoves
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = categoryHeaderIcon(category),
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )

                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )

                            IconButton(
                                onClick = {
                                    haptics.toggle(!isVisible)
                                    onToggleVisibility(category)
                                },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Swapping(isVisible) { visible ->
                                    Icon(
                                        imageVector = if (visible) frogIcon(R.drawable.ic_fr_eye) else frogIcon(R.drawable.ic_fr_eye_off),
                                        contentDescription = stringResource(
                                            if (visible) R.string.profile_search_hide_category else R.string.profile_search_show_category,
                                            label,
                                        ),
                                        tint = if (visible) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(searchColors.dragHandleContainer)
                                    .pointerInput(category) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                // Caught on its way home, the row goes on from where it is.
                                                dragAccumulatedY = landing?.takeIf { it.category == category }?.offset?.value ?: 0f
                                                landing = null
                                                draggedCategory = category
                                                haptics.lift()
                                            },
                                            onDragEnd = { letGo(category); haptics.drop() },
                                            onDragCancel = { letGo(category) },
                                            onVerticalDrag = { change, dragAmount ->
                                                change.consume()
                                                dragAccumulatedY += dragAmount
                                                val step = (rowStepPx + 8.dp.toPx()).coerceAtLeast(48f)
                                                var idx = currentOrder.indexOf(category)
                                                while (idx > 0 && dragAccumulatedY < -step * 0.55f) {
                                                    currentOnMove(idx, idx - 1)
                                                    dragAccumulatedY += step
                                                    idx--
                                                    haptics.detent()
                                                }
                                                while (idx >= 0 && idx < currentOrder.lastIndex && dragAccumulatedY > step * 0.55f) {
                                                    currentOnMove(idx, idx + 1)
                                                    dragAccumulatedY -= step
                                                    idx++
                                                    haptics.detent()
                                                }
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = frogIcon(R.drawable.ic_fr_grip_vertical),
                                    contentDescription = stringResource(R.string.profile_search_drag_category, label),
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            val press = remember { MutableInteractionSource() }
            FrogButton(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(press)
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(R.string.profile_search_category_done),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
