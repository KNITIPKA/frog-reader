package com.example.frogreader.ui.profile

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.theme.LocalFrogColors
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Five actual buttons. Tap again for a half star, or drag across the stars. */
@Composable
internal fun ReadingLogRatingEditor(
    rating: Int?,
    change: (Int?) -> Unit,
    enabled: Boolean = true,
    editable: Boolean = true,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val starGold = LocalFrogColors.current.completionInk
    val label = stringResource(R.string.reading_log_rating)
    val currentChange by rememberUpdatedState(change)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val drag = starRatingDrag(rating, editable && enabled, rtl, change)
    val displayedRating = drag.displayedRating
    val state = if (displayedRating == null) stringResource(R.string.reading_log_unrated)
    else stringResource(R.string.reading_log_rating_value, ratingText(displayedRating))
    val clearLabel = stringResource(R.string.reading_log_clear_rating)
    val headerHeight = with(LocalDensity.current) {
        maxOf(if (compact) 24.dp else 40.dp, 13.sp.toDp() + 6.dp)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = headerHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (displayedRating != null) {
                Text(
                    text = "${ratingText(displayedRating)} / 5",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
                ReadingLogVerdictBadge(displayedRating)
            }
        }
        val ratingSemantics = if (!editable || !enabled) Modifier else Modifier.semantics {
            contentDescription = label
            stateDescription = state
            progressBarRangeInfo = ProgressBarRangeInfo((displayedRating ?: 2).toFloat(), 2f..10f, 7)
            setProgress { currentChange(it.roundToInt().coerceIn(2, 10)); true }
            if (rating != null) customActions = listOf(CustomAccessibilityAction(clearLabel) { currentChange(null); true })
        }
        Row(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = if (compact) 360.dp else 300.dp)
                .fillMaxWidth()
                .height(if (compact) 48.dp else 64.dp)
                .then(drag.modifier)
                .then(ratingSemantics)
                .then(if (editable) Modifier else Modifier.clearAndSetSemantics { contentDescription = state }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (star in 1..5) {
                val full = star * 2
                val half = (full - 1).coerceAtLeast(2)
                val icon = when {
                    (displayedRating ?: 0) >= full -> Icons.Rounded.Star
                    (displayedRating ?: 0) == full - 1 -> Icons.AutoMirrored.Rounded.StarHalf
                    else -> Icons.Rounded.StarOutline
                }
                val tint = if ((displayedRating ?: 0) >= full - 1) starGold else colors.onSurfaceVariant
                if (editable) {
                    val next = if (rating == full) half else full
                    val tapLabel = stringResource(R.string.reading_log_set_rating, ratingText(next))
                    val halfLabel = stringResource(R.string.reading_log_set_rating, ratingText(half))
                    IconButton(
                        onClick = { change(next) },
                        enabled = enabled,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                contentDescription = tapLabel
                                stateDescription = state
                                if (star > 1) {
                                    customActions = listOf(
                                        CustomAccessibilityAction(halfLabel) { currentChange(half); true },
                                    )
                                }
                            },
                    ) {
                        Icon(icon, null, Modifier.size(if (compact) 32.dp else 42.dp), tint = tint)
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(if (compact) 32.dp else 42.dp), tint = tint)
                    }
                }
            }
        }
    }
}

internal data class StarRatingDrag(val displayedRating: Int?, val modifier: Modifier)

@Composable
internal fun starRatingDrag(rating: Int?, enabled: Boolean, rtl: Boolean, onChange: (Int?) -> Unit): StarRatingDrag {
    var preview by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<Int?>(null) }
    val haptic = LocalHapticFeedback.current
    val currentRating by rememberUpdatedState(rating)
    val currentChange by rememberUpdatedState(onChange)
    LaunchedEffect(pending, rating) {
        val requested = pending ?: return@LaunchedEffect
        // Keep the committed preview while the owner persists it. A rejected update falls back to the saved value.
        if (requested != (rating ?: 0)) delay(600)
        pending = null
    }
    val modifier = if (!enabled) Modifier else Modifier.pointerInput(rtl) {
        fun previewAt(x: Float, dragAmount: Float) {
            val next = ratingForStarPosition(x, size.width.toFloat(), rtl)
            val towardStart = if (rtl) dragAmount > 0f else dragAmount < 0f
            if (next == 0 && !towardStart && preview != 0) return
            if (next != (preview ?: pending ?: currentRating ?: 0)) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            preview = next
        }
        try {
            detectHorizontalDragGestures(
                onDragCancel = { preview = null },
                onDragEnd = {
                    val requested = preview
                    preview = null
                    if (requested != null && requested != (pending ?: currentRating ?: 0)) {
                        pending = requested
                        currentChange(requested.takeIf { it > 0 })
                    }
                },
                onHorizontalDrag = { pointer, dragAmount ->
                    pointer.consume()
                    previewAt(pointer.position.x, dragAmount)
                },
            )
        } finally {
            preview = null
        }
    }
    return StarRatingDrag((preview ?: pending ?: rating)?.takeIf { it > 0 }, modifier)
}

internal fun ratingForStarPosition(x: Float, width: Float, rtl: Boolean = false): Int {
    if (width <= 0 || !x.isFinite() || !width.isFinite()) return 2
    val fromStart = if (rtl) width - x else x
    if (fromStart < width / 10f) return 0
    val fraction = (fromStart / width).coerceIn(0f, 1f)
    return ceil(fraction * 10).toInt().coerceIn(2, 10)
}
