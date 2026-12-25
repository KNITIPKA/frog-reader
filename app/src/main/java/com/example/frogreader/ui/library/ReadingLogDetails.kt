package com.example.frogreader.ui.library

import androidx.compose.foundation.text.selection.SelectionContainer
import com.example.frogreader.ui.components.FrogMenu
import com.example.frogreader.ui.components.FrogMenuItem
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.motion.Swap
import com.example.frogreader.ui.motion.turnedWhen
import com.example.frogreader.ui.motion.progressFill
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.R
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.DocumentLocation
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.data.model.ReadingLogSource
import com.example.frogreader.data.model.ReadingLogStatus
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.profile.*
import com.example.frogreader.ui.theme.LocalFrogColors
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReadingLogDetails(
    entry: ReadingLogEntry,
    onEdit: () -> Unit,
    progressPercent: Int? = readingLogProgressPercent(entry),
    onRate: ((Int?) -> Unit)? = null,
    onEditReview: () -> Unit = onEdit,
    sessions: (@Composable () -> Unit)? = null,
    hasSessionsBelow: Boolean = false,
    book: Book? = null,
    readingHistory: List<ReadingLogEntry> = emptyList(),
    onChoosePass: ((String) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val frog = LocalFrogColors.current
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
    val activeDuration = if (entry.source == ReadingLogSource.FROGREADER && entry.readingSeconds > 0) {
        com.example.frogreader.ui.stats.readingTime(entry.readingSeconds)
    } else null

    val orderedHistory = remember(readingHistory) { readingHistory.sortedBy { it.createdAtMillis } }
    val multiRead = orderedHistory.size > 1 && onChoosePass != null
    var passMenuOpen by remember { mutableStateOf(false) }

    // A paper book or one read in another app says so: nothing else on the page would.
    val statusText = listOfNotNull(
        stringResource(if (entry.status == ReadingLogStatus.IN_PROGRESS) R.string.book_info_currently_reading else statusLabel(entry.status)),
        stringResource(sourceLabel(entry.source)).takeIf { entry.source != ReadingLogSource.FROGREADER },
    ).joinToString(" · ")
    val statusColor = when (entry.status) {
        ReadingLogStatus.FINISHED -> frog.completionInk
        ReadingLogStatus.ABANDONED -> colors.onSurfaceVariant
        ReadingLogStatus.IN_PROGRESS -> colors.primary
    }

    val pct = when {
        entry.status == ReadingLogStatus.FINISHED -> 100
        else -> progressPercent
    }
    val isActiveBookReading = book != null && entry.id == book.activeReadingLogId && entry.status == ReadingLogStatus.IN_PROGRESS
    val chapterTitle = if (isActiveBookReading && (pct ?: 0) in 1..99) {
        chapterLine(book).takeIf { it.isNotBlank() && !it.startsWith("Page ") }
    } else null
    val pageSubtitle = if (isActiveBookReading && book.progress.totalPages > 0 && (pct ?: 0) in 1..99) {
        val pdfPage = (book.progress.documentLocation as? DocumentLocation.Pdf)?.let { it.pageIndex + 1 }
        val curPage = (pdfPage ?: (book.progress.totalPages * ((pct ?: 0) / 100f)).roundToInt()).coerceIn(1, book.progress.totalPages)
        stringResource(R.string.book_info_page_of, curPage, book.progress.totalPages)
    } else readingLogPage(entry.progressFraction, entry.pageCount)?.takeIf { it > 0 && entry.status != ReadingLogStatus.FINISHED }
        ?.let { stringResource(R.string.book_info_page_of, it, entry.pageCount!!) }
    val secondaryPositionLine = listOfNotNull(
        pageSubtitle,
        activeDuration.takeIf { !hasSessionsBelow },
    ).joinToString(" · ")

    val dateColumns = buildList {
        if (startText != null) add(Triple(stringResource(R.string.reading_log_started), startText, false))
        if (endText != null && (startText == null || endText != startText || entry.status != ReadingLogStatus.FINISHED)) {
            add(Triple(endLabel, endText, false))
        }
        val durationVal = calendarDuration ?: activeDuration.takeIf { hasSessionsBelow }
        if (durationVal != null && size >= 1) {
            add(Triple(stringResource(R.string.book_info_duration_label), durationVal, true))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // Unified Playthrough Overview Card
            val overviewBottomRadius = if (hasSessionsBelow) 6.dp else 24.dp
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(
                    topStart = 24.dp,
                    topEnd = 24.dp,
                    bottomStart = overviewBottomRadius,
                    bottomEnd = overviewBottomRadius,
                ),
                color = colors.cardSurface,
                tonalElevation = 0.dp,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    // Header row: Read X of Y pill (or status eyebrow) + Edit link
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (multiRead) {
                            val passIndex = (orderedHistory.indexOfFirst { it.id == entry.id } + 1).coerceAtLeast(1)
                            Box {
                                Row(
                                    Modifier
                                        .heightIn(min = 36.dp)
                                        .clip(CircleShape)
                                        .background(colors.cardInsetSurface)
                                        .clickable(role = Role.Button) { passMenuOpen = true }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(frogIcon(R.drawable.ic_fr_history), null, Modifier.size(15.dp), tint = colors.primary)
                                    Text(
                                        stringResource(R.string.fr_pass, passIndex, orderedHistory.size),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface,
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    )
                                    Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
                                }
                                FrogMenu(passMenuOpen, { passMenuOpen = false }) {
                                    orderedHistory.forEachIndexed { i, item ->
                                        FrogMenuItem(R.drawable.ic_fr_history, stringResource(R.string.fr_pass, i + 1, orderedHistory.size),
                                            { passMenuOpen = false; onChoosePass(item.id) },
                                            selected = item.id == entry.id, detail = readingLogDateRange(item))
                                    }
                                }
                            }
                        } else {
                            Text(
                                statusText,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor,
                            )
                        }

                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClick = onEdit)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(frogIcon(R.drawable.ic_fr_pencil), null, Modifier.size(15.dp), tint = colors.primary)
                            Text(
                                stringResource(R.string.reading_log_edit_short),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                            )
                        }
                    }

                    // Position & percentage hero row
                    val showHeroRow = multiRead || chapterTitle != null || secondaryPositionLine.isNotEmpty() || (pct != null && pct < 100)
                    if (showHeroRow) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (multiRead) {
                                Text(
                                    statusText,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusColor,
                                )
                            }
                            if (chapterTitle != null || secondaryPositionLine.isNotEmpty() || (pct != null && pct < 100)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        if (chapterTitle != null) {
                                            Text(
                                                chapterTitle,
                                                fontSize = 16.5.sp,
                                                lineHeight = 21.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (secondaryPositionLine.isNotEmpty()) {
                                            Text(
                                                secondaryPositionLine,
                                                fontSize = 13.sp,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            )
                                        }
                                    }
                                    if (pct != null && pct < 100) ReadingPercent(pct)
                                }
                            }
                            if (!hasSessionsBelow && pct != null && pct in 1..99) {
                                Spacer(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .height(6.dp)
                                        .progressFill(pct / 100f, colors.primary, colors.cardInsetSurface, least = .02f),
                                )
                            }
                        }
                    }

                    // Borderless 3-column date/duration metadata row
                    if (dateColumns.isNotEmpty()) {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))
                        val largeText = LocalDensity.current.fontScale > 1.3f
                        if (largeText) {
                            FlowRow(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                dateColumns.forEach { (lbl, value, _) ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(lbl, fontSize = 11.5.sp, color = colors.onSurfaceVariant)
                                        Text(
                                            value,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                dateColumns.forEach { (lbl, value, alignEnd) ->
                                    Column(
                                        modifier = if (alignEnd) Modifier.wrapContentWidth() else Modifier.weight(1f),
                                        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            lbl,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                        Text(
                                            value,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            sessions?.invoke()
        }

        RatingAndReviewCard(entry.ratingHalfStars, entry.review, onRate, onEditReview)
    }
}

/** My reading of a book that has no reading of its own yet. */
@Composable
internal fun NoReadingYet(book: Book, onRate: ((Int?) -> Unit)?, onEditReview: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val finished = book.hasFinishedReading
    val pct = (book.libraryProgressFraction * 100).roundToInt()
    val begun = finished || pct > 0
    val detail = if (!begun) stringResource(R.string.book_info_not_started_hint) else listOfNotNull(
        chapterLine(book).takeIf { pct in 1..99 },
        com.example.frogreader.ui.stats.readingTime(book.readingSeconds).takeIf { book.readingSeconds > 0 },
    ).joinToString(" · ")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.cardSurface, tonalElevation = 0.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(when {
                                finished -> R.string.reading_log_finished
                                begun -> R.string.book_info_currently_reading
                                else -> R.string.folder_menu_not_started
                            }),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                finished -> LocalFrogColors.current.completionInk
                                begun -> colors.primary
                                else -> colors.onSurfaceVariant
                            },
                        )
                        if (detail.isNotEmpty()) Text(detail, fontSize = 14.sp, lineHeight = 20.sp, color = colors.onSurfaceVariant)
                    }
                    if (pct in 1..99) ReadingPercent(pct)
                }
                if (pct in 1..99) Spacer(Modifier.fillMaxWidth().height(6.dp)
                    .progressFill(pct / 100f, colors.primary, colors.cardInsetSurface, least = .02f))
            }
        }
        RatingAndReviewCard(book.effectiveRatingHalfStars, book.review.orEmpty(), onRate, onEditReview, book.readingQueueNote)
    }
}

