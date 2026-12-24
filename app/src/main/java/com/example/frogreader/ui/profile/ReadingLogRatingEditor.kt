package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.theme.LocalFrogColors
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Five actual buttons. Tap again for a half star, or drag across the stars. */
@Composable
internal fun ReadingLogRatingEditor(
    rating: Int?,
    change: (Int?) -> Unit,
    enabled: Boolean = true,
    editable: Boolean = true,
    compact: Boolean = false,
    /** The editor's own look: the verdict in words and a hint about half stars. */
    detailed: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val starGold = LocalFrogColors.current.completionInk
    val label = stringResource(R.string.reading_log_rating)
    val haptic = LocalFrogHaptics.current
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
                style = if (detailed) MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold)
                    else MaterialTheme.typography.labelMedium,
                color = if (detailed) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val shownRating = rememberLast(displayedRating)
            Popping(displayedRating != null) {
                if (shownRating != null && detailed) Swapping(shownRating, alignment = Alignment.CenterEnd) {
                    Text("${ratingText(it)}/5 · ${stringResource(verdictLabel(readingLogRatingVerdict(it)))}", fontSize = 13.5.sp, lineHeight = 18.sp,
                        letterSpacing = 0.sp, fontWeight = FontWeight.Bold, color = starGold, maxLines = 1)
                } else if (shownRating != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${ratingText(shownRating)} / 5",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Swapping(shownRating, alignment = Alignment.CenterEnd, key = ::readingLogRatingVerdict) { ReadingLogVerdictBadge(it) }
                }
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
                val lit = (displayedRating ?: 0) >= full - 1
                val tint by animateColorAsState(if (lit) starGold else colors.onSurfaceVariant, FrogMotion.fade(), label = "star")
                val landing = rememberLanding(icon, from = if (lit) .7f else 1f)
                val look = Modifier.size(if (detailed) 30.dp else if (compact) 32.dp else 42.dp).graphicsLayer { scaleX = landing(); scaleY = scaleX }
                if (editable) {
                    val next = if (rating == full) half else full
                    val tapLabel = stringResource(R.string.reading_log_set_rating, ratingText(next))
                    val halfLabel = stringResource(R.string.reading_log_set_rating, ratingText(half))
                    IconButton(
                        onClick = { if (next != rating) haptic.tick(); change(next) },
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
                        Icon(icon, null, look, tint = tint)
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Icon(icon, null, look, tint = tint)
                    }
                }
            }
        }
        if (detailed) Text(stringResource(R.string.reading_log_half_star_hint), Modifier.align(Alignment.CenterHorizontally),
            fontSize = 12.5.sp, lineHeight = 17.sp, letterSpacing = 0.sp, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

internal data class StarRatingDrag(val displayedRating: Int?, val modifier: Modifier)

@Composable
internal fun starRatingDrag(rating: Int?, enabled: Boolean, rtl: Boolean, onChange: (Int?) -> Unit): StarRatingDrag {
    var preview by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf<Int?>(null) }
    val haptic = LocalFrogHaptics.current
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
                haptic.detent()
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
