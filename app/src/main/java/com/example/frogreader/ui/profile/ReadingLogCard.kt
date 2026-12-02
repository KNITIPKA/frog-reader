package com.example.frogreader.ui.profile

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.ReadingLogBadgeColors
import com.example.frogreader.ui.theme.floatingSurface
import java.io.File

private val COLLAPSE_WHITESPACE = Regex("\\s+")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingLogCard(
    entry: ReadingLogEntry,
    cover: File?,
    held: Boolean,
    enabled: Boolean,
    reorderable: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    open: () -> Unit,
    edit: () -> Unit,
    delete: () -> Unit,
    up: () -> Boolean,
    down: () -> Boolean,
    start: (Float) -> Unit,
    move: (Float) -> Unit,
    stop: (Boolean) -> Unit,
    offset: () -> Int,
    progressPercent: Int? = readingLogProgressPercent(entry),
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var menu by remember { mutableStateOf(false) }
    var cardTop by remember { mutableFloatStateOf(0f) }
    var handleTop by remember { mutableFloatStateOf(0f) }
    val currentStart by rememberUpdatedState(start)
    val currentMove by rememberUpdatedState(move)
    val currentStop by rememberUpdatedState(stop)
    val canDrag by rememberUpdatedState(enabled)
    val currentOffset by rememberUpdatedState(offset)
    val editLabel = stringResource(R.string.reading_log_edit)
    val deleteLabel = stringResource(R.string.reading_queue_remove)
    val moreLabel = stringResource(R.string.reading_queue_more)
    val upLabel = stringResource(R.string.reading_queue_move_up)
    val downLabel = stringResource(R.string.reading_queue_move_down)
    val dragLabel = stringResource(R.string.reading_queue_drag, entry.title)
    val haptic = LocalHapticFeedback.current
    val book = remember(entry.id, entry.title, entry.author, entry.createdAtMillis) {
        Book(entry.id, entry.title, entry.author, BookFormat.EPUB, addedAtMillis = entry.createdAtMillis)
    }
    val largeText = LocalDensity.current.fontScale > 1.25f
    val coverWidth = if (largeText) 52.dp else 60.dp
    val coverHeight = coverWidth * 1.5f

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerLowest,
        tonalElevation = 0.dp,
        border = if (held) BorderStroke(1.5.dp, colors.primary) else BorderStroke(1.dp, logColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { cardTop = it.positionInRoot().y }
            .semantics {
                customActions = buildList {
                    if (enabled) {
                        add(CustomAccessibilityAction(editLabel) { edit(); true })
                        add(CustomAccessibilityAction(deleteLabel) { delete(); true })
                        if (canMoveUp) add(CustomAccessibilityAction(upLabel, up))
                        if (canMoveDown) add(CustomAccessibilityAction(downLabel, down))
                    }
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(
                    enabled = enabled,
                    onClick = open,
                    onLongClickLabel = moreLabel,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu = true
                    },
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Box(
                    Modifier
                        .width(coverWidth)
                        .height(coverHeight)
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, colors.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .clearAndSetSemantics { },
                ) {
                    BookCover(book, cover, 9.sp, 5.dp)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = coverHeight),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = entry.title,
                                fontSize = 15.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (entry.author.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = entry.author,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp,
                                    color = colors.onSurfaceVariant,
                                    maxLines = if (largeText) 2 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (reorderable) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .onGloballyPositioned { handleTop = it.positionInRoot().y }
                                        .semantics { contentDescription = dragLabel }
                                        .pointerInput(entry.id) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    if (canDrag) currentStart(currentOffset() + handleTop - cardTop + it.y)
                                                },
                                                onDragEnd = { currentStop(false) },
                                                onDragCancel = { currentStop(true) },
                                                onDrag = { change, amount -> change.consume(); currentMove(amount.y) },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragIndicator,
                                        contentDescription = null,
                                        modifier = Modifier.size(19.dp),
                                        tint = if (held) colors.primary else colors.onSurfaceVariant,
                                    )
                                }
                            }
                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable(
                                            enabled = enabled,
                                            role = Role.Button,
                                            onClickLabel = stringResource(R.string.reading_queue_more),
                                            onClick = { menu = true },
                                        )
                                        .semantics {
                                            contentDescription = editLabel
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreHoriz,
                                        contentDescription = stringResource(R.string.reading_queue_more),
                                        modifier = Modifier.size(20.dp),
                                        tint = colors.onSurfaceVariant,
                                    )
                                }
                                DropdownMenu(
                                    expanded = menu,
                                    onDismissRequest = { menu = false },
                                    containerColor = colors.floatingSurface,
                                    tonalElevation = 0.dp,
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(editLabel) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                        onClick = { menu = false; edit() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.reading_queue_remove), color = colors.error) },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = colors.error) },
                                        onClick = { menu = false; delete() },
                                    )
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingLogCardDates(entry)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            ReadingLogStatusSplitPill(entry.status, progressPercent)
                            entry.ratingHalfStars?.let { rating ->
                                ReadingLogVerdictBadge(rating)
                            }
                        }
                    }
                }
            }

            if (entry.review.isNotBlank()) {
                ReadingLogReviewNote(entryId = entry.id, review = entry.review)
            }
        }
    }
}

