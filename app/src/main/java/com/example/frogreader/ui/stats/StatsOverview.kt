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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.frogreader.ui.theme.cardInsetSurface
import com.example.frogreader.ui.theme.cardSurface
import com.example.frogreader.ui.theme.highlightSurface
import com.example.frogreader.ui.theme.onHighlightSurface
import java.io.File
import java.time.LocalDate
import java.util.Locale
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
    ReadingPortrait(stats = stats, today = today, rhythm = history?.overview?.rhythm, ready = history != null)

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
            subtitle = pluralStringResource(R.plurals.stats_active_days_count, totalActiveDays, totalActiveDays),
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

    // 3. Personal Insights Group (derived strictly from real data)
    OverviewMagicGroup(
        insights = insights,
        stats = stats,
        today = today,
        onOpenBookReading = onOpenBookReading,
    )

    // 4. Couldn't Put Down Top-Book Card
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
private fun OverviewMagicGroup(
    insights: OverviewInsightsData,
    stats: ReadingStats,
    today: LocalDate,
    onOpenBookReading: ((bookId: String, readingId: String?) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val hasLateInsight = insights.lateNightCount > 0 && insights.latestNightClock != null
    val peakHour = remember(insights.rhythm) {
        val max = insights.rhythm?.hours?.maxOrNull() ?: 0L
        if (max > 0L) insights.rhythm?.hours?.indexOf(max) else null
    }
    val hasFirstCard = hasLateInsight || peakHour != null
    val hasMoodSplit = insights.dayMoodBook != null && insights.nightMoodBook != null

    val weekendSharePct = remember(stats, today) {
        val totals = weekdayTotals(stats, today)
        val sum = totals.sum()
        if (sum > 0L) ((totals.takeLast(2).sum() * 100L) / sum).toInt() else 0
    }
    val hasSecondCard = hasMoodSplit || weekendSharePct >= 55

    if (!hasFirstCard && !hasSecondCard) return

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (hasFirstCard) {
            val shape = if (hasSecondCard) {
                RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
            } else {
                RoundedCornerShape(24.dp)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                color = colors.cardSurface,
                tonalElevation = 0.dp,
            ) {
                Column(
                    Modifier.padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (hasLateInsight) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.stats_insight_late_eyebrow),
                                fontSize = 11.sp,
                                letterSpacing = 0.7.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )
                            Row(
                                Modifier
                                    .background(colors.highlightSurface, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    frogIcon(R.drawable.ic_fr_moon_star),
                                    null,
                                    Modifier.size(13.dp),
                                    tint = colors.onHighlightSurface,
                                )
                                Text(
                                    insights.latestNightClock.orEmpty(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onHighlightSurface,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                        val lateTitle = if (insights.pastMidnightCount > 0) {
                            pluralStringResource(
                                R.plurals.stats_insight_past_midnight,
                                insights.pastMidnightCount,
                                insights.pastMidnightCount,
                            )
                        } else {
                            pluralStringResource(
                                R.plurals.stats_insight_late_sessions,
                                insights.lateNightCount,
                                insights.lateNightCount,
                            )
                        }
                        Text(
                            lateTitle,
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        val lateSub = if (!insights.latestNightTopic.isNullOrBlank()) {
                            stringResource(
                                R.string.stats_insight_latest_finish_topic,
                                insights.latestNightClock.orEmpty(),
                                insights.latestNightTopic,
                            )
                        } else {
                            stringResource(R.string.stats_insight_latest_finish, insights.latestNightClock.orEmpty())
                        }
                        Text(
                            lateSub,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (peakHour != null && insights.rhythm != null) {
                        val clock = String.format(Locale.ENGLISH, "%02d:00", peakHour)
                        val isDay = peakHour in 6..17
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.stats_insight_peak_eyebrow),
                                fontSize = 11.sp,
                                letterSpacing = 0.7.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )
                            Row(
                                Modifier
                                    .background(colors.highlightSurface, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    frogIcon(if (isDay) R.drawable.ic_fr_sun else R.drawable.ic_fr_moon_star),
                                    null,
                                    Modifier.size(13.dp),
                                    tint = colors.onHighlightSurface,
                                )
                                Text(
                                    clock,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onHighlightSurface,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.stats_insight_peak_title, clock),
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Text(
                            stringResource(R.string.stats_insight_peak_sub, readingTime(insights.rhythm.hours[peakHour])),
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (hasSecondCard) {
            val shape = if (hasFirstCard) {
                RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
            } else {
                RoundedCornerShape(24.dp)
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                color = colors.cardSurface,
                tonalElevation = 0.dp,
            ) {
                Column(
                    Modifier.padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (hasMoodSplit && insights.dayMoodBook != null && insights.nightMoodBook != null) {
                        Text(
                            stringResource(R.string.stats_insight_moods_eyebrow),
                            fontSize = 11.sp,
                            letterSpacing = 0.7.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                        Text(
                            stringResource(R.string.stats_insight_moods_title),
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        MoodBookRow(
                            iconRes = R.drawable.ic_fr_sun,
                            whenLabel = stringResource(R.string.stats_insight_daytime),
                            book = insights.dayMoodBook,
                            onClick = onOpenBookReading?.let { open ->
                                { open(insights.dayMoodBook.id, insights.dayMoodBook.activeReadingLogId) }
                            },
                        )
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.45f))
                        MoodBookRow(
                            iconRes = R.drawable.ic_fr_moon_star,
                            whenLabel = stringResource(R.string.stats_insight_late_night),
                            book = insights.nightMoodBook,
                            onClick = onOpenBookReading?.let { open ->
                                { open(insights.nightMoodBook.id, insights.nightMoodBook.activeReadingLogId) }
                            },
                        )
                    } else {
                        val weekdayPct = 100 - weekendSharePct
                        Text(
                            stringResource(R.string.stats_insight_weekend_eyebrow),
                            fontSize = 11.sp,
                            letterSpacing = 0.7.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                        Text(
                            stringResource(R.string.stats_insight_weekend_title, weekendSharePct),
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Row(
                            Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Box(
                                Modifier
                                    .weight(weekendSharePct.coerceAtLeast(1).toFloat())
                                    .fillMaxHeight()
                                    .background(colors.primary),
                            )
                            Box(
                                Modifier
                                    .weight(weekdayPct.coerceAtLeast(1).toFloat())
                                    .fillMaxHeight()
                                    .background(colors.cardInsetSurface),
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${stringResource(R.string.fr_weekend)} $weekendSharePct%",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                            Text(
                                "${stringResource(R.string.fr_weekdays)} $weekdayPct%",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodBookRow(
    iconRes: Int,
    whenLabel: String,
    book: Book,
    onClick: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val tag = book.genres.firstOrNull()?.takeIf { it.isNotBlank() }
        ?: book.author?.takeIf { it.isNotBlank() }
    val subtitle = if (tag != null) "$whenLabel · $tag" else whenLabel
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.highlightSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(frogIcon(iconRes), null, Modifier.size(19.dp), tint = colors.onHighlightSurface)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                book.title,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
                                "· " + pluralStringResource(R.plurals.stats_sessions_count, sessionCount, sessionCount),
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
