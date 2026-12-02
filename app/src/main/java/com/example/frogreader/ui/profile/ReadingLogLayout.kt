package com.example.frogreader.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ImportContacts
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.frogreader.R
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.FrogSegmentedControl
import com.example.frogreader.ui.theme.LocalFrogColors

/** Shared geometry for the reading's view, add and edit cards. */
@Composable
internal fun ReadingLogSection(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, logColors.cardBorder),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun ReadingLogFieldPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 260.dp || largeText) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            first(Modifier.weight(1f))
            second(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun ReadingLogDetailControl(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    placeholder: Boolean = false,
    onClear: (() -> Unit)? = null,
    click: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(start = 12.dp, top = 8.dp, end = if (onClear != null) 6.dp else 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (placeholder) colors.onSurfaceVariant else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onClear != null) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.reading_log_clear_date),
                            onClick = onClear,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.reading_log_clear_date),
                        modifier = Modifier.size(16.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            icon?.let { Icon(it, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant) }
        }
    }
    if (click != null) {
        Surface(
            onClick = click,
            enabled = enabled,
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = logColors.noteContainer,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, logColors.noteBorder),
            tonalElevation = 0.dp,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = logColors.noteContainer,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, logColors.noteBorder),
            tonalElevation = 0.dp,
            content = content,
        )
    }
}

@Composable
internal fun ReadingLogSegmentedTrack(
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = logColors.filterTrack,
        border = BorderStroke(1.dp, logColors.filterBorder),
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            content = content,
        )
    }
}

@Composable
internal fun ReadingLogStatusSegmented(
    status: ReadingLogStatus,
    enabled: Boolean,
    onSelect: (ReadingLogStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = ReadingLogStatus.entries
    ReadingLogEditorSegmented(
        labels = options.map { stringResource(statusLabel(it)) },
        selectedIndex = status.ordinal,
        enabled = enabled,
        onSelect = { onSelect(options[it]) },
        stackBelow = 310.dp,
        largeText = LocalDensity.current.fontScale > 1.25f,
        modifier = modifier,
    )
}

@Composable
internal fun ReadingLogSourceSegmented(
    source: ReadingLogSource,
    enabled: Boolean,
    onSelect: (ReadingLogSource) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(ReadingLogSource.PAPER, ReadingLogSource.EXTERNAL)
    ReadingLogEditorSegmented(
        labels = options.map { stringResource(sourceLabel(it)) },
        selectedIndex = options.indexOf(source),
        enabled = enabled,
        onSelect = { onSelect(options[it]) },
        stackBelow = 260.dp,
        largeText = LocalDensity.current.fontScale > 1.35f,
        modifier = modifier,
        icons = listOf(Icons.Rounded.AutoStories, Icons.Rounded.ImportContacts),
    )
}

@Composable
private fun ReadingLogEditorSegmented(
    labels: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    stackBelow: Dp,
    largeText: Boolean,
    modifier: Modifier,
    icons: List<ImageVector> = emptyList(),
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    ReadingLogSegmentedTrack(modifier) {
        FrogSegmentedControl(
            count = labels.size,
            selectedIndex = selectedIndex,
            onSelect = { index ->
                if (index != selectedIndex) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(index)
                }
            },
            containerColor = Color.Transparent,
            indicatorColor = colors.primary,
            contentColor = colors.onSurfaceVariant,
            selectedContentColor = colors.onPrimary,
            enabled = enabled,
            gap = 4.dp,
            padding = 0.dp,
            containerRadius = 10.dp,
            indicatorRadius = 10.dp,
            minItemHeight = 42.dp,
            vertical = maxWidth < stackBelow && largeText,
            dragSelectionEnabled = false,
        ) { index, _, contentColor ->
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                icons.getOrNull(index)?.let {
                    Icon(it, contentDescription = null, Modifier.size(16.dp), tint = contentColor)
                }
                Text(
                    text = labels[index],
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
