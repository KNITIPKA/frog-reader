package com.example.frogreader.ui.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.SegmentContentRow
import com.example.frogreader.ui.components.segmentSlots
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.floatingSurface

@Composable
internal fun ReadingLogFilterBar(
    entries: List<ReadingLogEntry>,
    pagerState: PagerState,
    enabled: Boolean,
    onFilter: (ReadingLogFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val density = LocalDensity.current
    val largeText = density.fontScale > 1.25f
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tabGap = 4.dp
    val tabShape = RoundedCornerShape(14.dp)
    val tabHeight = with(density) { maxOf(46.dp, 16.sp.toDp() + 13.sp.toDp() + 10.dp) }
    val tabHeightPx = with(density) { tabHeight.roundToPx() }
    val gapPx = with(density) { tabGap.roundToPx() }
    val radius = with(density) { CornerRadius(14.dp.toPx()) }
    val filters = ReadingLogFilter.entries
    val counts = remember(entries) {
        var reading = 0
        var finished = 0
        var abandoned = 0
        entries.forEach { entry ->
            when (entry.status) {
                ReadingLogStatus.IN_PROGRESS -> reading++
                ReadingLogStatus.FINISHED -> finished++
                ReadingLogStatus.ABANDONED -> abandoned++
            }
        }
        mapOf(
            ReadingLogFilter.ALL to entries.size,
            ReadingLogFilter.READING to reading,
            ReadingLogFilter.FINISHED to finished,
            ReadingLogFilter.ABANDONED to abandoned,
        )
    }
    val labels = filters.map { stringResource(readingLogFilterLabel(it)) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = logColors.filterTrack,
        border = BorderStroke(1.dp, logColors.filterBorder),
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(4.dp)
                .selectableGroup(),
        ) {
            val columns = if (maxWidth < 340.dp && largeText) 2 else filters.size
            val weights = remember(columns) { List(columns) { 1f } }
            val width = constraints.maxWidth
            val bounds = remember(width, weights, gapPx, rtl, tabHeightPx) {
                val slots = segmentSlots(width, weights, gapPx, rtl).associateBy { it.index }
                filters.indices.map { index ->
                    val slot = slots[index % columns]
                    val top = (index / columns * (tabHeightPx + gapPx)).toFloat()
                    Rect(slot?.left ?: 0f, top, slot?.right ?: 0f, top + tabHeightPx)
                }
            }
            fun indicator(): RoundRect {
                // The page index changes halfway through a swipe, but the combined position is continuous.
                val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                    .coerceIn(0f, filters.lastIndex.toFloat())
                val index = position.toInt()
                val next = (index + 1).coerceAtMost(filters.lastIndex)
                return RoundRect(lerp(bounds[index], bounds[next], position - index), radius)
            }

            ReadingLogFilterGrid(weights, tabGap, gapPx, rtl, Modifier.fillMaxWidth().drawWithCache {
                val path = Path()
                onDrawWithContent {
                    path.rewind()
                    path.addRoundRect(indicator())
                    drawPath(path, colors.primary)
                    clipPath(path, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
                }
            }) { index ->
                val label = labels[index]
                val count = counts.getValue(filters[index])
                ReadingLogFilterLabel(label, count, colors.onSurface, colors.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().height(tabHeight).clip(tabShape)
                        .selectable(
                            selected = pagerState.settledPage == index,
                            enabled = enabled,
                            role = Role.Tab,
                            onClick = { onFilter(filters[index]) },
                        )
                        .semantics { contentDescription = "$label, $count" },
                )
            }

            // Clip the selected text to the same shape as the moving fill so foreground and background
            // stay paired throughout the transition, including in the high-contrast Beige theme.
            ReadingLogFilterGrid(weights, tabGap, gapPx, rtl,
                Modifier.matchParentSize().clearAndSetSemantics {}.drawWithCache {
                    val path = Path()
                    onDrawWithContent {
                        path.rewind()
                        path.addRoundRect(indicator())
                        clipPath(path) { this@onDrawWithContent.drawContent() }
                    }
                },
            ) { index ->
                ReadingLogFilterLabel(labels[index], counts.getValue(filters[index]), colors.onPrimary, colors.onPrimary,
                    modifier = Modifier.fillMaxWidth().height(tabHeight))
            }
        }
    }
}

@Composable
private fun ReadingLogFilterGrid(
    weights: List<Float>,
    rowGap: Dp,
    columnGapPx: Int,
    rtl: Boolean,
    modifier: Modifier,
    content: @Composable (Int) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(rowGap)) {
        val columns = weights.size
        repeat(ReadingLogFilter.entries.size / columns) { row ->
            SegmentContentRow(weights, columnGapPx, rtl, Modifier.fillMaxWidth()) { column ->
                content(row * columns + column)
            }
        }
    }
}

