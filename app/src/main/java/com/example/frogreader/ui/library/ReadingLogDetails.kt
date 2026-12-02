package com.example.frogreader.ui.library

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.BookFormat
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.profile.*
import com.example.frogreader.ui.theme.LocalFrogColors
import java.io.File
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingLogHeroHeader(
    entry: ReadingLogEntry,
    cover: Any?,
    progressPercent: Int?,
    format: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val largeText = LocalDensity.current.fontScale > 1.25f
    val coverWidth = if (largeText) 64.dp else 76.dp
    val book = remember(entry.id, entry.title, entry.author, entry.bookFormat) {
        Book(
            id = entry.linkedBookId ?: entry.id,
            title = entry.title,
            author = entry.author,
            format = entry.bookFormat ?: BookFormat.EPUB,
            addedAtMillis = entry.createdAtMillis,
        )
    }

    ReadingLogSection(modifier) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < 260.dp && largeText
            val coverNode: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .width(coverWidth)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, logColors.noteBorder, RoundedCornerShape(10.dp)),
                ) {
                    if (cover != null && cover !is File) {
                        AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        BookCover(book, cover as? File, 11.sp, 6.dp)
                    }
                }
            }
            val metaNode: @Composable ColumnScope.() -> Unit = {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                if (entry.author.isNotBlank()) {
                    Text(
                        text = entry.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (entry.series.isNotBlank()) {
                    Text(
                        text = entry.series,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    ReadingLogStatusSplitPill(entry.status, progressPercent)
                    entry.ratingHalfStars?.let { ReadingLogVerdictBadge(it) }
                    val sourceText = buildString {
                        append(stringResource(sourceLabel(entry.source)))
                        format?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    }
                    Surface(
                        shape = CircleShape,
                        color = logColors.noteContainer,
                        border = BorderStroke(1.dp, logColors.noteBorder),
                        tonalElevation = 0.dp,
                    ) {
                        Text(
                            text = sourceText,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    coverNode()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), content = metaNode)
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    coverNode()
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        content = metaNode,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingLogDetails(
    entry: ReadingLogEntry,
    onEdit: () -> Unit,
    format: String? = null,
    progressPercent: Int? = readingLogProgressPercent(entry),
    onRate: ((Int?) -> Unit)? = null,
    onEditReview: (() -> Unit)? = onEdit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    val end = readingLogEndDate(entry)
    val startText = formatReadingLogDate(entry.startedOn)
    val endText = formatReadingLogDate(end)
    val endLabel = stringResource(
        when (entry.status) {
            ReadingLogStatus.FINISHED -> R.string.reading_log_completed
            ReadingLogStatus.ABANDONED -> R.string.reading_log_stopped
            ReadingLogStatus.IN_PROGRESS -> R.string.reading_log_last_opened
        },
    )

    val start = entry.startedOn
    val calendarDuration = if (start?.day != null && end?.day != null && start.isValid() && end.isValid()) {
        val days = ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate()) + 1
        when {
            days == 1L -> stringResource(R.string.reading_log_one_day)
            days > 1L -> pluralStringResource(R.plurals.reading_log_days, days.toInt(), days)
            else -> null
        }
    } else null
    val activeDuration = if (entry.source == ReadingLogSource.FROGREADER) {
        val hours = entry.readingSeconds / 3600
        val minutes = entry.readingSeconds % 3600 / 60
        if (hours > 0) stringResource(R.string.details_time_hm, hours, minutes)
        else stringResource(R.string.details_time_m, minutes)
    } else null

    val stats = buildList {
        calendarDuration?.let { add(stringResource(R.string.reading_log_calendar_time) to it) }
        activeDuration?.let { add(stringResource(R.string.reading_log_active_time) to it) }
        progressPercent?.let {
            add(stringResource(R.string.reading_log_progress_label) to stringResource(R.string.reading_log_progress_percent, it))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ReadingLogSection {
            ReadingLogDatePair(
                startLabel = stringResource(R.string.reading_log_started),
                start = startText,
                endLabel = endLabel,
                end = endText,
            )

            if (stats.isNotEmpty()) {
                HorizontalDivider(color = logColors.noteBorder)
                val largeText = LocalDensity.current.fontScale > 1.25f
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (largeText || (stats.size > 2 && maxWidth < 300.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            stats.forEach { (label, value) ->
                                ReadingLogStatTile(label = label, value = value)
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            stats.forEach { (label, value) ->
                                ReadingLogStatTile(label = label, value = value, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        ReadingLogSection {
            ReadingLogRatingEditor(
                rating = entry.ratingHalfStars,
                change = { onRate?.invoke(it) },
                enabled = true,
                editable = onRate != null,
                compact = true,
            )
            HorizontalDivider(color = logColors.noteBorder)
            if (entry.review.isNotBlank()) {
                ReadingLogReviewPreview(entry.review, onEditReview)
            } else {
                Surface(
                    onClick = onEditReview ?: onEdit,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = logColors.noteContainer,
                    border = BorderStroke(1.dp, logColors.noteBorder),
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = colors.primary,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.reading_log_add_review),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.reading_log_tap_to_review),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReadingLogReviewPreview(review: String, onEdit: (() -> Unit)?, previewLines: Int = 5) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(review) { mutableStateOf(false) }
    var hasOverflow by remember(review) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.reading_log_review),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            onEdit?.let { edit ->
                IconButton(onClick = edit, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.reading_log_edit_review),
                        modifier = Modifier.size(17.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().animateContentSize(tween(200))) {
            SelectionContainer {
                Text(
                    text = review,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else previewLines,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) hasOverflow = it.hasVisualOverflow },
                )
            }
            if (hasOverflow || expanded) {
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                    Text(
                        text = stringResource(if (expanded) R.string.reading_log_note_collapse else R.string.reading_log_full_review),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ReadingLogDatePair(startLabel: String, start: String?, endLabel: String, end: String?) {
    val logColors = LocalFrogColors.current.readingLog
    val largeText = LocalDensity.current.fontScale > 1.3f
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = logColors.noteContainer,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 220.dp || (largeText && maxWidth < 320.dp)) {
                Column(Modifier.fillMaxWidth()) {
                    ReadingLogDateValue(startLabel, start, Modifier.fillMaxWidth())
                    HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = logColors.noteBorder)
                    ReadingLogDateValue(endLabel, end, Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    ReadingLogDateValue(startLabel, start, Modifier.weight(1f))
                    VerticalDivider(Modifier.padding(vertical = 10.dp), color = logColors.noteBorder)
                    ReadingLogDateValue(endLabel, end, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ReadingLogDateValue(label: String, date: String?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            text = date ?: stringResource(R.string.reading_log_date_not_set),
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = if (date != null) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ReadingLogStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = logColors.noteContainer,
        border = BorderStroke(1.dp, logColors.noteBorder),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BookReadingReview(
    ratingHalfStars: Int?,
    review: String?,
    onEdit: (() -> Unit)? = null,
    editing: Boolean = false,
    enabled: Boolean = true,
    onChange: (Int?, String) -> Unit = { _, _ -> },
    compact: Boolean = false,
) {
    if (compact) {
        CompactReadingReview(ratingHalfStars, review, onEdit, editing, enabled, onChange)
        return
    }
    BookDetailSection(
        stringResource(R.string.book_details_your_reading),
        action = if (!editing && onEdit != null) {
            {
                IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.reading_log_review_action))
                }
            }
        } else null,
    ) {
        ReadingLogRatingEditor(ratingHalfStars, { onChange(it, review.orEmpty()) }, enabled, editable = editing)
        BookDetailField(
            review.orEmpty(),
            label = stringResource(R.string.reading_log_review),
            placeholder = stringResource(if (editing) R.string.reading_log_review_hint else R.string.reading_log_no_review),
            onChange = if (editing) { { onChange(ratingHalfStars, it.take(20000)) } } else null,
            enabled = enabled,
            minLines = 1,
        )
    }
}

@Composable
private fun CompactReadingReview(
    rating: Int?,
    review: String?,
    onEdit: (() -> Unit)?,
    editing: Boolean,
    enabled: Boolean,
    onChange: (Int?, String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val logColors = LocalFrogColors.current.readingLog
    var expanded by rememberSaveable { mutableStateOf(false) }
    var hasOverflow by remember(review) { mutableStateOf(false) }
    ReadingLogSection {
        ReadingLogRatingEditor(rating, { onChange(it, review.orEmpty()) }, enabled, editable = editing, compact = true)
        HorizontalDivider(color = logColors.noteBorder)
        if (editing) {
            Text(
                text = stringResource(R.string.reading_log_review),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            OutlinedTextField(
                value = review.orEmpty(),
                onValueChange = { onChange(rating, it.take(20000)) },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                placeholder = { Text(stringResource(R.string.reading_log_review_hint)) },
                minLines = 3,
                maxLines = 8,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = logColors.noteContainer,
                    unfocusedContainerColor = logColors.noteContainer,
                    disabledContainerColor = logColors.noteContainer,
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = logColors.noteBorder,
                    disabledBorderColor = logColors.noteBorder,
                ),
            )
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.reading_log_review),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                onEdit?.let { edit ->
                    IconButton(onClick = edit, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Rounded.Edit, stringResource(R.string.reading_log_review_action), Modifier.size(20.dp))
                    }
                }
            }
            val text = review?.takeIf { it.isNotBlank() } ?: stringResource(R.string.reading_log_no_review)
            Column(Modifier.animateContentSize(tween(200))) {
                SelectionContainer {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        color = if (review.isNullOrBlank()) colors.onSurfaceVariant else colors.onSurface,
                        onTextLayout = { result ->
                            if (!expanded) hasOverflow = result.hasVisualOverflow
                        },
                    )
                }
                if (hasOverflow || expanded) {
                    TextButton(
                        onClick = { expanded = !expanded },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        Text(stringResource(if (expanded) R.string.reading_log_note_collapse else R.string.reading_log_full_review))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReadingLogHistory(entries: List<ReadingLogEntry>, onOpen: (String) -> Unit) {
    BookDetailSection(stringResource(R.string.reading_log_history)) {
        sortedReadingLog(entries, ReadingLogSort.FINISHED_NEWEST).forEach { entry ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(stringResource(statusLabel(entry.status)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(readingLogDateRange(entry), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    entry.ratingHalfStars?.let { ReadingLogStars(it, iconSize = 16.dp, showValue = true) }
                }
                IconButton(onClick = { onOpen(entry.id) }) { Icon(Icons.Rounded.ChevronRight, stringResource(R.string.reading_log_open_reading)) }
            }
        }
    }
}
