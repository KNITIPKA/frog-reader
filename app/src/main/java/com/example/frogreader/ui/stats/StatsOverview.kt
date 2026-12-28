package com.example.frogreader.ui.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.frogreader.FrogReaderApp
import com.example.frogreader.R
import com.example.frogreader.data.ReadingStats
import com.example.frogreader.data.db.BookReadingTime
import com.example.frogreader.data.model.Book
import com.example.frogreader.data.model.ReadingLogEntry
import com.example.frogreader.ui.components.OnePhrase
import com.example.frogreader.ui.components.frogIcon
import com.example.frogreader.ui.library.BookCover
import com.example.frogreader.ui.motion.FrogMotion
import com.example.frogreader.ui.motion.pressScale
import com.example.frogreader.ui.pluralText
import com.example.frogreader.ui.stats.insights.InsightGroup
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun Overview(
    stats: ReadingStats,
    log: List<ReadingLogEntry>,
    today: LocalDate,
    records: ReadingRecords,
    finished: Int,
    /** Null until the session history is read, so cards never appear with stand-in data and then swap. */
    history: StatsHistory?,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)?,
) {
    val totalActiveDays = remember(stats, today) {
        stats.dailySeconds.count { (k, v) -> v > 0L && k <= today.toString() }
    }
    val finishedThisYear = remember(today, log) { finishedIn(Period.YEAR, Period.YEAR.start(today), today, log) }

    // 1. Reading Style Portrait Banner
    ReadingPortrait(stats = stats, today = today)

    // 2. Paired 2-Column Hero KPIs (Total reading | Books finished)
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val totalDisplay = if (records.seconds >= 36_000L) {
            stringResource(R.string.profile_goal_hours, records.seconds / 3600L)
        } else {
            readingTime(records.seconds)
        }
        OverviewKpiTile(
            iconRes = R.drawable.ic_fr_clock,
            label = stringResource(R.string.stats_total_reading),
            value = totalDisplay,
            subtitle = pluralText(R.plurals.stats_active_days_count, totalActiveDays, totalActiveDays),
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        OverviewKpiTile(
            iconRes = R.drawable.ic_fr_book_check,
            label = stringResource(R.string.stats_books_finished_title),
            value = finished.toString(),
            subtitle = stringResource(R.string.stats_this_year_count, finishedThisYear),
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }

    AnimatedVisibility(history != null, enter = fadeIn(FrogMotion.fadeAlpha), exit = ExitTransition.None) {
        if (history != null) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OverviewInsights(history, stats, today, records, onOpenBookReading)
        }
    }
}