@Composable
private fun ReadingPercent(percent: Int) {
    val colors = MaterialTheme.colorScheme
    OnePhrase { Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.Bottom) {
        Text(
            percent.toString(),
            fontSize = 31.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
        )
        Text(
            "%",
            fontSize = 17.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            modifier = Modifier.padding(bottom = 2.dp, start = 1.dp),
        )
    } }
}

/** [queueNote] is why the book was put in the queue. */
@Composable
private fun RatingAndReviewCard(
    rating: Int?, review: String, onRate: ((Int?) -> Unit)?, onEditReview: () -> Unit, queueNote: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReadingLogRatingEditor(
                rating = rating,
                change = { onRate?.invoke(it) },
                enabled = true,
                editable = onRate != null,
                compact = true,
            )
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
            Swap(review.takeIf { it.isNotBlank() }, contentKey = { it != null }) { written ->
            if (written != null) {
                ReadingLogReviewPreview(written, onEditReview)
            } else {
                val press = remember { MutableInteractionSource() }
                Surface(
                    onClick = onEditReview,
                    modifier = Modifier.fillMaxWidth().pressScale(press),
                    interactionSource = press,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardInsetSurface,
                    tonalElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = frogIcon(R.drawable.ic_fr_notebook_pen),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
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
                            imageVector = frogIcon(R.drawable.ic_fr_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            }
            if (!queueNote.isNullOrBlank()) {
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.reading_queue_saved_note), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    SelectionContainer { Text(queueNote, style = MaterialTheme.typography.bodyMedium, color = colors.onSurface) }
                }
            }
        }
    }
}

@Composable
private fun ReadingLogReviewPreview(review: String, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(review) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.reading_log_review),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onEdit)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = frogIcon(R.drawable.ic_fr_pencil),
                    contentDescription = stringResource(R.string.reading_log_edit_review),
                    modifier = Modifier.size(15.dp),
                    tint = colors.primary,
                )
                Text(
                    stringResource(R.string.reading_log_edit_short),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
            }
        }
        UnfoldingText(
            text = review,
            foldedLines = 5,
            expanded = expanded,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth(),
            gap = 0.dp,
        ) {
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                Swap(expanded, alignment = Alignment.CenterStart) { open ->
                    Text(
                        text = stringResource(if (open) R.string.reading_log_note_collapse else R.string.reading_log_full_review),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Icon(frogIcon(R.drawable.ic_fr_chevron_down), null, Modifier.size(15.dp).turnedWhen(expanded))
            }
        }
    }
}