@Composable
internal fun ReadingLogStatusSplitPill(
    status: ReadingLogStatus,
    progressPercent: Int?,
    modifier: Modifier = Modifier,
) {
    val logColors = LocalFrogColors.current.readingLog
    val pill = when (status) {
        ReadingLogStatus.IN_PROGRESS -> logColors.inProgress
        ReadingLogStatus.FINISHED -> logColors.finished
        ReadingLogStatus.ABANDONED -> logColors.abandoned
    }
    val statusText = stringResource(statusLabel(status))
    val progressDesc = progressPercent?.let { percent ->
        stringResource(
            if (status == ReadingLogStatus.IN_PROGRESS) R.string.reading_log_progress_read
            else R.string.reading_log_progress_stopped,
            percent,
        )
    }
    val accessibleText = if (progressDesc != null) "$statusText, $progressDesc" else statusText

    Surface(
        modifier = modifier.clearAndSetSemantics { contentDescription = accessibleText },
        shape = CircleShape,
        color = pill.trailingFill,
        border = BorderStroke(1.dp, pill.border),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(pill.leadingFill)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                when (status) {
                    ReadingLogStatus.FINISHED -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = pill.leadingInk,
                        )
                    }
                    ReadingLogStatus.IN_PROGRESS, ReadingLogStatus.ABANDONED -> {
                        if (progressPercent != null) {
                            Text(
                                text = stringResource(R.string.reading_log_progress_percent, progressPercent),
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Bold,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                color = pill.leadingInk,
                                maxLines = 1,
                            )
                        } else {
                            Icon(
                                imageVector = if (status == ReadingLogStatus.IN_PROGRESS) Icons.Rounded.AutoStories else Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = pill.leadingInk,
                            )
                        }
                    }
                }
            }
            Text(
                text = statusText,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                color = pill.trailingInk,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun ReadingLogVerdictBadge(
    ratingHalfStars: Int,
    modifier: Modifier = Modifier,
) {
    val logColors = LocalFrogColors.current.readingLog
    val verdict = readingLogRatingVerdict(ratingHalfStars)
    val badge: ReadingLogBadgeColors = when (verdict) {
        ReadingLogRatingVerdict.MASTERPIECE -> logColors.verdict5
        ReadingLogRatingVerdict.RECOMMENDED -> logColors.verdict4
        ReadingLogRatingVerdict.GOOD_READ -> logColors.verdict3
        ReadingLogRatingVerdict.MIXED -> logColors.verdict2
        ReadingLogRatingVerdict.NOT_FOR_ME -> logColors.verdict1
    }
    val verdictText = stringResource(verdictLabel(verdict))
    val ratingDesc = stringResource(R.string.reading_log_rating_value, ratingText(ratingHalfStars))

    Surface(
        modifier = modifier.clearAndSetSemantics { contentDescription = "$verdictText, $ratingDesc" },
        shape = CircleShape,
        color = badge.fill,
        border = BorderStroke(1.dp, badge.border),
        tonalElevation = 0.dp,
    ) {
        Text(
            text = verdictText,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = badge.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun ReadingLogReviewNote(
    entryId: String,
    review: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var expanded by rememberSaveable(entryId) { mutableStateOf(false) }
    var hasOverflow by remember(entryId, review) { mutableStateOf(false) }
    val collapsedText = remember(review) { review.replace(COLLAPSE_WHITESPACE, " ").trim() }
    val expandedText = remember(review) { review.trim() }
    val canToggle = hasOverflow || expanded
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200),
        label = "ReviewNoteChevron",
    )
    val toggleLabel = stringResource(if (expanded) R.string.reading_log_note_collapse else R.string.reading_log_note_expand)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(200)),
        shape = RoundedCornerShape(10.dp),
        color = logColors.noteContainer,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (canToggle) {
                        Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = toggleLabel,
                            onClick = { expanded = !expanded },
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(start = 10.dp, top = 7.dp, end = if (canToggle) 8.dp else 10.dp, bottom = 7.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = if (expanded) expandedText else collapsedText,
                modifier = Modifier.weight(1f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = if (expanded) colors.onSurface else colors.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded) hasOverflow = result.hasVisualOverflow
                },
            )
            if (canToggle) {
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = toggleLabel,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ReadingLogCardDates(entry: ReadingLogEntry, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val largeText = LocalDensity.current.fontScale > 1.25f
    val dates = readingLogDateSummary(entry)
    val startLabel = stringResource(R.string.reading_log_started)
    val endLabel = stringResource(
        when (entry.status) {
            ReadingLogStatus.FINISHED -> R.string.reading_log_completed
            ReadingLogStatus.ABANDONED -> R.string.reading_log_stopped
            ReadingLogStatus.IN_PROGRESS -> R.string.reading_log_last_opened
        },
    )
    val label = when {
        dates.start != null && dates.end != null -> "$startLabel ${if (dates.sharedPeriod) "·" else "→"} $endLabel"
        dates.start != null -> startLabel
        dates.end != null -> endLabel
        else -> stringResource(R.string.reading_log_period)
    }
    val period = compactReadingLogPeriod(entry)
    val dateValue = when {
        period == null -> stringResource(R.string.reading_log_no_dates)
        dates.start != null && dates.end == null -> "$startLabel $period"
        dates.start == null -> "$endLabel $period"
        entry.status == ReadingLogStatus.IN_PROGRESS -> stringResource(R.string.reading_log_last_opened_short, dates.end!!)
        else -> period
    }
    val sourceSuffix = if (entry.source != ReadingLogSource.FROGREADER) {
        " · ${stringResource(sourceLabel(entry.source))}"
    } else {
        ""
    }
    val accessibleDate = dates.range(stringResource(R.string.reading_log_no_dates))
    Text(
        text = "$dateValue$sourceSuffix",
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "$label: $accessibleDate$sourceSuffix"
        },
        fontSize = 12.sp,
        lineHeight = 15.sp,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        color = colors.onSurfaceVariant,
        maxLines = if (largeText) 2 else 1,
        overflow = TextOverflow.Ellipsis,
    )
}