@Composable
private fun OverviewInsights(
    history: StatsHistory,
    stats: ReadingStats,
    today: LocalDate,
    records: ReadingRecords,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val insights = history.overview

    // 3. What the reader's own history has to tell today
    if (insights.insights.isNotEmpty()) {
        val traces = (LocalContext.current.applicationContext as? FrogReaderApp)?.readingTraces
        InsightGroup(
            insights = insights.insights, books = history.books, covers = history.covers,
            onSeen = { traces?.seen(it.name, today) },
            onOpen = onOpenBookReading?.let { open ->
                { insight, bookId ->
                    traces?.opened(insight.kind.name)
                    open(bookId, history.books[bookId]?.activeReadingLogId)
                }
            },
        )
    }

    // 4. The book read for the longest time
    val topEntry = insights.topBooks.firstOrNull()
    if (topEntry != null) {
        OverviewTopBookCard(
            entry = topEntry,
            book = history.books[topEntry.bookId],
            coverFile = history.covers[topEntry.bookId],
            sessionCount = insights.topBookSessionCount,
            longestSessionSeconds = insights.topBookLongestSession,
            onClick = onOpenBookReading?.let { open ->
                { open(topEntry.bookId, history.books[topEntry.bookId]?.activeReadingLogId) }
            },
        )
    }

    // 5. Daily Rhythm 24-Hour Wave + Weekday/Weekend Split
    insights.rhythm?.let { rhythm ->
        HourlyPattern(rhythm = rhythm, daySplit = insights.daySplit)
    }

    // 6. Weekday Pulse Pill-Well Chart
    WeekdayPattern(stats = stats, today = today)

    // 7. 3-Column Records Strip
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecordStripCell(
                iconRes = R.drawable.ic_fr_flame,
                value = stringResource(R.string.stats_days_short, records.bestStreak),
                label = stringResource(R.string.stats_best_streak_short),
                modifier = Modifier.weight(1f),
            )
            VerticalStripDivider()
            val longestSec = insights.rhythm?.longest ?: 0L
            if (longestSec > 0L) {
                RecordStripCell(
                    iconRes = R.drawable.ic_fr_clock,
                    value = readingTime(longestSec),
                    label = stringResource(R.string.fr_longest),
                    modifier = Modifier.weight(1f),
                )
            } else {
                RecordStripCell(
                    iconRes = R.drawable.ic_fr_clock,
                    value = records.bestDate?.let { readingTime(stats.secondsOn(it)) } ?: "—",
                    label = stringResource(R.string.stats_best_day),
                    modifier = Modifier.weight(1f),
                )
            }
            VerticalStripDivider()
            if (history.recorded) {
                RecordStripCell(
                    iconRes = R.drawable.ic_fr_book_marked,
                    value = insights.savedPassagesTotal.toString(),
                    label = stringResource(R.string.stats_saved_notes_short),
                    modifier = Modifier.weight(1f),
                )
            } else {
                RecordStripCell(
                    iconRes = R.drawable.ic_fr_flame,
                    value = stringResource(R.string.stats_days_short, records.currentStreak),
                    label = stringResource(R.string.stats_current),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun OverviewKpiTile(
    iconRes: Int,
    label: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.padding(horizontal = 15.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(frogIcon(iconRes), null, Modifier.size(15.dp), tint = colors.primary)
                Text(
                    label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                value,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
            )
            Text(
                subtitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun OverviewTopBookCard(
    entry: BookReadingTime,
    book: Book?,
    coverFile: File?,
    sessionCount: Int,
    longestSessionSeconds: Long,
    onClick: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val finished = book?.hasFinishedReading == true
    val progressFraction = when {
        finished -> 1f
        book != null -> book.progress.fraction.coerceIn(0f, 1f)
        else -> 0f
    }
    val statusText = if (finished) {
        stringResource(R.string.stats_books_finished)
    } else {
        "${(progressFraction * 100f).roundToInt()}%"
    }
    val reasonText = when {
        longestSessionSeconds >= 60L -> stringResource(R.string.stats_top_book_longest, readingTime(longestSessionSeconds))
        !entry.author.isNullOrBlank() -> entry.author
        else -> null
    }

    val press = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(press)
            .then(
                if (onClick == null) Modifier
                else Modifier.clip(RoundedCornerShape(24.dp)).clickable(press, LocalIndication.current, role = Role.Button, onClick = onClick),
            ),
        shape = RoundedCornerShape(24.dp),
        color = colors.cardSurface,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Text(
                stringResource(R.string.stats_top_book_eyebrow),
                fontSize = 11.sp,
                letterSpacing = 0.7.sp,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val coverShape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                if (book != null) {
                    Box(Modifier.size(width = 48.dp, height = 74.dp).clip(coverShape)) {
                        BookCover(book = book, coverFile = coverFile, titleSize = 6.sp, padding = 4.dp, mini = true)
                    }
                } else {
                    TimelineMiniCover(bookId = entry.bookId, book = null, coverFile = null, modifier = Modifier.size(48.dp, 74.dp))
                }
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        entry.title,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!reasonText.isNullOrBlank()) {
                        Text(
                            reasonText,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OnePhrase { Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            readingTime(entry.seconds),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        )
                        if (sessionCount > 0) {
                            Text(
                                "· " + pluralText(R.plurals.stats_sessions_count, sessionCount, sessionCount),
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (book != null) {
                            Text(
                                "· $statusText",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    } }
                    if (book != null) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 3.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(colors.cardInsetSurface),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(progressFraction)
                                    .fillMaxHeight()
                                    .background(colors.primary, CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordStripCell(
    iconRes: Int,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(frogIcon(iconRes), null, Modifier.size(16.dp), tint = colors.primary)
        Text(
            value,
            fontSize = 16.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
        )
        Text(
            label,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
