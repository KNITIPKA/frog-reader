package com.example.frogreader.ui.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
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
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.LocalFrogHaptics
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.ReadingLogBadgeColors
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.dockSurface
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
    more: () -> Unit,
    edit: () -> Unit,
    delete: () -> Unit,
    up: () -> Boolean,
    down: () -> Boolean,
    start: (Float) -> Unit,
    move: (Float) -> Unit,
    stop: (Boolean) -> Unit,
    progressPercent: Int? = readingLogProgressPercent(entry),
    first: Boolean = true,
    last: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    var handleTop by remember { mutableFloatStateOf(0f) }
    val currentStart by rememberUpdatedState(start)
    val currentMove by rememberUpdatedState(move)
    val currentStop by rememberUpdatedState(stop)
    val canDrag by rememberUpdatedState(enabled)
    val editLabel = stringResource(R.string.reading_log_edit)
    val deleteLabel = stringResource(R.string.reading_queue_remove)
    val moreLabel = stringResource(R.string.reading_queue_more)
    val upLabel = stringResource(R.string.reading_queue_move_up)
    val downLabel = stringResource(R.string.reading_queue_move_down)
    val dragLabel = stringResource(R.string.reading_queue_drag, entry.title)
    val haptic = LocalFrogHaptics.current
    val book = remember(entry.id, entry.title, entry.author, entry.createdAtMillis) {
        Book(entry.id, entry.title, entry.author, BookFormat.EPUB, addedAtMillis = entry.createdAtMillis)
    }
    val largeText = LocalDensity.current.fontScale > 1.25f
    val coverWidth = if (largeText) 48.dp else 62.dp
    val edge by animateColorAsState(if (held) colors.primary else colors.primary.copy(alpha = 0f), FrogMotion.fade(), label = "log edge")
    val press = remember { MutableInteractionSource() }
    val cardShape = rowShape(first, last, 22.dp)
    val coverHeight = coverWidth * 1.5f

    Surface(
        shape = cardShape,
        color = colors.dockSurface,
        tonalElevation = 0.dp,
        border = if (edge.alpha > 0f) BorderStroke(1.5.dp, edge) else null,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(press)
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
        Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    interactionSource = press,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    hapticFeedbackEnabled = false,
                    onClick = open,
                    onLongClickLabel = moreLabel,
                    onLongClick = {
                        haptic.hold()
                        more()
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
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 7.dp, end = if (reorderable) 52.dp else 26.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(entry.title, fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface,
                            maxLines = if (largeText) 4 else 2, overflow = TextOverflow.Ellipsis)
                        if (entry.author.isNotBlank()) Text(entry.author, fontSize = 13.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant,
                            maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReadingLogCardDates(entry)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            ReadingLogStatusChip(entry.status, progressPercent)
                            entry.ratingHalfStars?.let { rating ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val ink = LocalFrogColors.current.completionInk
                                    val displayScore = java.lang.String.format(java.util.Locale.US, "%.1f", rating / 2.0)
                                    Icon(Icons.Rounded.Star, stringResource(R.string.reading_log_rating_value, ratingText(rating)),
                                        Modifier.size(15.5.dp), tint = ink)
                                    Text(displayScore, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface,
                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                                }
                            }
                        }
                    }
                }
            }

            if (entry.review.isNotBlank()) {
                ReadingLogReviewNote(entryId = entry.id, review = entry.review, mark = entry.status.colors.ink)
            }
        }

        // Over the card's corner: the finger gets the whole of it, the marks stand on the lines of the text.
        Row(Modifier.align(Alignment.TopEnd)) {
            if (reorderable) Box(
                Modifier.size(30.dp, 48.dp)
                    .onGloballyPositioned { handleTop = it.positionInRoot().y }
                    .semantics { contentDescription = dragLabel }
                    .pointerInput(entry.id) {
                        detectDragGestures(
                            onDragStart = { if (canDrag) currentStart(handleTop + it.y) },
                            onDragEnd = { currentStop(false) },
                            onDragCancel = { currentStop(true) },
                            onDrag = { change, amount -> change.consume(); currentMove(amount.y) },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(frogIcon(R.drawable.ic_fr_grip_vertical), null, Modifier.size(18.dp),
                    tint = if (held) colors.primary else colors.onSurfaceVariant)
            }
            Box(
                Modifier.size(42.dp, 48.dp).clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = more)
                    .semantics { contentDescription = moreLabel },
            ) {
                Icon(frogIcon(R.drawable.ic_fr_ellipsis_vertical), null,
                    Modifier.align(Alignment.CenterEnd).padding(end = 7.dp).size(18.dp), tint = colors.onSurfaceVariant)
            }
        }
        }
    }
}

@Composable
internal fun ReadingLogVerdictBadge(
    ratingHalfStars: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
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
        color = if (colors.surface.luminance() > .5f) badge.fill else lerp(colors.cardSurface, badge.ink, .16f),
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
    mark: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(entryId) { mutableStateOf(false) }
    var hasOverflow by remember(entryId, review) { mutableStateOf(false) }
    val collapsedText = remember(review) { review.replace(COLLAPSE_WHITESPACE, " ").trim() }
    val expandedText = remember(review) { review.trim() }
    val canToggle = hasOverflow || expanded
    val chevronRotation = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = FrogMotion.quick(.1f),
        label = "ReviewNoteChevron",
    )
    val toggleLabel = stringResource(if (expanded) R.string.reading_log_note_collapse else R.string.reading_log_note_expand)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(FrogMotion.resize),
        shape = RoundedCornerShape(13.dp),
        color = colors.cardInsetSurface,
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
                .heightIn(min = if (canToggle) 44.dp else 38.dp)
                .padding(start = 8.dp, top = 9.dp, end = 12.dp, bottom = 9.dp)
                .height(IntrinsicSize.Min),
            verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(3.dp).heightIn(min = 20.dp).fillMaxHeight().background(mark, CircleShape))
            Text(
                text = if (expanded) expandedText else collapsedText,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = if (expanded) colors.onSurface else colors.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded) hasOverflow = result.hasVisualOverflow
                },
            )
            if (canToggle) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_chevron_down),
                    contentDescription = toggleLabel,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRotation.value },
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
    val dates = remember(entry) { readingLogDateSummary(entry) }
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
    val period = remember(entry) { compactReadingLogPeriod(entry) }
    val dateValue = when {
        period == null -> stringResource(R.string.reading_log_no_dates)
        dates.start != null && dates.end == null -> "$startLabel $period"
        dates.start == null -> "$endLabel $period"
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
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        color = colors.onSurfaceVariant,
        maxLines = if (largeText) 2 else 1,
        overflow = TextOverflow.Ellipsis,
    )
}