@Composable
private fun ReadingLogFilterLabel(
    label: String,
    count: Int,
    countColor: Color,
    labelColor: Color,
    modifier: Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = count.toString(),
            modifier = Modifier.clearAndSetSemantics {},
            fontSize = 14.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = countColor,
            maxLines = 1,
        )
        Text(
            text = label,
            modifier = Modifier.clearAndSetSemantics {},
            fontSize = 10.5.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ReadingLogSortTrigger(
    sort: ReadingLogSort,
    expanded: Boolean,
    enabled: Boolean,
    visuallyEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(180),
        label = "SortTriggerChevron",
    )
    val sortTitle = stringResource(R.string.reading_log_sort)
    val currentSortName = stringResource(sortLabel(sort))
    val contentTint = if (visuallyEnabled || enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)
    val secondaryTint = if (visuallyEnabled || enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = 0.38f)
    val accentTint = if (visuallyEnabled || enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "$sortTitle: $currentSortName"
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.height(36.dp),
            shape = CircleShape,
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f)),
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = accentTint,
                )
                Text(
                    text = stringResource(sortShortLabel(sort)),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentTint,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                    tint = secondaryTint,
                )
            }
        }
    }
}

@Composable
internal fun ReadingLogSortDropdown(
    expanded: Boolean,
    sort: ReadingLogSort,
    canReorder: Boolean,
    onDismiss: () -> Unit,
    onSelect: (ReadingLogSort) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = colors.floatingSurface,
        tonalElevation = 0.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box(Modifier.widthIn(min = 236.dp, max = 280.dp)) {
            ReadingLogSortOptions(sort = sort, canReorder = canReorder, select = onSelect)
        }
    }
}

internal fun readingLogFilterLabel(filter: ReadingLogFilter): Int = when (filter) {
    ReadingLogFilter.ALL -> R.string.reading_log_filter_all
    ReadingLogFilter.READING -> R.string.reading_log_filter_reading
    ReadingLogFilter.FINISHED -> R.string.reading_log_finished
    ReadingLogFilter.ABANDONED -> R.string.reading_log_abandoned
}

internal fun sortShortLabel(sort: ReadingLogSort): Int = when (sort) {
    ReadingLogSort.FINISHED_NEWEST -> R.string.reading_log_sort_short_finished_newest
    ReadingLogSort.FINISHED_OLDEST -> R.string.reading_log_sort_short_finished_oldest
    ReadingLogSort.STARTED_NEWEST -> R.string.reading_log_sort_short_started_newest
    ReadingLogSort.STARTED_OLDEST -> R.string.reading_log_sort_short_started_oldest
    ReadingLogSort.MANUAL -> R.string.reading_log_sort_short_manual
}

@Composable
internal fun ReadingLogSortOptions(sort: ReadingLogSort, canReorder: Boolean, select: (ReadingLogSort) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.reading_log_sort).uppercase(),
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = colors.primary,
        )
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            ReadingLogSort.entries.forEach { option ->
                val selected = sort == option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) colors.primaryContainer else Color.Transparent)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { select(option) },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(sortLabel(option)),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onPrimaryContainer,
                        )
                    }
                }
            }
        }
        val hintRes = when {
            canReorder && sort == ReadingLogSort.MANUAL -> R.string.reading_log_manual_hint
            canReorder -> R.string.reading_log_partial_order_hint
            sort != ReadingLogSort.MANUAL -> R.string.reading_log_dates_hint
            else -> null
        }
        hintRes?.let {
            HorizontalDivider(
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp, start = 6.dp, end = 6.dp),
                color = colors.outlineVariant.copy(alpha = 0.7f),
            )
            Text(
                text = stringResource(it),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
